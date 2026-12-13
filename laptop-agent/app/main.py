"""FastAPI application exposing laptop metrics and actions over the LAN."""

from __future__ import annotations

import hmac
import logging
import threading
import time
from contextlib import asynccontextmanager
from typing import Optional

import requests
from fastapi import Depends, FastAPI, HTTPException, Query, Request
from fastapi.responses import FileResponse
from pydantic import BaseModel

from . import actions, alerts, config as config_mod, files, history, metrics

log = logging.getLogger("laptop-monitor")
audit = logging.getLogger("laptop-monitor.audit")

_ACTION_WINDOW = 300.0
_ACTION_LIMIT = 5
_action_failures: dict[str, list[float]] = {}
_action_lock = threading.Lock()


class ActionRequest(BaseModel):
    action: str
    target: Optional[str] = None
    pin: str


def _client_ip(request: Request) -> str:
    return request.client.host if request.client else "unknown"


def _action_blocked(ip: str) -> bool:
    now = time.time()
    with _action_lock:
        attempts = [stamp for stamp in _action_failures.get(ip, []) if now - stamp < _ACTION_WINDOW]
        _action_failures[ip] = attempts
        return len(attempts) >= _ACTION_LIMIT


def _record_action_failure(ip: str) -> None:
    with _action_lock:
        _action_failures.setdefault(ip, []).append(time.time())


def _clear_action_failures(ip: str) -> None:
    with _action_lock:
        _action_failures.pop(ip, None)


def create_app() -> FastAPI:
    config = config_mod.ensure()

    def sampler() -> None:
        log.info("metric sampler started")
        while True:
            try:
                status = metrics.gather_status(config, refresh_probes=True)
                temperatures = [
                    item["celsius"]
                    for item in status.get("temperatures", [])
                    if item.get("celsius") is not None
                ]
                free_space = [
                    item["free_gb"]
                    for item in status.get("disks", [])
                    if item.get("free_gb") is not None
                ]
                history.insert_sample({
                    "ts": status["timestamp"],
                    "battery_pct": status["battery"].get("percent"),
                    "charging": status["battery"].get("plugged"),
                    "cpu_pct": status["cpu"].get("percent"),
                    "mem_pct": status["memory"].get("percent"),
                    "temp_c": max(temperatures) if temperatures else None,
                    "disk_free_gb": min(free_space) if free_space else None,
                })
                alerts.evaluate(status, config)
                heartbeat = config.get("heartbeat_url")
                if heartbeat:
                    try:
                        requests.get(heartbeat, timeout=5)
                    except requests.RequestException:
                        log.warning("heartbeat ping failed")
            except Exception:  # noqa: BLE001 - keep the loop alive
                log.exception("sampler iteration failed")
            time.sleep(max(10, int(config.get("sample_seconds", 60))))

    @asynccontextmanager
    async def lifespan(_: FastAPI):
        metrics.start_cpu_sampler()
        threading.Thread(target=sampler, daemon=True, name="sampler").start()
        yield

    app = FastAPI(title="Laptop Monitor", version="1.0.0", lifespan=lifespan)
    app.state.config = config

    def require_token(request: Request, token: Optional[str] = Query(default=None)) -> None:
        expected = app.state.config.get("auth_token")
        provided = request.headers.get("x-auth-token") or token
        if not expected or not provided or not hmac.compare_digest(provided, expected):
            raise HTTPException(status_code=401, detail="invalid or missing token")

    @app.get("/api/health")
    def health() -> dict:
        return {"ok": True}

    @app.get("/api/status")
    def status(_: None = Depends(require_token)) -> dict:
        data = metrics.gather_status(app.state.config)
        data["active_alerts"] = alerts.active()
        return data

    @app.get("/api/history")
    def get_history(
        hours: int = Query(default=24, ge=1, le=168),
        _: None = Depends(require_token),
    ) -> dict:
        return {"hours": hours, "samples": history.query(hours)}

    @app.get("/api/fs/roots")
    def fs_roots(_: None = Depends(require_token)) -> dict:
        return {"read_only": True, "roots": files.roots(app.state.config)}

    @app.get("/api/fs/list")
    def fs_list(
        request: Request,
        path: str = Query(min_length=1),
        hidden: bool = False,
        _: None = Depends(require_token),
    ) -> dict:
        try:
            return files.list_dir(app.state.config, path, include_hidden=hidden)
        except HTTPException as exc:
            if exc.status_code in (401, 403):
                audit.warning("fs denied path=%s ip=%s", path, _client_ip(request))
            raise

    @app.get("/api/fs/download")
    def fs_download(
        request: Request,
        path: str = Query(min_length=1),
        _: None = Depends(require_token),
    ) -> FileResponse:
        try:
            target, media_type = files.download_target(app.state.config, path)
        except HTTPException as exc:
            if exc.status_code == 403:
                audit.warning("fs denied path=%s ip=%s", path, _client_ip(request))
            raise
        audit.info("fs download path=%s ip=%s", path, _client_ip(request))
        return FileResponse(target, media_type=media_type, filename=target.name)

    @app.post("/api/action")
    def run_action(
        payload: ActionRequest,
        request: Request,
        _: None = Depends(require_token),
    ) -> dict:
        ip = _client_ip(request)
        if _action_blocked(ip):
            audit.warning("action rate-limited ip=%s action=%s", ip, payload.action)
            raise HTTPException(status_code=429, detail="too many attempts; try again later")

        pin = app.state.config.get("action_pin")
        if not pin or not hmac.compare_digest(payload.pin, str(pin)):
            _record_action_failure(ip)
            audit.warning("action denied ip=%s action=%s", ip, payload.action)
            raise HTTPException(status_code=403, detail="invalid pin")

        _clear_action_failures(ip)
        try:
            result = actions.perform(payload.action, payload.target, app.state.config)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        audit.info("action=%s target=%s ip=%s", payload.action, payload.target or "-", ip)
        return result

    return app
