# Laptop Monitor — Android app

Native Kotlin + Jetpack Compose client for the [collector](../laptop-agent).

## Build

```bash
./gradlew :app:assembleDebug
# or
./gradlew :app:bundleRelease
```

Requirements: JDK 17 and the Android SDK with API 35. In CI the same command
runs on the `cimg/android` image (see [`.circleci/config.yml`](../.circleci/config.yml)).

Release builds are unsigned by default; add your own signing config or sign the
APK afterwards.

## Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Configure

Open **Settings**:

| Field | Value |
| --- | --- |
| Server URL | `http://<laptop-lan-ip>:8765` |
| Auth token | `auth_token` from `laptop-agent/config.json` |
| Action PIN | `action_pin` from `laptop-agent/config.json` |

**Save & test** verifies the connection.

## Behaviour

- **Dashboard:** battery ring and health, CPU, memory, temperature, uptime,
  disks, network, services and 24 h sparklines.
- **Refresh:** on open, on resume, every 10 minutes while open, and on demand.
- **Actions:** sleep, reboot, shutdown and service restarts, each behind a
  confirmation dialog and the action PIN.
- **Files:** a read-only browser for the folders the collector shares — tap a
  folder to open it, tap a file to save it to Downloads.
- **Sensors:** CPU/GPU/battery temperatures, fan speeds and package power when
  the collector can read them.
- **Alarms:** delivered by the ntfy app, not by this app.

## Themes and haptics

Six themes — **Neon Mint**, **Midnight**, **Ember**, **Violet**, **Paper** and
**Device** (Material You) — with a System/Light/Dark switch and a haptics
toggle. Warnings use a dedicated amber colour in every theme. Haptics fire on
navigation, refresh, theme changes, saves and confirmations.

## Security

- **Encrypted secrets.** The token and PIN are encrypted with AES-256-GCM under a
  key generated in the Android Keystore; the key never leaves the device.
  Legacy plaintext values are re-encrypted on first launch.
- **No backups.** `allowBackup="false"` plus `res/xml/data_extraction_rules.xml`
  keep the settings out of cloud backups and device transfers.
- **App lock.** Optional (Settings → Security): biometric or device-credential
  prompt on cold start and after a minute in the background. The switch stays
  off when no credential is enrolled, so the app cannot lock you out.
- **Cleartext HTTP** is enabled because the collector is a LAN device. Do not
  expose port 8765 to the internet.
