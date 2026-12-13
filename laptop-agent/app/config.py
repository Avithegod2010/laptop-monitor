"""Configuration loading, defaults and first-run secret generation."""

from __future__ import annotations

import copy
import json
import os
import secrets
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parent.parent
CONFIG_PATH = Path(os.environ.get("LAPTOP_MONITOR_CONFIG", ROOT / "config.json"))

DEFAULTS: dict[str, Any] = {
    "host": "0.0.0.0",
    "port": 8765,
    "auth_token": None,
    "action_pin": None,
    "ntfy_server": "https://ntfy.sh",
    "ntfy_topic": None,
    "ntfy_token": None,
    "heartbeat_url": None,
    "lhm_url": "http://127.0.0.1:8085/data.json",
    "file_browser": {
        "enabled": False,
        "read_only": True,
        "max_download_mb": 512,
        "roots": [],
    },
    "sample_seconds": 60,
    "history_hours": 48,
    "watched_services": [
        "sshd",
        "W3SVC",
        "com.docker.service",
        "MySQL80",
        "postgresql-x64-16",
    ],
    "watched_ports": [],
    "thresholds": {
        "battery_low_pct": 20,
        "battery_critical_pct": 5,
        "temp_high_c": 85,
        "disk_low_gb": 10,
        "reboot_pending_days": 7,
        "cooldown_minutes": 30,
    },
    "auto_shutdown_on_critical": False,
}


def _merge(base: dict, override: dict) -> dict:
    """Recursively merge ``override`` on top of ``base``."""
    result = copy.deepcopy(base)
    for key, value in (override or {}).items():
        if isinstance(value, dict) and isinstance(result.get(key), dict):
            result[key] = _merge(result[key], value)
        else:
            result[key] = value
    return result


def load() -> dict:
    if CONFIG_PATH.exists():
        try:
            with CONFIG_PATH.open("r", encoding="utf-8") as handle:
                return _merge(DEFAULTS, json.load(handle))
        except (OSError, json.JSONDecodeError):
            pass
    return copy.deepcopy(DEFAULTS)


def save(config: dict) -> None:
    CONFIG_PATH.parent.mkdir(parents=True, exist_ok=True)
    with CONFIG_PATH.open("w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=2)
        handle.write("\n")


def ensure() -> dict:
    """Load config, generating any missing secrets, and persist it."""
    config = load()
    changed = False

    if not config.get("auth_token"):
        config["auth_token"] = secrets.token_urlsafe(24)
        changed = True
    if not config.get("action_pin"):
        config["action_pin"] = f"{secrets.randbelow(900000) + 100000}"
        changed = True
    if not config.get("ntfy_topic"):
        config["ntfy_topic"] = "laptop-status-" + secrets.token_hex(4)
        changed = True

    if changed or not CONFIG_PATH.exists():
        save(config)
    return config
