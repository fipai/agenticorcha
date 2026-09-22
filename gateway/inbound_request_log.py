"""Debug logging for inbound frontend/partner requests."""

from __future__ import annotations

import json
import logging
import os
import re
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from uuid import uuid4

logger = logging.getLogger("inbound_request_log")

PROJECT_ROOT = Path(__file__).resolve().parent
DEFAULT_REQUEST_LOG_DIR = PROJECT_ROOT / "data" / "request-debug"
REQUEST_LOG_ENV = "AGENTICORCHA_DEBUG_REQUEST_LOG"
REQUEST_LOG_DIR_ENV = "AGENTICORCHA_DEBUG_REQUEST_LOG_DIR"
LARGE_ENUM_FIELD = "input_param_enumeration"
LARGE_CONTENT_FIELD = "content"
LARGE_CONTENT_THRESHOLD = 500


def inbound_request_logging_enabled() -> bool:
    return os.environ.get(REQUEST_LOG_ENV, "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def inbound_request_log_dir() -> Path:
    raw = os.environ.get(REQUEST_LOG_DIR_ENV, "").strip()
    return Path(raw) if raw else DEFAULT_REQUEST_LOG_DIR


def _safe_slug(text: str) -> str:
    slug = re.sub(r"[^a-zA-Z0-9_.-]+", "-", text.strip("/"))
    return slug.strip("-") or "request"


def _first_lines(value: Any, *, lines: int = 2) -> str:
    text = json.dumps(value, ensure_ascii=False, indent=2, default=str)
    selected = text.splitlines()[:lines]
    return "\n".join(selected)


def _preview_scalar(value: Any, *, max_chars: int = 200) -> str:
    text = json.dumps(value, ensure_ascii=False, default=str)
    if len(text) <= max_chars:
        return text
    return text[:max_chars] + "..."


def _omitted_scalar_preview(value: Any) -> dict[str, Any]:
    preview: dict[str, Any] = {
        "preview": _preview_scalar(value),
        "omitted": True,
        "note": "full value omitted from debug request log",
    }
    if isinstance(value, str):
        preview["content_len"] = len(value)
    return preview


def _should_omit_content(*, path: Any, content: Any) -> bool:
    if not isinstance(content, str):
        return False
    if isinstance(path, str) and path.endswith(".tar"):
        return True
    return len(content) > LARGE_CONTENT_THRESHOLD


def sanitize_request_body(value: Any) -> Any:
    """Return a request body copy safe for debug logs and disk persistence."""
    if isinstance(value, dict):
        result: dict[str, Any] = {}
        deploy_path = value.get("path")
        for key, item in value.items():
            if key == LARGE_ENUM_FIELD:
                result[key] = {
                    "preview_first_2_lines": _first_lines(item, lines=2),
                    "omitted": True,
                    "note": "full value omitted from debug request log",
                }
            elif key == LARGE_CONTENT_FIELD and _should_omit_content(
                path=deploy_path,
                content=item,
            ):
                result[key] = _omitted_scalar_preview(item)
            else:
                result[key] = sanitize_request_body(item)
        return result
    if isinstance(value, list):
        return [sanitize_request_body(item) for item in value]
    return value


def compact_request_preview(value: Any) -> Any:
    """Backward-compatible alias for the sanitized debug body."""
    return sanitize_request_body(value)


def write_inbound_request_debug_log(
    *,
    endpoint: str,
    body: Any,
    metadata: dict[str, Any] | None = None,
    log_preview: bool = True,
) -> Path | None:
    """Write a full inbound request body; optionally log a compact preview when enabled."""
    if not inbound_request_logging_enabled():
        return None

    ts = datetime.now(UTC).isoformat()
    sanitized_body = sanitize_request_body(body)
    record = {
        "ts": ts,
        "endpoint": endpoint,
        "metadata": metadata or {},
        "body": sanitized_body,
    }
    log_dir = inbound_request_log_dir() / datetime.now(UTC).strftime("%Y%m%d")
    log_dir.mkdir(parents=True, exist_ok=True)
    filename = (
        f"{datetime.now(UTC).strftime('%Y%m%d-%H%M%S')}-"
        f"{_safe_slug(endpoint)}-{uuid4().hex[:8]}.json"
    )
    path = log_dir / filename
    path.write_text(
        json.dumps(record, ensure_ascii=False, indent=2, default=str),
        encoding="utf-8",
    )

    if log_preview:
        preview = {
            "endpoint": endpoint,
            "metadata": metadata or {},
            "debug_file": str(path),
            "body": sanitized_body,
        }
        logger.info(
            "inbound_request_debug endpoint=%s file=%s preview=\n%s",
            endpoint,
            path,
            json.dumps(preview, ensure_ascii=False, indent=2, default=str),
        )
    return path
