"""Power and service actions requested from the phone."""

from __future__ import annotations

import re
import subprocess

_ALLOWED = {"shutdown", "reboot", "sleep", "restart_service"}
_SERVICE_RE = re.compile(r"^[A-Za-z0-9_.\-]{1,256}$")


def perform(action: str, target: str | None, config: dict) -> dict:
    if action not in _ALLOWED:
        raise ValueError("unsupported action")

    creationflags = getattr(subprocess, "CREATE_NO_WINDOW", 0)

    if action == "shutdown":
        command = ["shutdown", "/s", "/t", "5", "/c", "Laptop Monitor requested shutdown"]
    elif action == "reboot":
        command = ["shutdown", "/r", "/t", "5", "/c", "Laptop Monitor requested restart"]
    elif action == "sleep":
        # SetSuspendState args: Hibernate(0), ForceCritical(1), DisableWakeEvent(0).
        command = ["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"]
    else:
        if not target or not _SERVICE_RE.match(target):
            raise ValueError("invalid service name")
        if target not in config.get("watched_services", []):
            raise ValueError("service is not in the watch list")
        command = [
            "powershell",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            f"Restart-Service -Name '{target}' -Force",
        ]

    subprocess.Popen(command, creationflags=creationflags)
    return {"ok": True, "action": action, "target": target}
