"""OpenAI-compatible chat model factory for demo and agent runs."""

from __future__ import annotations

import os
from typing import TYPE_CHECKING

from langchain_core.language_models import BaseChatModel

if TYPE_CHECKING:
    from agent.model_config import ModelConfig

from agent.aicore_channel import AICORE_CHANNEL, ReasoningAwareChatOpenAI, create_aicore_chat_model

# Placeholders -- override via environment variables or config/models.json.
LOCAL_MODEL_BASE_URL = os.getenv("LOCAL_MODEL_BASE_URL", "http://localhost:8000/v1")
LOCAL_MODEL_NAME = os.getenv("LOCAL_MODEL_NAME", "your-model-name")
LOCAL_MODEL_API_KEY = os.getenv("LOCAL_MODEL_API_KEY", "not-needed")


def create_chat_model(
    *,
    base_url: str,
    model: str,
    api_key: str,
    reasoning_effort: str | None = None,
    extra_body: dict[str, object] | None = None,
) -> BaseChatModel:
    """Create a chat model pointing at an OpenAI-compatible endpoint."""
    try:
        from langchain_openai import ChatOpenAI
    except ImportError as exc:
        msg = (
            "langchain-openai is required for local model support. "
            "Install it with: pip install langchain-openai"
        )
        raise ImportError(msg) from exc

    kwargs: dict[str, object] = {
        "model": model,
        "base_url": base_url,
        "api_key": api_key,
    }
    if reasoning_effort:
        kwargs["reasoning_effort"] = reasoning_effort
    if extra_body:
        kwargs["extra_body"] = extra_body
    from gateway.api_request_log import api_request_logging_enabled, build_openai_http_clients

    if api_request_logging_enabled():
        http_client, http_async_client = build_openai_http_clients()
        kwargs["http_client"] = http_client
        kwargs["http_async_client"] = http_async_client

    model_cls = ReasoningAwareChatOpenAI if extra_body else ChatOpenAI
    return model_cls(**kwargs)


def create_chat_model_from_config(config: ModelConfig) -> BaseChatModel:
    """Create a chat model from a :class:`ModelConfig`."""
    init_kwargs = config.chat_model_init_kwargs()
    extra_body = init_kwargs.pop("extra_body", None)
    reasoning_effort = init_kwargs.get("reasoning_effort")
    if config.channel == AICORE_CHANNEL:
        return create_aicore_chat_model(
            base_url=config.base_url,
            model=config.model,
            api_key=config.api_key,
            reasoning_effort=reasoning_effort,
            extra_body=extra_body,
        )
    return create_chat_model(
        base_url=config.base_url,
        model=config.model,
        api_key=config.api_key,
        reasoning_effort=reasoning_effort,
        extra_body=extra_body,
    )


def create_local_model() -> BaseChatModel:
    """Create a chat model from ``LOCAL_MODEL_*`` environment variables."""
    return create_chat_model(
        base_url=os.environ.get("LOCAL_MODEL_BASE_URL", LOCAL_MODEL_BASE_URL),
        model=os.environ.get("LOCAL_MODEL_NAME", LOCAL_MODEL_NAME),
        api_key=os.environ.get("LOCAL_MODEL_API_KEY", LOCAL_MODEL_API_KEY),
    )
