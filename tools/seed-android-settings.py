"""Seed Laptop Monitor's DataStore with URL, token and PIN from config.json.

Writes a preferences_pb protobuf straight into the app's files/datastore, so the
phone does not have to be typed into by hand. The values go in as plaintext and
the app re-encrypts them with the Android Keystore on first launch.

Only lengths are printed; no secret is ever echoed.
"""

from __future__ import annotations

import base64
import json
import os
import pathlib
import subprocess
import sys

ADB = os.environ.get("ADB", "adb")
PKG = "io.github.avithegod.laptopmonitor"
DATSTORE = "files/datastore/laptop_monitor.preferences_pb"
CONFIG = pathlib.Path(__file__).resolve().parents[1] / "laptop-agent" / "config.json"


def varint(value: int) -> bytes:
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        out.append(byte | (0x80 if value else 0))
        if not value:
            return bytes(out)


def field(field_no: int, wire: int) -> bytes:
    return varint((field_no << 3) | wire)


def length_delimited(field_no: int, payload: bytes) -> bytes:
    return field(field_no, 2) + varint(len(payload)) + payload


def as_string(value: str) -> bytes:
    return length_delimited(5, value.encode("utf-8"))


def as_bool(value: bool) -> bytes:
    return field(1, 0) + varint(1 if value else 0)


def entry(key: str, value: bytes) -> bytes:
    # A map entry is { 1: key, 2: value }; preferences() adds the outer field 1.
    return length_delimited(1, key.encode("utf-8")) + length_delimited(2, value)


def preferences(items: dict[str, bytes]) -> bytes:
    return b"".join(length_delimited(1, entry(k, v)) for k, v in items.items())


def parse_keys(blob: bytes) -> list[str]:
    """Minimal reader, used only to prove the blob round-trips."""
    keys: list[str] = []
    i = 0
    while i < len(blob):
        if blob[i] != 0x0A:
            raise ValueError(f"unexpected tag 0x{blob[i]:02x} at {i}")
        i += 1
        length, i = read_varint(blob, i)
        entry_end = i + length
        if blob[i] != 0x0A:
            raise ValueError("entry is missing its key field")
        i += 1
        key_len, i = read_varint(blob, i)
        keys.append(blob[i:i + key_len].decode("utf-8"))
        i = entry_end
    return keys


def read_varint(blob: bytes, i: int) -> tuple[int, int]:
    shift = 0
    value = 0
    while True:
        byte = blob[i]
        i += 1
        value |= (byte & 0x7F) << shift
        if not byte & 0x80:
            return value, i
        shift += 7


def lan_ip() -> str:
    """Best-effort LAN address of this machine (no packets are sent)."""
    import socket as _socket

    probe = _socket.socket(_socket.AF_INET, _socket.SOCK_DGRAM)
    try:
        probe.connect(("8.8.8.8", 80))
        return probe.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        probe.close()


def host_for_phone(config: dict) -> str:
    """The address the phone must dial; the bind host is useless when it is 0.0.0.0."""
    host = str(config.get("host", "") or "")
    if host in ("", "0.0.0.0", "::", "127.0.0.1", "localhost"):
        return lan_ip()
    return host


def run(args: list[str], stdin_text: str | None = None) -> str:
    result = subprocess.run(
        [ADB] + args,
        input=stdin_text,
        capture_output=True,
        text=True,
        timeout=120,
    )
    if result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed: {result.stderr.strip()}")
    return result.stdout.strip()


def main() -> int:
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    base_url = f"http://{host_for_phone(config)}:{config.get('port', 8765)}"
    token = config["auth_token"]
    pin = str(config["action_pin"])

    blob = preferences(
        {
            "base_url": as_string(base_url),
            "token": as_string(token),
            "pin": as_string(pin),
            "theme_id": as_string("neon_mint"),
            "theme_mode": as_string("system"),
            "haptics_enabled": as_bool(True),
        }
    )
    keys = parse_keys(blob)
    assert keys == ["base_url", "token", "pin", "theme_id", "theme_mode", "haptics_enabled"], keys

    run(["shell", "am", "force-stop", PKG])
    run(["shell", "run-as", PKG, "mkdir", "-p", "files/datastore"])
    encoded = base64.b64encode(blob).decode("ascii")
    # One quoted command: otherwise the redirect runs outside run-as.
    run(["shell", f"run-as {PKG} sh -c 'echo {encoded} | base64 -d > {DATSTORE}'"])
    size = run(["shell", "run-as", PKG, "stat", "-c", "%s", DATSTORE])
    print(f"wrote {size} bytes, {len(keys)} keys: {', '.join(keys)}")
    print(f"base_url {base_url}, token {len(token)} chars, pin {len(pin)} digits")
    return 0


if __name__ == "__main__":
    sys.exit(main())
