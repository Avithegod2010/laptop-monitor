"""Read-only file browsing, restricted to explicitly configured roots.

The collector never writes, moves or deletes anything here: only GET requests
exist, and every path is resolved and checked against the allowlist so ".." or
a symlink cannot escape it.
"""

from __future__ import annotations

import mimetypes
import os
import shutil
import stat as stat_module
from pathlib import Path
from typing import Optional

from fastapi import HTTPException

MAX_ENTRIES = 2000
_WINDOWS_HIDDEN = getattr(stat_module, "FILE_ATTRIBUTE_HIDDEN", 0x2)


def settings(config: dict) -> dict:
    block = config.get("file_browser") or {}
    return {
        "enabled": bool(block.get("enabled")),
        "read_only": bool(block.get("read_only", True)),
        "max_download_mb": int(block.get("max_download_mb") or 512),
        "roots": block.get("roots") or [],
    }


def _is_hidden(entry: os.DirEntry, info: os.stat_result) -> bool:
    if entry.name.startswith("."):
        return True
    attributes = getattr(info, "st_file_attributes", 0)
    return bool(attributes & _WINDOWS_HIDDEN)


def roots(config: dict) -> list[dict]:
    """Configured roots that actually exist, with free space."""
    result: list[dict] = []
    for index, root in enumerate(settings(config)["roots"]):
        try:
            base = Path(str(root.get("path") or "")).resolve(strict=False)
            if not base.is_dir():
                continue
            usage = shutil.disk_usage(base)
        except (OSError, ValueError):
            continue
        result.append({
            "name": str(root.get("name") or base.name or base.drive or f"root{index}"),
            "path": str(base),
            "free_gb": round(usage.free / 2**30, 1),
            "total_gb": round(usage.total / 2**30, 1),
        })
    return result


def _resolve(config: dict, requested: str) -> tuple[Path, Path]:
    cfg = settings(config)
    if not cfg["enabled"]:
        raise HTTPException(status_code=404, detail="file browsing is disabled")
    if not cfg["roots"]:
        raise HTTPException(status_code=404, detail="no folders are shared")
    if not requested:
        raise HTTPException(status_code=400, detail="path is required")
    candidate = Path(requested)
    if not candidate.is_absolute():
        raise HTTPException(status_code=400, detail="path must be absolute")
    try:
        target = candidate.resolve(strict=False)
    except (OSError, ValueError):
        raise HTTPException(status_code=400, detail="invalid path") from None

    for root in cfg["roots"]:
        try:
            base = Path(str(root.get("path") or "")).resolve(strict=False)
        except (OSError, ValueError):
            continue
        if target == base or base in target.parents:
            return target, base
    raise HTTPException(status_code=403, detail="path is outside the shared folders")


def list_dir(config: dict, requested: str, include_hidden: bool = False) -> dict:
    target, base = _resolve(config, requested)
    if not target.exists():
        raise HTTPException(status_code=404, detail="folder not found")
    if not target.is_dir():
        raise HTTPException(status_code=400, detail="not a folder")

    entries: list[dict] = []
    truncated = False
    try:
        with os.scandir(target) as scan:
            for entry in scan:
                if len(entries) >= MAX_ENTRIES:
                    truncated = True
                    break
                try:
                    info = entry.stat(follow_symlinks=False)
                    is_dir = entry.is_dir(follow_symlinks=False)
                except OSError:
                    continue
                if not include_hidden and _is_hidden(entry, info):
                    continue
                entries.append({
                    "name": entry.name,
                    "path": str(Path(entry.path)),
                    "is_dir": is_dir,
                    "size": 0 if is_dir else int(info.st_size),
                    "modified": int(info.st_mtime),
                })
    except PermissionError:
        raise HTTPException(status_code=403, detail="permission denied") from None
    except OSError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from None

    entries.sort(key=lambda item: (not item["is_dir"], item["name"].lower()))
    parent: Optional[str] = None
    if target != base:
        candidate_parent = target.parent
        if candidate_parent == base or base in candidate_parent.parents:
            parent = str(candidate_parent)
    return {
        "path": str(target),
        "parent": parent,
        "root": str(base),
        "entries": entries,
        "truncated": truncated,
    }


def download_target(config: dict, requested: str) -> tuple[Path, str]:
    target, _ = _resolve(config, requested)
    if not target.exists():
        raise HTTPException(status_code=404, detail="file not found")
    if not target.is_file():
        raise HTTPException(status_code=400, detail="not a file")
    limit = settings(config)["max_download_mb"] * 1024 * 1024
    size = target.stat().st_size
    if size > limit:
        raise HTTPException(
            status_code=413,
            detail=f"file is larger than the {settings(config)['max_download_mb']} MB limit",
        )
    media_type = mimetypes.guess_type(target.name)[0] or "application/octet-stream"
    return target, media_type
