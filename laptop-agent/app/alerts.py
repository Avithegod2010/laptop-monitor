"""Rule engine that pushes alarms to ntfy."""

from __future__ import annotations

import logging
import threading
import time
from typing import Any

import requests

log = logging.getLogger("laptop-monitor.alerts")

_state: dict[str, dict[str, Any]] = {}
_lock = threading.Lock()


def _notify(config: dict, title: str, message: str, priority: str = "default", tags: str = "bell") -> None:
    topic = config.get("ntfy_topic")
    server = (config.get("ntfy_server") or "https://ntfy.sh").rstrip("/")
    if not topic:
        return
    headers = {"Title": title, "Priority": priority, "Tags": tags}
    token = config.get("ntfy_token")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    try:
        requests.post(f"{server}/{topic}", data=message.encode("utf-8"), headers=headers, timeout=10)
    except requests.RequestException as exc:  # noqa: BLE001 - notification is best effort
        log.warning("ntfy notification failed: %s", exc)


def _rule(
    name: str,
    condition: bool,
    config: dict,
    title: str,
    message: str,
    priority: str = "default",
    tags: str = "warning",
) -> None:
    now = time.time()
    cooldown = float(config.get("thresholds", {}).get("cooldown_minutes", 30)) * 60
    with _lock:
        state = _state.setdefault(name, {"active": False, "last": 0.0})
        if condition:
            if not state["active"] or now - state["last"] >= cooldown:
                _notify(config, title, message, priority, tags)
                state["last"] = now
            state["active"] = True
        else:
            if state["active"]:
                _notify(config, f"Resolved: {title}", "Back to normal.", "low", "white_check_mark")
            state["active"] = False


def evaluate(status: dict, config: dict) -> None:
    thresholds = config.get("thresholds", {})
    battery = status.get("battery", {})
    percent = battery.get("percent")
    plugged = battery.get("plugged")

    low = float(thresholds.get("battery_low_pct", 20))
    critical = float(thresholds.get("battery_critical_pct", 5))

    if percent is not None:
        _rule(
            "battery_low",
            (not plugged) and percent < low,
            config,
            "Battery low",
            f"Battery is at {percent:.0f}% and the laptop is on battery.",
            "high",
            "battery",
        )
        _rule(
            "battery_critical",
            (not plugged) and percent < critical,
            config,
            "Battery critical",
            f"Battery is at {percent:.0f}%. Plug in now.",
            "urgent",
            "rotating_light",
        )

    temperatures = [
        entry.get("celsius")
        for entry in status.get("temperatures", [])
        if entry.get("celsius") is not None
    ]
    if temperatures:
        hottest = max(temperatures)
        _rule(
            "temp_high",
            hottest > float(thresholds.get("temp_high_c", 85)),
            config,
            "High temperature",
            f"Hottest sensor is at {hottest:.0f} °C.",
            "high",
            "fire",
        )

    free_space = [
        disk.get("free_gb")
        for disk in status.get("disks", [])
        if disk.get("free_gb") is not None
    ]
    if free_space:
        least = min(free_space)
        _rule(
            "disk_low",
            least < float(thresholds.get("disk_low_gb", 10)),
            config,
            "Low disk space",
            f"Only {least:.1f} GB free on a monitored drive.",
            "high",
            "floppy_disk",
        )

    stopped = [
        service["name"]
        for service in status.get("services", [])
        if service.get("status") in ("stopped", "stop_pending", "paused")
    ]
    _rule(
        "service_down",
        bool(stopped),
        config,
        "Service stopped",
        "Stopped: " + ", ".join(stopped) if stopped else "",
        "high",
        "gear",
    )

    closed = [
        f"{entry['host']}:{entry['port']}"
        for entry in status.get("ports", [])
        if not entry.get("open")
    ]
    _rule(
        "port_closed",
        bool(closed),
        config,
        "Port closed",
        "Unreachable: " + ", ".join(closed) if closed else "",
        "high",
        "electric_plug",
    )

    reboot_state = _state.setdefault("reboot_pending", {"active": False, "last": 0.0, "first_seen": None})
    now = time.time()
    if status.get("pending_reboot"):
        if reboot_state.get("first_seen") is None:
            reboot_state["first_seen"] = now
        days = (now - reboot_state["first_seen"]) / 86400.0
        _rule(
            "reboot_pending",
            days >= float(thresholds.get("reboot_pending_days", 7)),
            config,
            "Reboot pending",
            f"Windows has needed a restart for {days:.0f} day(s).",
            "default",
            "arrows_counterclockwise",
        )
    else:
        reboot_state["first_seen"] = None
        _rule("reboot_pending", False, config, "Reboot pending", "")

    power_state = _state.setdefault("power_state", {"value": None})
    if plugged is not None:
        if power_state.get("value") is True and plugged is False:
            _notify(
                config,
                "Power lost",
                "The laptop switched to battery power.",
                "high",
                "battery",
            )
        power_state["value"] = plugged

    auto_state = _state.setdefault("auto_shutdown", {"done": False})
    if config.get("auto_shutdown_on_critical") and percent is not None and not plugged and percent < critical:
        if not auto_state["done"]:
            from . import actions

            try:
                actions.perform("shutdown", None, config)
            except Exception:  # noqa: BLE001 - never crash the sampler
                log.exception("auto shutdown failed")
            auto_state["done"] = True
    else:
        auto_state["done"] = False


def active() -> list[str]:
    with _lock:
        return sorted(name for name, state in _state.items() if state.get("active"))
