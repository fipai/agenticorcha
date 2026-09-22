"""AICore partner LLM channel with per-request dynamic auth and headers."""

from __future__ import annotations

import os
from contextlib import contextmanager
from contextvars import ContextVar, Token
from dataclasses import dataclass
from typing import Any

import httpx
from langchain_core.language_models import BaseChatModel
from langchain_core.messages import AIMessageChunk
from langchain_core.outputs import ChatGenerationChunk
from langchain_openai import ChatOpenAI

from gateway.api_request_log import api_request_logging_enabled, build_openai_http_clients

AICORE_CHANNEL = "aicore"
AICORE_REQUEST_TYPE = "1"
DEFAULT_AICORE_MODEL_ID = "aicore"

_AICORE_CONTEXT: ContextVar[AicoreRequestContext | None] = ContextVar(
    "aicore_request_context",
    default=None,
)


@dataclass(frozen=True)
class AicoreRequestContext:
    """Per-request values injected into AICore HTTP calls."""

    api_key: str
    model: str
    system_id: str
    session_id: str
    trace_id: str


def partner_aicore_model_id() -> str:
    """Configured ``model_id`` for the precompiled AICore agent."""
    return os.environ.get("PARTNER_AICORE_MODEL_ID", DEFAULT_AICORE_MODEL_ID).strip() or (
        DEFAULT_AICORE_MODEL_ID
    )


def get_aicore_context() -> AicoreRequestContext | None:
    return _AICORE_CONTEXT.get()


def _apply_aicore_request_headers(request: httpx.Request) -> None:
    ctx = get_aicore_context()
    if ctx is None:
        return
    if ctx.api_key:
        request.headers["Authorization"] = f"Bearer {ctx.api_key}"
    request.headers["X-System-Id"] = ctx.system_id
    request.headers["X-Request-Type"] = AICORE_REQUEST_TYPE
    request.headers["X-Trace-Id"] = ctx.trace_id
    request.headers["X-Session-Id"] = ctx.session_id


def _sync_apply_aicore_request_headers(request: httpx.Request) -> None:
    _apply_aicore_request_headers(request)


async def _async_apply_aicore_request_headers(request: httpx.Request) -> None:
    _apply_aicore_request_headers(request)


def _resolve_aicore_api_key() -> str:
    ctx = get_aicore_context()
    if ctx is None:
        return "placeholder"
    return ctx.api_key


def _reasoning_content_from_openai_chunk(chunk: dict[str, Any]) -> str:
    """Read DeepSeek/AICore ``reasoning_content`` deltas dropped by base ChatOpenAI."""
    choices = chunk.get("choices", []) or chunk.get("chunk", {}).get("choices", [])
    if not choices:
        return ""
    delta = choices[0].get("delta") or {}
    reasoning = delta.get("reasoning_content")
    if isinstance(reasoning, str):
        return reasoning
    return ""


class ReasoningAwareChatOpenAI(ChatOpenAI):
    """Preserve provider ``reasoning_content`` streaming deltas for partner SSE."""

    def _convert_chunk_to_generation_chunk(
        self,
        chunk: dict,
        default_chunk_class: type,
        base_generation_info: dict | None,
    ) -> ChatGenerationChunk | None:
        generation_chunk = super()._convert_chunk_to_generation_chunk(
            chunk,
            default_chunk_class,
            base_generation_info,
        )
        if generation_chunk is None:
            return None

        reasoning_content = _reasoning_content_from_openai_chunk(chunk)
        if not reasoning_content:
            return generation_chunk

        message = generation_chunk.message
        if not isinstance(message, AIMessageChunk):
            return generation_chunk

        additional_kwargs = dict(message.additional_kwargs or {})
        additional_kwargs["reasoning_content"] = reasoning_content
        message = AIMessageChunk(
            content=message.content,
            additional_kwargs=additional_kwargs,
            id=message.id,
            tool_call_chunks=message.tool_call_chunks,
            response_metadata=message.response_metadata,
            usage_metadata=message.usage_metadata,
        )
        return ChatGenerationChunk(
            message=message,
            generation_info=generation_chunk.generation_info,
        )


class AicoreChatOpenAI(ReasoningAwareChatOpenAI):
    """ChatOpenAI variant that reads model name from per-request context."""

    def _get_request_payload(
        self,
        input_: Any,
        *,
        stop: list[str] | None = None,
        **kwargs: Any,
    ) -> dict:
        payload = super()._get_request_payload(input_, stop=stop, **kwargs)
        ctx = get_aicore_context()
        if ctx is not None and ctx.model:
            payload["model"] = ctx.model
        return payload


def build_aicore_http_clients(
    *,
    timeout: httpx.Timeout | None = None,
) -> tuple[httpx.Client, httpx.AsyncClient]:
    """Return httpx clients that inject AICore headers on each request."""
    timeout = timeout or httpx.Timeout(600.0, connect=30.0)
    sync_hooks: dict[str, list] = {"request": [_sync_apply_aicore_request_headers]}
    async_hooks: dict[str, list] = {"request": [_async_apply_aicore_request_headers]}
    if api_request_logging_enabled():
        logged_sync, logged_async = build_openai_http_clients(timeout=timeout)
        sync_hooks["response"] = logged_sync.event_hooks.get("response", [])
        async_hooks["response"] = logged_async.event_hooks.get("response", [])
    return (
        httpx.Client(timeout=timeout, event_hooks=sync_hooks),
        httpx.AsyncClient(timeout=timeout, event_hooks=async_hooks),
    )


def create_aicore_chat_model(
    *,
    base_url: str,
    model: str,
    api_key: str,
    reasoning_effort: str | None = None,
    extra_body: dict[str, object] | None = None,
) -> BaseChatModel:
    """Create a shared AICore chat model with per-request dynamic auth/headers."""
    http_client, http_async_client = build_aicore_http_clients()
    kwargs: dict[str, object] = {
        "model": model,
        "base_url": base_url,
        "api_key": _resolve_aicore_api_key,
        "stream_usage": True,
        "http_client": http_client,
        "http_async_client": http_async_client,
    }
    if reasoning_effort:
        kwargs["reasoning_effort"] = reasoning_effort
    if extra_body:
        kwargs["extra_body"] = extra_body
    return AicoreChatOpenAI(**kwargs)


@contextmanager
def aicore_request_scope(
    *,
    api_key: str,
    model: str,
    system_id: str,
    session_id: str,
    trace_id: str,
):
    """Bind per-request AICore credentials and headers for one partner chat run."""
    token: Token = _AICORE_CONTEXT.set(
        AicoreRequestContext(
            api_key=api_key,
            model=model,
            system_id=system_id,
            session_id=session_id,
            trace_id=trace_id,
        )
    )
    try:
        yield
    finally:
        _AICORE_CONTEXT.reset(token)
