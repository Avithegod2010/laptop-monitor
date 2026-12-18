# Orbit (Laptop Monitor)

Check a Windows laptop’s battery, CPU load and free disk space from your Android phone. A Python collector runs on the laptop; the Android dashboard reads it over your trusted local network.

**[Set up the collector and Android app](#quick-start)** · [Build the app in CI](#building-in-ci) · [Read the security model](#security-model)

- **`laptop-agent/`** — a small Python collector: battery, CPU, RAM, disks,
  temperatures, network throughput, services and uptime, plus 48 h of history,
  [ntfy](https://ntfy.sh) alarms, and power actions behind a PIN.
- **`android-app/`** — a native Kotlin + Jetpack Compose dashboard with a
  battery ring, resource cards, 24 h sparklines, the service list, a read-only
  file browser and confirmed actions.

No cloud account, no port forwarding and no VPN: everything stays on your Wi-Fi
except the optional alarm pushes.

```
Android app  ──HTTP + token──▶  laptop-agent (LAN, :8765)
laptop-agent ──HTTP push────▶  ntfy.sh  ──push──▶  ntfy app
```

## Quick start

### 1. Collector

```powershell
cd laptop-agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe run.py
```

The first run writes `config.json` with a random `auth_token`, a random
`action_pin` and a random `ntfy_topic`. That file is git-ignored — read the
values from it, never commit it.

To start the collector hidden at logon and restart it if it exits, run this once
in an **Administrator** PowerShell:

```powershell
cd laptop-agent
.\register-logon-task.ps1
```

See [`laptop-agent/README.md`](laptop-agent/README.md) for configuration,
endpoints and reliability notes.

### 2. Android app

```bash
cd android-app
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open **Settings** and enter the server URL (`http://<laptop-lan-ip>:8765`), the
`auth_token` and the `action_pin` from `laptop-agent/config.json`, then hit
**Save & test**.

The app refreshes on open, on resume, every 10 minutes while visible, and on
demand. Alarms arrive through the ntfy app: subscribe to the `ntfy_topic` from
the collector config.

## Temperatures and fans

CPU, GPU, fan and disk sensors come from
[LibreHardwareMonitor](https://github.com/LibreHardwareMonitor/LibreHardwareMonitor),
which runs alongside the collector and exposes a local JSON feed:

```powershell
# in an Administrator PowerShell, once
.\tools\setup-lhm.ps1
```

Then open LibreHardwareMonitor once and tick **Options → Remote Web Server →
Run** (port 8085). The collector reads `lhm_url` from `config.json` and adds
CPU/GPU/battery temperatures, fan speeds and package power to `/api/status`.

NVIDIA GPUs also report temperature, load and VRAM through `nvidia-smi`, which
needs no administrator rights — so the GPU tile works even without LHM.
Battery temperature is shown only when the firmware publishes it; it is
`null` otherwise, and the app hides the row.

## Sharing folders (read-only)

```json
"file_browser": {
  "enabled": true,
  "read_only": true,
  "max_download_mb": 512,
  "roots": [{ "name": "E", "path": "E:\\\\" }]
}
```

Only the configured roots are visible. Paths are resolved and checked against
the allowlist, so `..` and junctions cannot escape them; there is no upload,
rename or delete endpoint at all. Downloads are audited in `audit.log`.

## Security model

- The collector is **LAN-only by design** — do not port-forward it.
- Reads require `X-Auth-Token`; power and service actions additionally require
  the PIN, rate-limited after five failures and written to an audit log.
- Only services listed in `watched_services` can be restarted.
- The Android app keeps the token and PIN encrypted with an Android Keystore
  key, excludes them from backups, and can require biometrics to open.
- File browsing is read-only and jailed to the folders you list; set
  `"enabled": false` to disable it entirely.
- The default URL in the app is a placeholder; nothing is preconfigured.

## Building in CI

```bash
# fast wiring check, no Android build
circleci run trigger --param build_android=false

# full build, APK published as a workflow artifact
circleci run trigger
```

The Android job uses `cimg/android`, so no local SDK or JDK is required.

## Status

Collector, alarms, history and the Android app are implemented. A true
boot-time Windows service is not included: the collector starts at logon
through a scheduled task.

## License

MIT — see [LICENSE](LICENSE).
