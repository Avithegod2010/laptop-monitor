"""Entry point for the Laptop Monitor collector."""

from __future__ import annotations

import logging
import os
import socket
import sys
from logging.handlers import RotatingFileHandler

# pythonw.exe provides no stdout/stderr; route them to a console log before use.
if sys.stdout is None or sys.stderr is None:
    _stream_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "collector-console.log")
    _stream = open(_stream_path, "a", buffering=1, encoding="utf-8")
    if sys.stdout is None:
        sys.stdout = _stream
    if sys.stderr is None:
        sys.stderr = _stream

import uvicorn

from app.config import CONFIG_PATH
from app.main import create_app


def _configure_logging() -> None:
    base = os.path.dirname(os.path.abspath(__file__))
    formatter = logging.Formatter("%(asctime)s %(levelname)s %(name)s: %(message)s")
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s: %(message)s",
    )

    collector_file = RotatingFileHandler(
        os.path.join(base, "collector.log"),
        maxBytes=1_000_000,
        backupCount=3,
        encoding="utf-8",
    )
    collector_file.setFormatter(formatter)
    logging.getLogger().addHandler(collector_file)

    audit_file = RotatingFileHandler(
        os.path.join(base, "audit.log"),
        maxBytes=500_000,
        backupCount=3,
        encoding="utf-8",
    )
    audit_file.setFormatter(formatter)
    audit = logging.getLogger("laptop-monitor.audit")
    audit.setLevel(logging.INFO)
    audit.addHandler(audit_file)
    audit.propagate = False


def _lan_ip() -> str:
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.connect(("8.8.8.8", 80))
            return sock.getsockname()[0]
        finally:
            sock.close()
    except OSError:
        return "127.0.0.1"


def main() -> None:
    _configure_logging()
    app = create_app()
    config = app.state.config
    host = config.get("host", "0.0.0.0")
    port = int(config.get("port", 8765))

    print("Laptop Monitor collector")
    print(f"  config : {CONFIG_PATH}")
    print(f"  listen : http://{host}:{port}")
    print(f"  phone  : http://{_lan_ip()}:{port}/api/status")
    print("  token  : see 'auth_token' in config.json")
    print("  ntfy   : see 'ntfy_topic' in config.json")

    uvicorn.run(app, host=host, port=port, log_level="info", log_config=None)


if __name__ == "__main__":
    main()
