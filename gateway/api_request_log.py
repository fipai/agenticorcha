"""Capture raw OpenAI-compatible HTTP request bodies for cache debugging."""

from __future__ import annotations

import json
import os
from contextlib import contextmanager
from contextvars import ContextVar, Token
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import httpx

import logging

from .gateway_logging import log_http_error_response
from shared.stream_log import StreamLog

logger = logging.getLogger("api_request_log")

_API_LOG_SINK: ContextVar[StreamLog | None] = ContextVar("api_log_sink", default=None)
_REQUEST_COUNTER: ContextVar[int] = ContextVar("api_request_counter", default=0)
_FILE_LOG_PATH: ContextVar[Path | None] = ContextVar("api_request_file_path", default=None)

_REDACT_HEADER_KEYS = frozenset({"authorization", "x-api-key", "api-key"})


def api_request_file_path_from_env() -> Path | None:
    """Optional JSONL path from ``AGENT_API_REQUEST_LOG_PATH``."""
    raw = os.environ.get("AGENT_API_REQUEST_LOG_PATH", "").strip()
    if not raw:
        return None
    return Path(raw)


def api_request_logging_enabled() -> bool:
    """True when API body logging is on via ``AGENT_LOG_API_REQUEST=1`` only.

    Intentionally **not** tied to per-request UI/stream debug: reading the HTTP
    body in a request hook can break async OpenAI clients (``APIConnectionError``).
    Use ``AGENT_LOG_API_REQUEST=1`` when you need raw ``/chat/completions`` JSONL.
    """
    return os.environ.get("AGENT_LOG_API_REQUEST", "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def reset_api_request_counter() -> None:
    _REQUEST_COUNTER.set(0)


def _redact_headers(headers: httpx.Headers) -> dict[str, str]:
    result: dict[str, str] = {}
    for key, value in headers.items():
        if key.lower() in _REDACT_HEADER_KEYS:
            result[key] = "<redacted>"
        else:
            result[key] = value
    return result


def _parse_request_body(content: bytes | str | None) -> Any:
    if content is None:
        return None
    if isinstance(content, str):
        raw = content.encode("utf-8")
    else:
        raw = content
    if not raw:
        return None
    try:
        return json.loads(raw.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return raw.decode("utf-8", errors="replace")


def format_api_request_record(
    request: httpx.Request,
    *,
    body_bytes: bytes | None = None,
) -> dict[str, Any]:
    """Build a JSON-serializable record of one HTTP request.

    Pass ``body_bytes`` when logging from a response hook (after the body was sent).
    Do not read ``request.content`` in a request hook for async streaming clients.
    """
    raw = body_bytes
    if raw is None:
        raw = getattr(request, "_content", None)
    body = _parse_request_body(raw) if raw is not None else None
    return {
        "method": request.method,
        "url": str(request.url),
        "headers": _redact_headers(request.headers),
        "body": body,
    }


def _is_llm_chat_request(request: httpx.Request) -> bool:
    path = (request.url.path or "").lower()
    return "chat/completions" in path or path.endswith("/completions")


def _emit_api_request_record(record: dict[str, Any]) -> None:
    _REQUEST_COUNTER.set(_REQUEST_COUNTER.get() + 1)
    index = _REQUEST_COUNTER.get()
    payload = {
        "index": index,
        **record,
    }
    payload_text = json.dumps(payload, ensure_ascii=False, indent=2, default=str)

    log = _API_LOG_SINK.get()
    if log is not None:
        try:
            log.debug_event(
                f"api_request#{index}",
                payload_text,
                max_output_chars=-1,
                force=True,
            )
        except Exception as exc:
            logger.warning(
                "api_request#%s stream log failed (%s); see stderr",
                index,
                exc,
            )
            logger.info("api_request#%s\n%s", index, payload_text)

    file_path = _FILE_LOG_PATH.get()
    if file_path is not None:
        line = json.dumps(
            {
                "ts": datetime.now(timezone.utc).isoformat(),
                **payload,
            },
            ensure_ascii=False,
            default=str,
        )
        file_path.parent.mkdir(parents=True, exist_ok=True)
        with file_path.open("a", encoding="utf-8") as handle:
            handle.write(line + "\n")


def _log_httpx_response(response: httpx.Response) -> None:
    try:
        if _API_LOG_SINK.get() is None and _FILE_LOG_PATH.get() is None:
            return
        request = response.request
        if not _is_llm_chat_request(request):
            return
        # Safe after send: request body is buffered on the Request object.
        body_bytes = getattr(request, "_content", None)
        if body_bytes is None:
            try:
                body_bytes = request.content
            except Exception:
                body_bytes = None
        _emit_api_request_record(
            format_api_request_record(request, body_bytes=body_bytes)
        )
        if response.status_code >= 400:
            log_http_error_response(response, request_url=str(request.url))
    except Exception:
        logger.exception("api_request response hook failed")


async def _alog_httpx_response(response: httpx.Response) -> None:
    _log_httpx_response(response)


def build_openai_http_clients(
    *,
    timeout: httpx.Timeout | None = None,
) -> tuple[httpx.Client, httpx.AsyncClient]:
    """Return sync/async httpx clients that log chat completion request bodies."""
    timeout = timeout or httpx.Timeout(600.0, connect=30.0)
    sync_hooks: dict[str, list] = {"response": [_log_httpx_response]}
    async_hooks: dict[str, list] = {"response": [_alog_httpx_response]}
    return (
        httpx.Client(timeout=timeout, event_hooks=sync_hooks),
        httpx.AsyncClient(timeout=timeout, event_hooks=async_hooks),
    )


@contextmanager
def api_request_log_context(
    log: StreamLog | None,
    *,
    file_path: Path | None = None,
    enabled: bool | None = None,
):
    """Bind per-run API request logging to a ``StreamLog`` and optional JSONL file."""
    if enabled is None:
        enabled = api_request_logging_enabled()

    reset_api_request_counter()
    sink_token: Token = _API_LOG_SINK.set(log if enabled else None)
    file_token: Token = _FILE_LOG_PATH.set(
        file_path or (api_request_file_path_from_env() if enabled else None)
    )
    try:
        yield
    finally:
        _API_LOG_SINK.reset(sink_token)
        _FILE_LOG_PATH.reset(file_token)
