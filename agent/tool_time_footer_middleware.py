"""Middleware that appends current-time footers to read_file tool results.

Also strips multimodal ``type=file`` content blocks before they reach the model
(vLLM rejects ``Unknown part type: file``), covering async ``aread`` paths and
checkpoint history that still contains older file-block ToolMessages.
"""

from __future__ import annotations

from collections.abc import Awaitable, Callable
from typing import Any

from langchain.agents.middleware.types import AgentMiddleware, ModelRequest, ModelResponse
from langchain_core.messages import ToolMessage
from langgraph.prebuilt.tool_node import ToolCallRequest
from langgraph.types import Command

from agent.local_command_sandbox import append_current_time_footer
from agent.output_guard import sanitize_message_file_parts, sanitize_messages_file_parts

READ_FILE_TOOL_NAMES = frozenset({"read_file", "read"})
CURRENT_TIME_PREFIX = "当前时间："
LEGACY_CURRENT_TIME_PREFIX = "Current time:"
CURRENT_TIME_PREFIXES = (CURRENT_TIME_PREFIX, LEGACY_CURRENT_TIME_PREFIX)


def _should_append_read_file_time_footer(
    tool_name: str,
    message: ToolMessage,
) -> bool:
    if tool_name not in READ_FILE_TOOL_NAMES:
        return False
    if getattr(message, "status", None) == "error":
        return False
    content = message.content
    if not isinstance(content, str) or not content.strip():
        return False
    return not any(prefix in content for prefix in CURRENT_TIME_PREFIXES)


def _append_read_file_time_footer(message: ToolMessage) -> ToolMessage:
    content = message.content
    if not isinstance(content, str):
        return message
    return message.model_copy(
        update={"content": append_current_time_footer(content)},
    )


class ToolTimeFooterMiddleware(AgentMiddleware):
    """Append current-time footers and block model-facing file parts."""

    def wrap_tool_call(
        self,
        request: ToolCallRequest,
        handler: Callable[[ToolCallRequest], ToolMessage | Command[Any]],
    ) -> ToolMessage | Command[Any]:
        result = handler(request)
        return self._postprocess_tool_result(request, result)

    async def awrap_tool_call(
        self,
        request: ToolCallRequest,
        handler: Callable[
            [ToolCallRequest],
            Awaitable[ToolMessage | Command[Any]],
        ],
    ) -> ToolMessage | Command[Any]:
        result = await handler(request)
        return self._postprocess_tool_result(request, result)

    def wrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], ModelResponse],
    ) -> ModelResponse:
        return handler(self._sanitize_model_request(request))

    async def awrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], Awaitable[ModelResponse]],
    ) -> ModelResponse:
        return await handler(self._sanitize_model_request(request))

    def _sanitize_model_request(self, request: ModelRequest) -> ModelRequest:
        messages = list(request.messages or [])
        sanitized = sanitize_messages_file_parts(messages)
        if sanitized is messages:
            return request
        return request.override(messages=sanitized)

    def _postprocess_tool_result(
        self,
        request: ToolCallRequest,
        result: ToolMessage | Command[Any],
    ) -> ToolMessage | Command[Any]:
        if not isinstance(result, ToolMessage):
            return result
        sanitized = sanitize_message_file_parts(result)
        if isinstance(sanitized, ToolMessage):
            result = sanitized
        tool_name = str(request.tool_call.get("name") or "")
        if not _should_append_read_file_time_footer(tool_name, result):
            return result
        return _append_read_file_time_footer(result)
