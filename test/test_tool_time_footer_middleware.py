"""Tests for read_file current-time footer middleware."""

from __future__ import annotations

import unittest
from unittest.mock import MagicMock

from langchain_core.messages import ToolMessage
from langgraph.prebuilt.tool_node import ToolCallRequest

from tool_time_footer_middleware import (
    ToolTimeFooterMiddleware,
    _append_read_file_time_footer,
    _should_append_read_file_time_footer,
)


def _make_request(tool_name: str) -> ToolCallRequest:
    return ToolCallRequest(
        tool_call={"name": tool_name, "args": {}, "id": "call-1"},
        tool=None,
        state={},
        runtime=MagicMock(),
    )


class TestToolTimeFooterMiddleware(unittest.TestCase):
    def test_should_append_for_successful_read_file(self) -> None:
        message = ToolMessage(
            content="     1\thello",
            tool_call_id="call-1",
            name="read_file",
        )

        self.assertTrue(
            _should_append_read_file_time_footer("read_file", message),
        )

    def test_should_append_for_read_alias(self) -> None:
        message = ToolMessage(
            content="content",
            tool_call_id="call-1",
            name="read",
        )

        self.assertTrue(_should_append_read_file_time_footer("read", message))

    def test_skips_error_status(self) -> None:
        message = ToolMessage(
            content="Error: missing file",
            tool_call_id="call-1",
            name="read_file",
            status="error",
        )

        self.assertFalse(
            _should_append_read_file_time_footer("read_file", message),
        )

    def test_skips_non_read_tools(self) -> None:
        message = ToolMessage(
            content="ok",
            tool_call_id="call-1",
            name="execute",
        )

        self.assertFalse(
            _should_append_read_file_time_footer("execute", message),
        )

    def test_skips_when_footer_already_present(self) -> None:
        message = ToolMessage(
            content="line\n\n当前时间：2026-01-01T00:00:00+00:00",
            tool_call_id="call-1",
            name="read_file",
        )

        self.assertFalse(
            _should_append_read_file_time_footer("read_file", message),
        )

    def test_skips_when_legacy_footer_already_present(self) -> None:
        message = ToolMessage(
            content="line\n\nCurrent time: 2026-01-01T00:00:00+00:00",
            tool_call_id="call-1",
            name="read_file",
        )

        self.assertFalse(
            _should_append_read_file_time_footer("read_file", message),
        )

    def test_append_read_file_time_footer_adds_footer(self) -> None:
        message = ToolMessage(
            content="     1\thello",
            tool_call_id="call-1",
            name="read_file",
        )

        updated = _append_read_file_time_footer(message)

        self.assertIn("hello", updated.content)
        self.assertIn("当前时间：", updated.content)

    def test_wrap_tool_call_appends_footer(self) -> None:
        middleware = ToolTimeFooterMiddleware()
        request = _make_request("read_file")

        def handler(_request: ToolCallRequest) -> ToolMessage:
            return ToolMessage(
                content="     1\thello",
                tool_call_id="call-1",
                name="read_file",
            )

        result = middleware.wrap_tool_call(request, handler)

        self.assertIsInstance(result, ToolMessage)
        assert isinstance(result.content, str)
        self.assertIn("hello", result.content)
        self.assertIn("当前时间：", result.content)

    def test_wrap_tool_call_leaves_execute_unchanged(self) -> None:
        middleware = ToolTimeFooterMiddleware()
        request = _make_request("execute")

        def handler(_request: ToolCallRequest) -> ToolMessage:
            return ToolMessage(
                content="ok",
                tool_call_id="call-1",
                name="execute",
            )

        result = middleware.wrap_tool_call(request, handler)

        self.assertEqual(result.content, "ok")

    def test_wrap_tool_call_sanitizes_file_content_blocks(self) -> None:
        middleware = ToolTimeFooterMiddleware()
        request = _make_request("read_file")

        def handler(_request: ToolCallRequest) -> ToolMessage:
            return ToolMessage(
                content_blocks=[
                    {
                        "type": "file",
                        "base64": "AAAA",
                        "mime_type": "application/json",
                    }
                ],
                tool_call_id="call-1",
                name="read_file",
                additional_kwargs={
                    "read_file_path": "/tmp/runtime/response.json",
                },
            )

        result = middleware.wrap_tool_call(request, handler)

        self.assertIsInstance(result, ToolMessage)
        assert isinstance(result.content, str)
        self.assertIn("文件编码错误，已拦截请求", result.content)
        self.assertEqual(getattr(result, "status", None), "error")
        self.assertNotIn("Current time:", result.content)

    def test_awrap_tool_call_sanitizes_file_content_blocks(self) -> None:
        import asyncio

        middleware = ToolTimeFooterMiddleware()
        request = _make_request("read_file")

        async def handler(_request: ToolCallRequest) -> ToolMessage:
            return ToolMessage(
                content_blocks=[
                    {
                        "type": "file",
                        "base64": "AAAA",
                        "mime_type": "application/octet-stream",
                    }
                ],
                tool_call_id="call-1",
                name="read_file",
            )

        result = asyncio.run(middleware.awrap_tool_call(request, handler))

        self.assertIsInstance(result, ToolMessage)
        assert isinstance(result.content, str)
        self.assertIn("已拦截请求", result.content)


if __name__ == "__main__":
    unittest.main()
