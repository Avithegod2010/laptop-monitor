"""Collect live system metrics for the laptop."""

from __future__ import annotations

import ctypes
import json
import os
import platform
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
import xml.etree.ElementTree as ET
from typing import Any, Optional

import psutil
import requests

try:  # Windows-only standard library module.
    import winreg  # type: ignore
except ImportError:  # pragma: no cover - non-Windows
    winreg = None

_BATTERY_HEALTH_TTL = 21600.0
_TEMP_TTL = 10.0

_battery_cache: dict[str, Any] = {"ts": 0.0, "value": None}
_temp_cache: dict[str, Any] = {"ts": 0.0, "value": []}
_net_lock = threading.Lock()
_net_cache: dict[str, Any] = {
    "ts": None,
    "rx": 0,
    "tx": 0,
    "rx_kbps": 0.0,
    "tx_kbps": 0.0,
}
_cpu_lock = threading.Lock()
_cpu_cache: dict[str, Any] = {"percent": 0.0, "per_core": []}
_cpu_thread: Optional[threading.Thread] = None


def _cpu_sampler_loop() -> None:
    """Keep a continuously refreshed CPU reading independent of API calls."""
    while True:
        total = psutil.cpu_percent(interval=None)
        per_core = psutil.cpu_percent(interval=None, percpu=True)
        with _cpu_lock:
            _cpu_cache["percent"] = round(total, 1)
            _cpu_cache["per_core"] = [round(value, 1) for value in per_core]
        time.sleep(2)


def start_cpu_sampler() -> None:
    global _cpu_thread
    with _cpu_lock:
        if _cpu_thread is not None and _cpu_thread.is_alive():
            return
        _cpu_thread = threading.Thread(target=_cpu_sampler_loop, daemon=True, name="cpu-sampler")
        _cpu_thread.start()


def cpu_snapshot() -> dict:
    with _cpu_lock:
        return {
            "percent": _cpu_cache["percent"],
            "per_core": list(_cpu_cache["per_core"]),
        }


def _no_window() -> int:
    return getattr(subprocess, "CREATE_NO_WINDOW", 0)


def _run_powershell(script: str, timeout: float = 10.0) -> str:
    try:
        result = subprocess.run(
            ["powershell", "-NoProfile", "-NonInteractive", "-Command", script],
            capture_output=True,
            text=True,
            timeout=timeout,
            creationflags=_no_window(),
        )
        return result.stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return ""


_battery_read_lock = threading.Lock()
_battery_read_cache: dict[str, Any] = {"ts": 0.0, "value": None}
_BATTERY_READ_TTL = 30.0


def _session_id() -> int:
    try:
        session = ctypes.c_ulong()
        if ctypes.windll.kernel32.ProcessIdToSessionId(os.getpid(), ctypes.byref(session)):
            return int(session.value)
    except Exception:
        pass
    return -1


def _battery_from_subprocess() -> Optional[dict]:
    code = (
        "import json, psutil\n"
        "b = psutil.sensors_battery()\n"
        "print(json.dumps({'percent': b.percent, 'plugged': b.power_plugged, 'secsleft': b.secsleft}) if b else 'null')\n"
    )
    try:
        result = subprocess.run(
            [sys.executable, "-c", code],
            capture_output=True,
            text=True,
            timeout=4,
            creationflags=_no_window(),
        )
        text = result.stdout.strip()
        if result.returncode == 0 and text and text != "null":
            data = json.loads(text)
            return {
                "percent": data.get("percent"),
                "plugged": data.get("plugged"),
                "secsleft": data.get("secsleft"),
            }
    except (OSError, subprocess.SubprocessError, json.JSONDecodeError):
        pass
    return None


def read_battery(force: bool = False) -> Optional[dict]:
    now = time.time()
    with _battery_read_lock:
        cached = _battery_read_cache["value"]
        if not force and cached is not None and now - _battery_read_cache["ts"] < _BATTERY_READ_TTL:
            return cached
    value: Optional[dict]
    if _session_id() == 0:
        value = _battery_from_subprocess()
    else:
        try:
            battery = psutil.sensors_battery()
            value = (
                {
                    "percent": battery.percent,
                    "plugged": battery.power_plugged,
                    "secsleft": battery.secsleft,
                }
                if battery is not None
                else None
            )
        except Exception:
            value = None
    with _battery_read_lock:
        _battery_read_cache["ts"] = now
        _battery_read_cache["value"] = value
    return value


def _battery_health_powercfg() -> Optional[dict]:
    """Read design vs full-charge capacity from a powercfg XML report."""
    handle, path = tempfile.mkstemp(prefix="battery-", suffix=".xml")
    os.close(handle)
    try:
        subprocess.run(
            ["powercfg", "/batteryreport", "/xml", "/output", path],
            capture_output=True,
            timeout=30,
            creationflags=_no_window(),
        )
        if not os.path.exists(path) or os.path.getsize(path) == 0:
            return None
        root = ET.parse(path).getroot()
    except (OSError, subprocess.SubprocessError, ET.ParseError):
        return None
    finally:
        try:
            os.remove(path)
        except OSError:
            pass

    design = 0
    full = 0
    for element in root.iter():
        if not element.text:
            continue
        tag = element.tag.rsplit("}", 1)[-1]
        try:
            value = int(float(element.text))
        except ValueError:
            continue
        if tag == "DesignCapacity":
            design += value
        elif tag == "FullChargeCapacity":
            full += value

    if design <= 0 or full <= 0:
        return None
    return {
        "design_capacity_mwh": design,
        "full_charge_capacity_mwh": full,
        "health_percent": round(full / design * 100.0, 1),
    }


def battery_health() -> Optional[dict]:
    now = time.time()
    if _battery_cache["value"] is not None and now - _battery_cache["ts"] < _BATTERY_HEALTH_TTL:
        return _battery_cache["value"]
    value = _battery_health_powercfg()
    _battery_cache["ts"] = now
    _battery_cache["value"] = value
    return value


def _temps_from_lhm() -> list[dict]:
    """Temperatures exposed by LibreHardwareMonitor through WMI (via CIM)."""
    script = (
        "Get-CimInstance -Namespace root/LibreHardwareMonitor -ClassName Sensor "
        "-ErrorAction SilentlyContinue | "
        "Where-Object { $_.SensorType -eq 'Temperature' -and $_.Value -ne $null } | "
        "Select-Object Name,Value | ConvertTo-Json -Compress"
    )
    output = _run_powershell(script, timeout=8)
    if not output:
        return []
    try:
        data = json.loads(output)
    except json.JSONDecodeError:
        return []
    if isinstance(data, dict):
        data = [data]
    result: list[dict] = []
    for item in data:
        try:
            result.append({
                "name": str(item.get("Name")),
                "celsius": round(float(item.get("Value")), 1),
            })
        except (TypeError, ValueError):
            continue
    return result


def _temps_from_psutil() -> list[dict]:
    try:
        raw = psutil.sensors_temperatures()
    except (AttributeError, OSError):
        return []
    result: list[dict] = []
    for group, entries in raw.items():
        for entry in entries:
            if entry.current is not None:
                result.append({
                    "name": entry.label or group,
                    "celsius": round(float(entry.current), 1),
                })
    return result


_LHM_TTL = 5.0
_LHM_FAIL_TTL = 15.0
_lhm_cache: dict[str, Any] = {"ts": 0.0, "value": None, "ok": False, "key": None}
_lhm_lock = threading.Lock()
_battery_temp_cache: dict[str, Any] = {"ts": 0.0, "value": None}
_BATTERY_TEMP_TTL = 300.0
_SENSOR_NUMBER = re.compile(r"-?\d+(?:\.\d+)?")


def _sensor_number(text: Any) -> Optional[float]:
    """LHM reports values as strings such as "42.0 °C" or "1200 RPM"."""
    match = _SENSOR_NUMBER.search(str(text or ""))
    return float(match.group()) if match else None


def _walk_lhm(node: dict, out: list[dict]) -> None:
    sensor_id = str(node.get("SensorId") or "")
    if sensor_id:
        parts = [part for part in sensor_id.split("/") if part]
        kind = parts[-2] if len(parts) >= 2 else ""
        device = parts[0] if parts else ""
        value = _sensor_number(node.get("Value"))
        if kind and value is not None:
            out.append({
                "id": sensor_id,
                "device": device,
                "kind": kind,
                "name": str(node.get("Text") or "").strip(),
                "value": value,
            })
    for child in node.get("Children") or []:
        if isinstance(child, dict):
            _walk_lhm(child, out)


def _summarize_sensors(raw: list[dict]) -> dict:
    temps = [item for item in raw if item["kind"] == "temperature"]
    fans = [item for item in raw if item["kind"] == "fan"]
    powers = [item for item in raw if item["kind"] == "power"]

    def first(pool: list[dict], wanted: tuple[str, ...]) -> Optional[dict]:
        for needle in wanted:
            for item in pool:
                if needle in item["name"].lower():
                    return item
        return max(pool, key=lambda item: item["value"]) if pool else None

    def on_device(devices: tuple[str, ...]) -> list[dict]:
        return [
            item for item in temps
            if any(item["device"].startswith(prefix) for prefix in devices)
        ]

    cpu_pool = on_device(("intelcpu", "amdcpu", "cpu"))
    gpu_pool = on_device(("gpu",))
    battery_pool = on_device(("battery",))
    disk_pool = on_device(("hdd", "nvme", "ssd"))

    cpu = first(cpu_pool, ("package", "tctl", "tdie", "core max", "core average"))
    gpu = first(gpu_pool, ("hot spot", "core", "gpu"))
    battery = first(battery_pool, ("battery",))
    cpu_power = first([item for item in powers if item["device"].startswith(("intelcpu", "amdcpu", "cpu"))],
                      ("package", "cpu package"))
    gpu_power = first([item for item in powers if item["device"].startswith("gpu")], ("package", "gpu"))

    return {
        "available": True,
        "cpu_temp_c": round(cpu["value"], 1) if cpu else None,
        "gpu_temp_c": round(gpu["value"], 1) if gpu else None,
        "battery_temp_c": round(battery["value"], 1) if battery else None,
        "cpu_power_w": round(cpu_power["value"], 1) if cpu_power else None,
        "gpu_power_w": round(gpu_power["value"], 1) if gpu_power else None,
        "fans": [
            {"name": item["name"], "rpm": round(item["value"])}
            for item in fans if item["value"] > 0
        ],
        "storage": [
            {"name": item["name"], "celsius": round(item["value"], 1)} for item in disk_pool
        ],
    }


_gpu_cache: dict[str, Any] = {"ts": 0.0, "value": None}
_GPU_TTL = 5.0


def read_nvidia_gpu() -> Optional[dict]:
    """NVIDIA GPUs expose temperature and load without admin rights."""
    now = time.time()
    if now - _gpu_cache["ts"] < _GPU_TTL:
        return _gpu_cache["value"]
    exe = shutil.which("nvidia-smi") or r"C:\Windows\System32\nvidia-smi.exe"
    value: Optional[dict] = None
    if os.path.exists(exe):
        query = "name,temperature.gpu,utilization.gpu,memory.used,memory.total,fan.speed"
        try:
            result = subprocess.run(
                [exe, "--query-gpu=" + query, "--format=csv,noheader,nounits"],
                capture_output=True,
                text=True,
                timeout=4,
                creationflags=_no_window(),
            )
            line = (result.stdout or "").strip().splitlines()
            if result.returncode == 0 and line:
                parts = [part.strip() for part in line[0].split(",")]
                if len(parts) >= 5:
                    def as_number(text: str) -> Optional[float]:
                        try:
                            return float(text)
                        except (TypeError, ValueError):
                            return None

                    value = {
                        "name": parts[0],
                        "temp_c": as_number(parts[1]),
                        "util_pct": as_number(parts[2]),
                        "mem_used_mb": as_number(parts[3]),
                        "mem_total_mb": as_number(parts[4]),
                        "fan_pct": as_number(parts[5]) if len(parts) > 5 else None,
                    }
        except (OSError, subprocess.SubprocessError):
            value = None
    _gpu_cache.update({"ts": now, "value": value})
    return value


def _with_gpu(summary: Optional[dict], gpu: Optional[dict]) -> Optional[dict]:
    if not gpu or not gpu.get("temp_c"):
        return summary
    if summary is None:
        return {
            "available": True,
            "cpu_temp_c": None,
            "gpu_temp_c": gpu["temp_c"],
            "battery_temp_c": None,
            "cpu_power_w": None,
            "gpu_power_w": None,
            "gpu_name": gpu.get("name"),
            "gpu_util_pct": gpu.get("util_pct"),
            "gpu_mem_used_mb": gpu.get("mem_used_mb"),
            "gpu_mem_total_mb": gpu.get("mem_total_mb"),
            "fans": [],
            "storage": [],
        }
    if not summary.get("gpu_temp_c"):
        summary["gpu_temp_c"] = gpu["temp_c"]
    summary["gpu_name"] = gpu.get("name")
    summary["gpu_util_pct"] = gpu.get("util_pct")
    summary["gpu_mem_used_mb"] = gpu.get("mem_used_mb")
    summary["gpu_mem_total_mb"] = gpu.get("mem_total_mb")
    if gpu.get("fan_pct") is not None and not summary.get("fans"):
        summary["fans"] = [{"name": "GPU", "rpm": round(gpu["fan_pct"])}]
    return summary


def read_sensors(config: Optional[dict] = None) -> Optional[dict]:
    """Summarised sensors from LibreHardwareMonitor, with NVIDIA as a fallback."""
    return _with_gpu(_read_lhm(config), read_nvidia_gpu())


def _read_lhm(config: Optional[dict] = None) -> Optional[dict]:
    """Summarised sensors from LibreHardwareMonitor's web server, or None."""
    url = str((config or {}).get("lhm_url") or "").strip()
    if not url:
        return None
    now = time.time()
    with _lhm_lock:
        cached = _lhm_cache["value"]
        age = now - _lhm_cache["ts"]
        ttl = _LHM_TTL if _lhm_cache["ok"] else _LHM_FAIL_TTL
        if _lhm_cache["key"] == url and cached is not None and age < ttl:
            return cached
        if _lhm_cache["key"] == url and not _lhm_cache["ok"] and age < ttl:
            return None
    summary: Optional[dict] = None
    try:
        response = requests.get(url, timeout=2.5)
        response.raise_for_status()
        raw: list[dict] = []
        _walk_lhm(response.json(), raw)
        if raw:
            summary = _summarize_sensors(raw)
    except (requests.RequestException, ValueError):
        summary = None
    with _lhm_lock:
        _lhm_cache.update({"ts": now, "value": summary, "ok": summary is not None, "key": url})
    return summary


def _battery_temperature_wmi() -> Optional[float]:
    """Battery temperature from ACPI, if the firmware publishes it (tenths of K)."""
    script = (
        "$b = Get-CimInstance -Namespace root/wmi -ClassName BatteryStatus -ErrorAction SilentlyContinue | "
        "Select-Object -First 1; if ($b -and $b.Temperature -gt 0) { $b.Temperature }"
    )
    output = _run_powershell(script, timeout=6)
    if not output:
        return None
    try:
        raw = float(output.strip().splitlines()[-1])
    except (ValueError, IndexError):
        return None
    if raw <= 0:
        return None
    celsius = raw / 10.0 - 273.15
    if not -20.0 <= celsius <= 120.0:
        return None
    return round(celsius, 1)


def battery_temperature(sensors: Optional[dict] = None) -> Optional[float]:
    """Battery temperature from LHM, falling back to ACPI. None when unavailable."""
    if sensors and sensors.get("battery_temp_c") is not None:
        return float(sensors["battery_temp_c"])
    now = time.time()
    if now - _battery_temp_cache["ts"] < _BATTERY_TEMP_TTL:
        return _battery_temp_cache["value"]
    value = _battery_temperature_wmi()
    _battery_temp_cache.update({"ts": now, "value": value})
    return value


def temperatures(config: Optional[dict] = None) -> list[dict]:
    now = time.time()
    if now - _temp_cache["ts"] < _TEMP_TTL:
        return _temp_cache["value"]
    sensors = read_sensors(config)
    if sensors:
        values = [
            {"name": name, "celsius": celsius}
            for name, celsius in (
                ("CPU", sensors.get("cpu_temp_c")),
                ("GPU", sensors.get("gpu_temp_c")),
                ("Battery", sensors.get("battery_temp_c")),
            )
            if celsius is not None
        ]
        values.extend(
            {"name": item["name"], "celsius": item["celsius"]}
            for item in sensors.get("storage", [])
        )
    else:
        values = _temps_from_lhm() or _temps_from_psutil()
    _temp_cache["ts"] = now
    _temp_cache["value"] = values
    return values


def _pending_reboot() -> bool:
    if winreg is None:
        return False
    keys = [
        r"SOFTWARE\Microsoft\Windows\CurrentVersion\WindowsUpdate\Auto Update\RebootRequired",
        r"SOFTWARE\Microsoft\Windows\CurrentVersion\Component Based Servicing\RebootPending",
    ]
    for key_path in keys:
        try:
            key = winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, key_path)
            key.Close()
            return True
        except OSError:
            continue
    try:
        key = winreg.OpenKey(
            winreg.HKEY_LOCAL_MACHINE,
            r"SYSTEM\CurrentControlSet\Control\Session Manager",
        )
        try:
            value, _ = winreg.QueryValueEx(key, "PendingFileRenameOperations")
            if value:
                return True
        finally:
            key.Close()
    except OSError:
        pass
    return False


def _service_status(names: list[str]) -> list[dict]:
    result: list[dict] = []
    for name in names:
        entry = {"name": name, "display_name": None, "status": "not_found"}
        try:
            service = psutil.win_service_get(name)
            info = service.as_dict()
            entry["display_name"] = info.get("display_name") or name
            entry["status"] = info.get("status") or "unknown"
        except Exception:  # noqa: BLE001 - missing service is expected
            pass
        result.append(entry)
    return result


def _port_status(items: list[dict]) -> list[dict]:
    result: list[dict] = []
    for item in items or []:
        host = item.get("host") or "127.0.0.1"
        port = item.get("port")
        is_open = False
        if port:
            try:
                with socket.create_connection((host, int(port)), timeout=1.0):
                    is_open = True
            except OSError:
                is_open = False
        result.append({"host": host, "port": port, "open": is_open})
    return result


def _interfaces() -> list[dict]:
    addresses = psutil.net_if_addrs()
    stats = psutil.net_if_stats()
    result: list[dict] = []
    for name, entries in addresses.items():
        if name in stats and not stats[name].isup:
            continue
        for entry in entries:
            if entry.family == socket.AF_INET and not entry.address.startswith("127."):
                result.append({"interface": name, "ip": entry.address})
    return result


def _network() -> dict:
    counter = psutil.net_io_counters()
    now = time.time()
    with _net_lock:
        if _net_cache["ts"] is not None:
            delta = max(now - _net_cache["ts"], 0.001)
            rx = max(counter.bytes_recv - _net_cache["rx"], 0)
            tx = max(counter.bytes_sent - _net_cache["tx"], 0)
            _net_cache["rx_kbps"] = round(rx / delta / 1024.0, 1)
            _net_cache["tx_kbps"] = round(tx / delta / 1024.0, 1)
        _net_cache["ts"] = now
        _net_cache["rx"] = counter.bytes_recv
        _net_cache["tx"] = counter.bytes_sent
        return {
            "interfaces": _interfaces(),
            "rx_kbps": _net_cache["rx_kbps"],
            "tx_kbps": _net_cache["tx_kbps"],
        }


def gather_status(config: dict, refresh_probes: bool = False) -> dict:
    sensors = read_sensors(config)
    battery_read = read_battery(force=refresh_probes)
    battery: dict[str, Any] = {"percent": None, "plugged": None, "seconds_left": None}
    if battery_read:
        percent = battery_read.get("percent")
        if percent is not None:
            battery["percent"] = round(float(percent), 1)
        battery["plugged"] = bool(battery_read.get("plugged"))
        seconds = battery_read.get("secsleft")
        if (
            isinstance(seconds, (int, float))
            and seconds not in (psutil.POWER_TIME_UNLIMITED, psutil.POWER_TIME_UNKNOWN)
            and seconds >= 0
        ):
            battery["seconds_left"] = int(seconds)
    health = battery_health() if refresh_probes else _battery_cache["value"]
    if health:
        battery.update(health)
    # Not every laptop exposes this; the app hides the row when it is None.
    battery_temp = battery_temperature(sensors)
    battery["temperature_c"] = battery_temp

    virtual = psutil.virtual_memory()
    swap = psutil.swap_memory()
    frequency = psutil.cpu_freq()

    cpu_state = cpu_snapshot()
    cpu = {
        "percent": cpu_state["percent"],
        "per_core": cpu_state["per_core"],
        "cores": psutil.cpu_count(logical=True),
        "physical_cores": psutil.cpu_count(logical=False),
        "freq_mhz": round(frequency.current) if frequency else None,
    }

    memory = {
        "percent": round(virtual.percent, 1),
        "used_gb": round(virtual.used / 2**30, 2),
        "total_gb": round(virtual.total / 2**30, 2),
        "swap_percent": round(swap.percent, 1),
    }

    disks: list[dict] = []
    for partition in psutil.disk_partitions(all=False):
        if "cdrom" in partition.opts.lower() or not partition.fstype:
            continue
        try:
            usage = psutil.disk_usage(partition.mountpoint)
        except OSError:
            continue
        disks.append({
            "mount": partition.mountpoint,
            "fstype": partition.fstype,
            "percent": round(usage.percent, 1),
            "used_gb": round(usage.used / 2**30, 2),
            "free_gb": round(usage.free / 2**30, 2),
            "total_gb": round(usage.total / 2**30, 2),
        })

    return {
        "timestamp": int(time.time()),
        "clock": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "hostname": platform.node(),
        "os": f"{platform.system()} {platform.release()}",
        "uptime_seconds": int(time.time() - psutil.boot_time()),
        "battery": battery,
        "cpu": cpu,
        "memory": memory,
        "disks": disks,
        "temperatures": temperatures(config) if refresh_probes else list(_temp_cache["value"]),
        "sensors": sensors or {"available": False},
        "network": _network(),
        "services": _service_status(config.get("watched_services", [])),
        "ports": _port_status(config.get("watched_ports", [])),
        "pending_reboot": _pending_reboot(),
    }
