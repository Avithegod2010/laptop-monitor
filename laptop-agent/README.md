# Laptop Monitor — collector

A small Windows background service that exposes battery, CPU, RAM, disk,
temperature, network, service and uptime data over the local network, keeps
24–48 hours of history and pushes alarms to [ntfy](https://ntfy.sh).

The Android client lives in [`../android-app`](../android-app).

## Requirements

- Python 3.10+ on Windows.
- Optional: [LibreHardwareMonitor](https://github.com/LibreHardwareMonitor/LibreHardwareMonitor)
  for CPU/GPU temperatures. Without it the temperature list is simply empty.

## First run

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe run.py
```

The first run creates `config.json` from `config.example.json` with:

- a random `auth_token` (the app sends it as `X-Auth-Token`),
- a random 6-digit `action_pin` (required for power and service actions),
- a random `ntfy_topic` (subscribe to it in the ntfy app).

`config.json` holds secrets and is git-ignored. Never commit or share it.

## Run at logon

```powershell
# Administrator PowerShell, once
.\register-logon-task.ps1
```

This registers the `LaptopMonitorUser` scheduled task, which starts
`run-hidden.vbs` → `run-collector-loop.ps1` at logon:

- `run-collector-loop.ps1` restarts the collector five seconds after any exit.
- `run-hidden.vbs` keeps the window invisible.
- The firewall rule for TCP `8765` is created on the private profile only.

The collector takes about 10–20 s to become ready after startup.

**Known limitation:** a real boot-time service is not provided. Running the
collector as `SYSTEM`/S4U in session 0 stalls on some machines before the port
binds, so the supported setup is a logon task. Enable auto-login if you want it
running without typing a password.

## Reliability and security

- **Watchdog:** the loop restarts the collector after any exit.
- **Rotating logs:** `collector.log` (1 MB × 3) and `audit.log` (500 KB × 3).
- **PIN rate limit:** five wrong action PINs per IP within five minutes return
  HTTP 429. Denied and successful actions are audited without the PIN.
- **Heartbeat (optional):** set `heartbeat_url` to a free
  [healthchecks.io](https://healthchecks.io) ping URL; the collector pings it
  every sample, so silence becomes an alert.

## Endpoints

Everything except `/api/health` requires the token:

```
X-Auth-Token: <auth_token>
```

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/health` | Liveness check, no auth |
| GET | `/api/status` | Full current status |
| GET | `/api/history` | Samples for the last `hours` (default 24) |
| POST | `/api/action` | `shutdown`, `reboot`, `sleep`, `restart_service` |
| GET | `/api/fs/roots` | Shared folders and their free space |
| GET | `/api/fs/list?path=` | Directory listing (read-only) |
| GET | `/api/fs/download?path=` | File download, capped by `max_download_mb` |

Action body:

```json
{ "action": "restart_service", "target": "sshd", "pin": "123456" }
```

Only services listed in `watched_services` can be restarted.

## Configuration highlights

- `watched_services` — Windows service names to monitor and allow restarting.
  Missing services report `not_found` and do not raise alarms.
- `watched_ports` — optional `{ "host": "127.0.0.1", "port": 22 }` entries.
- `thresholds` — battery low/critical, temperature, disk space, reboot age and
  the ntfy cooldown in minutes.
- `auto_shutdown_on_critical` — shut down gracefully at the critical battery
  level. Off by default.
- `heartbeat_url` — optional dead-man's-switch ping URL.
- `sample_seconds` — how often history is recorded and alarms evaluated.
- `ntfy_server` / `ntfy_token` — self-hosted ntfy or an access token on ntfy.sh.
- `lhm_url` — LibreHardwareMonitor's JSON feed
  (`http://127.0.0.1:8085/data.json`); empty disables it. NVIDIA GPUs fall back
  to `nvidia-smi`, so GPU temperature works without LHM.
- `file_browser` — `enabled`, `read_only`, `max_download_mb` and `roots`
  (`[{"name": "E", "path": "E:\\\\"}]`). Read-only is enforced by having no write
  endpoints at all.

## Notes

- **Sleep:** `rundll32 powrprof.dll,SetSuspendState` hibernates when hibernation
  is enabled. Run `powercfg /hibernate off` for true sleep.
- **Temperatures:** install LibreHardwareMonitor and enable *Options → WMI
  provider*. The collector reads the `root/LibreHardwareMonitor` namespace.
- **Security:** keep the token secret, do not port-forward the collector, and
  use a trusted/private Wi-Fi network.
