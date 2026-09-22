"""Logging setup for the agent gateway and agent runs."""

from __future__ import annotations

import logging
import os
import sys
from typing import Any


def configure_gateway_logging() -> None:
    """Configure process-wide logging for uvicorn and agent_gateway."""
    level_name = os.environ.get("GATEWAY_LOG_LEVEL", "INFO").upper()
    level = getattr(logging, level_name, logging.INFO)
    logging.basicConfig(
        level=level,
        format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
        stream=sys.stderr,
        force=True,
    )
    for name in (
        "agent_gateway",
        "agent_stream",
        "api_request_log",
        "checkpoint_pg",
        "uvicorn.error",
    ):
        logging.getLogger(name).setLevel(level)


def log_models_config(
    models: dict[str, object],
    *,
    default_id: str,
) -> None:
    """Log configured models at startup (no API keys)."""
    logger = logging.getLogger("agent_gateway")
    logger.info("Models: default_model_id=%s count=%s", default_id, len(models))
    for model_id, config in sorted(models.items()):
        base_url = getattr(config, "base_url", "?")
        model_name = getattr(config, "model", "?")
        display = getattr(config, "display_name", model_id)
        api_key = getattr(config, "api_key", "")
        key_status = (
            "set" if api_key and api_key != "not-needed" else "missing_or_placeholder"
        )
        logger.info(
            "  model_id=%s display_name=%s base_url=%s model=%s api_key=%s",
            model_id,
            display,
            base_url,
            model_name,
            key_status,
        )


def log_llm_env_config() -> None:
    """Log non-secret LLM endpoint settings at startup."""
    logger = logging.getLogger("agent_gateway")
    base_url = os.environ.get("LOCAL_MODEL_BASE_URL", "http://localhost:8000/v1")
    model = os.environ.get("LOCAL_MODEL_NAME", "your-model-name")
    api_key = os.environ.get("LOCAL_MODEL_API_KEY", "not-needed")
    key_status = "set" if api_key and api_key != "not-needed" else "missing_or_placeholder"
    logger.info(
        "LLM config: base_url=%s model=%s api_key=%s",
        base_url,
        model,
        key_status,
    )
    if "localhost" in base_url and model == "your-model-name":
        logger.warning(
            "LLM still using defaults. Set LOCAL_MODEL_BASE_URL, LOCAL_MODEL_NAME, "
            "LOCAL_MODEL_API_KEY in the same shell before starting uvicorn."
        )
    if os.environ.get("AGENT_LOG_API_REQUEST", "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }:
        logger.info("AGENT_LOG_API_REQUEST=1: raw HTTP bodies logged on chat/completions")


def format_exception_for_client(exc: BaseException) -> str:
    """Short error string for SSE/UI."""
    parts = [f"{type(exc).__name__}: {exc}"]
    cause = exc.__cause__
    if cause is not None:
        parts.append(f"cause: {type(cause).__name__}: {cause}")
    return "\n".join(parts)


def log_agent_run_error(
    exc: BaseException,
    *,
    user_id: str,
    session_id: str,
    thread_id: str,
) -> None:
    """Write full traceback to server logs (stderr)."""
    del exc
    logger = logging.getLogger("agent_gateway")
    logger.exception(
        "Agent run failed user_id=%s session_id=%s thread_id=%s",
        user_id,
        session_id,
        thread_id,
    )


def log_http_error_response(
    response: Any,
    *,
    request_url: str | None = None,
) -> None:
    """Log failed LLM HTTP responses (4xx/5xx)."""
    status = getattr(response, "status_code", None)
    if status is None or status < 400:
        return
    logger = logging.getLogger("api_request_log")
    try:
        body = response.text
    except Exception:
        body = "<unreadable>"
    if len(body) > 4000:
        body = body[:4000] + "... [truncated]"
    logger.error(
        "LLM HTTP %s %s response_body=%s",
        status,
        request_url or getattr(response, "url", ""),
        body,
    )
