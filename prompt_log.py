"""Debug logging for LLM input messages, including the full system prompt."""

from __future__ import annotations

import json
from typing import Any
from uuid import UUID

from langchain_core.callbacks import BaseCallbackHandler
from langchain_core.messages import AIMessage, BaseMessage, SystemMessage

from shared.stream_log import StreamLog


def _extract_message_text(content: Any) -> str:
    if isinstance(content, str):
        return content
    text_attr = getattr(content, "text", None)
    if isinstance(text_attr, str):
        return text_attr
    if isinstance(content, list):
        parts: list[str] = []
        for block in content:
            if isinstance(block, str):
                parts.append(block)
            elif isinstance(block, dict) and block.get("type") == "text":
                parts.append(str(block.get("text", "")))
        if not parts:
            return ""
        if len(parts) == 1:
            return parts[0]
        return "\n\n".join(parts)
    return str(content) if content else ""


def _extract_message_image_urls(content: Any) -> list[str]:
    if not isinstance(content, list):
        return []
    urls: list[str] = []
    for block in content:
        if not isinstance(block, dict) or block.get("type") != "image_url":
            continue
        image_url = block.get("image_url")
        if isinstance(image_url, dict):
            url = str(image_url.get("url", "")).strip()
        else:
            url = str(image_url or "").strip()
        if url:
            urls.append(url)
    return urls


def _serialize_conversation_message(message: BaseMessage) -> dict[str, Any]:
    content = getattr(message, "content", "")
    text = _extract_message_text(content)
    payload: dict[str, Any] = {
        "type": type(message).__name__,
        "content": text,
    }
    image_urls = _extract_message_image_urls(content)
    if image_urls:
        payload["image_urls"] = image_urls
    name = getattr(message, "name", None)
    if name:
        payload["name"] = name
    tool_call_id = getattr(message, "tool_call_id", None)
    if tool_call_id:
        payload["tool_call_id"] = tool_call_id
    if isinstance(message, AIMessage) and message.tool_calls:
        payload["tool_calls"] = message.tool_calls
    return payload


def format_llm_input_for_debug(messages: list[BaseMessage]) -> dict[str, Any]:
    """Serialize one LLM message batch for debug logging."""
    system_prompt = ""
    seen_system_prompt = False
    conversation: list[dict[str, Any]] = []
    for message in messages:
        if isinstance(message, SystemMessage):
            text = _extract_message_text(getattr(message, "content", ""))
            if not seen_system_prompt:
                system_prompt = text
                seen_system_prompt = True
            else:
                conversation.append(_serialize_conversation_message(message))
            continue
        conversation.append(_serialize_conversation_message(message))

    return {
        "system_prompt": system_prompt,
        "messages": conversation,
    }


def _system_prompt_delta(prev: str | None, current: str) -> dict[str, Any]:
    if prev is None:
        return {"system_prompt": current}
    if prev == current:
        return {"system_prompt_unchanged": True}
    if current.startswith(prev):
        added = current[len(prev) :].lstrip("\n")
        if added:
            return {
                "system_prompt_unchanged": False,
                "system_prompt_added": added,
            }
        return {"system_prompt_unchanged": True}
    return {
        "system_prompt_unchanged": False,
        "system_prompt_replaced": True,
        "system_prompt": current,
    }


def format_llm_input_delta(
    current: dict[str, Any],
    *,
    previous: dict[str, Any] | None,
) -> dict[str, Any]:
    """Return incremental LLM input for debug logging."""
    current_messages = current["messages"]
    if previous is None:
        return {
            "mode": "full",
            "system_prompt": current["system_prompt"],
            "messages": current_messages,
            "message_count": len(current_messages),
        }

    prev_messages = previous["messages"]
    if len(current_messages) < len(prev_messages):
        return {
            "mode": "delta",
            "context_reset": True,
            **_system_prompt_delta(previous.get("system_prompt"), current["system_prompt"]),
            "messages": current_messages,
            "message_count": len(current_messages),
        }

    new_messages = current_messages[len(prev_messages) :]
    payload: dict[str, Any] = {
        "mode": "delta",
        "new_message_count": len(new_messages),
        "total_message_count": len(current_messages),
        "new_messages": new_messages,
        **_system_prompt_delta(previous.get("system_prompt"), current["system_prompt"]),
    }
    if not new_messages:
        payload["new_messages_note"] = "no new conversation messages"
    return payload


class SystemPromptLogHandler(BaseCallbackHandler):
    """Log LLM inputs incrementally across model calls."""

    def __init__(
        self,
        log: StreamLog,
        *,
        only_first: bool = False,
    ) -> None:
        super().__init__()
        self._log = log
        self._only_first = only_first
        self._count = 0
        self._previous_input: dict[str, Any] | None = None

    def on_chat_model_start(
        self,
        serialized: dict[str, Any],
        messages: list[list[BaseMessage]],
        *,
        run_id: UUID,
        parent_run_id: UUID | None = None,
        **kwargs: Any,
    ) -> Any:
        del serialized, run_id, parent_run_id, kwargs
        self._count += 1
        if self._only_first and self._count > 1:
            return
        if not messages:
            return

        current = format_llm_input_for_debug(messages[0])
        payload = format_llm_input_delta(current, previous=self._previous_input)
        self._previous_input = current
        self._log.debug_event(
            f"llm_input#{self._count}",
            json.dumps(payload, ensure_ascii=False, indent=2, default=str),
            max_output_chars=-1,
        )


def build_prompt_log_callbacks(log: StreamLog) -> list[BaseCallbackHandler]:
    """Return callbacks that log LLM inputs when debug mode is enabled."""
    if not log.debug:
        return []
    return [SystemPromptLogHandler(log)]
