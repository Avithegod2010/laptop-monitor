# Laptop Monitor

Turn a spare Windows laptop into a monitored home server, and watch it from your
phone over the local network.

- **`laptop-agent/`** — a small Python collector: battery, CPU, RAM, disks,
  temperatures, network throughput, services and uptime, plus 48 h of history,
  [ntfy](https://ntfy.sh) alarms, and power actions behind a PIN.
- **`android-app/`** — a native Kotlin + Jetpack Compose dashboard with a
  battery ring, resource cards, 24 h sparklines, the service list and confirmed
  actions.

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

## Security model

- The collector is **LAN-only by design** — do not port-forward it.
- Reads require `X-Auth-Token`; power and service actions additionally require
  the PIN, rate-limited after five failures and written to an audit log.
- Only services listed in `watched_services` can be restarted.
- The Android app keeps the token and PIN encrypted with an Android Keystore
  key, excludes them from backups, and can require biometrics to open.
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
