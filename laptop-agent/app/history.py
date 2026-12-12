"""Tiny SQLite history store for the 24-hour charts."""

from __future__ import annotations

import sqlite3
import time
from pathlib import Path

DB_PATH = Path(__file__).resolve().parent.parent / "history.db"

_SCHEMA = """
CREATE TABLE IF NOT EXISTS samples (
    ts INTEGER PRIMARY KEY,
    battery_pct REAL,
    charging INTEGER,
    cpu_pct REAL,
    mem_pct REAL,
    temp_c REAL,
    disk_free_gb REAL
);
"""

_FIELDS = ["ts", "battery_pct", "charging", "cpu_pct", "mem_pct", "temp_c", "disk_free_gb"]


def _connect() -> sqlite3.Connection:
    connection = sqlite3.connect(DB_PATH, timeout=10)
    connection.execute(_SCHEMA)
    return connection


def insert_sample(sample: dict) -> None:
    ts = int(sample.get("ts") or time.time())
    charging = sample.get("charging")
    values = (
        ts,
        sample.get("battery_pct"),
        int(bool(charging)) if charging is not None else None,
        sample.get("cpu_pct"),
        sample.get("mem_pct"),
        sample.get("temp_c"),
        sample.get("disk_free_gb"),
    )
    connection = _connect()
    try:
        connection.execute(
            "INSERT OR REPLACE INTO samples (ts, battery_pct, charging, cpu_pct, mem_pct, temp_c, disk_free_gb)"
            " VALUES (?, ?, ?, ?, ?, ?, ?)",
            values,
        )
        connection.execute("DELETE FROM samples WHERE ts < ?", (ts - 48 * 3600,))
        connection.commit()
    finally:
        connection.close()


def query(hours: int = 24) -> list[dict]:
    since = int(time.time()) - int(hours) * 3600
    connection = _connect()
    try:
        rows = connection.execute(
            "SELECT ts, battery_pct, charging, cpu_pct, mem_pct, temp_c, disk_free_gb"
            " FROM samples WHERE ts >= ? ORDER BY ts",
            (since,),
        ).fetchall()
    finally:
        connection.close()
    return [dict(zip(_FIELDS, row)) for row in rows]
