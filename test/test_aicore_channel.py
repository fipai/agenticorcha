"""Tests for AICore partner LLM channel."""

from __future__ import annotations

import unittest

from agent.aicore_channel import (
    AICORE_REQUEST_TYPE,
    AicoreChatOpenAI,
    aicore_request_scope,
    build_aicore_http_clients,
    create_aicore_chat_model,
    get_aicore_context,
    partner_aicore_model_id,
)
from agent.agent_stream import _extract_reasoning_from_chunk
from agent.model_config import ModelConfig
from langchain_core.messages import AIMessageChunk
from agent.local_model import create_chat_model_from_config


class TestAicoreChannel(unittest.TestCase):
    def test_partner_aicore_model_id_default(self) -> None:
        import os

        old = os.environ.pop("PARTNER_AICORE_MODEL_ID", None)
        try:
            self.assertEqual(partner_aicore_model_id(), "aicore")
        finally:
            if old is not None:
                os.environ["PARTNER_AICORE_MODEL_ID"] = old

    def test_request_scope_sets_context(self) -> None:
        self.assertIsNone(get_aicore_context())
        with aicore_request_scope(
            api_key="token-1",
            model="deepseek-v4-flash",
            system_id="20",
            session_id="session-1",
            trace_id="trace-1",
        ):
            ctx = get_aicore_context()
            self.assertIsNotNone(ctx)
            assert ctx is not None
            self.assertEqual(ctx.api_key, "token-1")
            self.assertEqual(ctx.model, "deepseek-v4-flash")
            self.assertEqual(ctx.system_id, "20")
            self.assertEqual(ctx.session_id, "session-1")
            self.assertEqual(ctx.trace_id, "trace-1")
        self.assertIsNone(get_aicore_context())

    def test_http_clients_inject_headers(self) -> None:
        with aicore_request_scope(
            api_key="token-1",
            model="deepseek-v4-flash",
            system_id="20",
            session_id="session-1",
            trace_id="trace-1",
        ):
            _client, async_client = build_aicore_http_clients()
            request = async_client.build_request(
                "POST",
                "https://aicore.t.nxin.com/v2/chat/completions",
                json={"model": "deepseek-v4-flash", "messages": []},
            )

            async def run_hooks() -> None:
                for hook in async_client.event_hooks.get("request", []):
                    result = hook(request)
                    if hasattr(result, "__await__"):
                        await result

            import asyncio

            asyncio.run(run_hooks())
            self.assertEqual(request.headers["X-System-Id"], "20")
            self.assertEqual(request.headers["X-Request-Type"], AICORE_REQUEST_TYPE)
            self.assertEqual(request.headers["X-Trace-Id"], "trace-1")
            self.assertEqual(request.headers["X-Session-Id"], "session-1")
            self.assertEqual(
                request.headers["Authorization"],
                "Bearer token-1",
            )
            asyncio.run(async_client.aclose())

    def test_get_request_payload_overrides_model(self) -> None:
        model = AicoreChatOpenAI(
            model="placeholder",
            base_url="https://aicore.t.nxin.com/v2",
            api_key="placeholder",
        )
        with aicore_request_scope(
            api_key="token-1",
            model="deepseek-v4-flash",
            system_id="20",
            session_id="session-1",
            trace_id="trace-1",
        ):
            payload = model._get_request_payload(
                [{"role": "user", "content": "hello"}],
            )
        self.assertEqual(payload["model"], "deepseek-v4-flash")

    def test_create_chat_model_from_config_uses_aicore_factory(self) -> None:
        config = ModelConfig(
            model_id="aicore",
            display_name="AICore",
            base_url="https://aicore.t.nxin.com/v2",
            model="deepseek-v4-flash",
            api_key="placeholder",
            channel="aicore",
        )
        chat_model = create_chat_model_from_config(config)
        self.assertIsInstance(chat_model, AicoreChatOpenAI)

    def test_get_request_payload_includes_thinking_from_config(self) -> None:
        config = ModelConfig(
            model_id="aicore",
            display_name="AICore",
            base_url="https://aicore.t.nxin.com/v2",
            model="deepseek-v4-flash",
            api_key="placeholder",
            channel="aicore",
            thinking={"type": "enabled"},
            reasoning_effort="high",
        )
        chat_model = create_chat_model_from_config(config)
        payload = chat_model._get_request_payload([{"role": "user", "content": "hello"}])
        self.assertEqual(payload["extra_body"], {"thinking": {"type": "enabled"}})
        self.assertEqual(payload["reasoning_effort"], "high")

    def test_create_aicore_chat_model_enables_stream_usage(self) -> None:
        chat_model = create_aicore_chat_model(
            base_url="https://aicore.t.nxin.com/v2",
            model="deepseek-v4-flash",
            api_key="placeholder",
        )
        self.assertTrue(chat_model.stream_usage)

    def test_convert_chunk_preserves_reasoning_content(self) -> None:
        model = AicoreChatOpenAI(
            model="deepseek-v4-flash",
            base_url="https://aicore.t.nxin.com/v2",
            api_key="placeholder",
        )
        chunk = {
            "choices": [
                {
                    "delta": {
                        "content": None,
                        "reasoning_content": "好的",
                        "role": "assistant",
                    },
                    "finish_reason": None,
                    "index": 0,
                }
            ],
            "model": "deepseek-v4-flash",
        }
        generation_chunk = model._convert_chunk_to_generation_chunk(
            chunk,
            AIMessageChunk,
            None,
        )
        self.assertIsNotNone(generation_chunk)
        assert generation_chunk is not None
        message = generation_chunk.message
        self.assertIsInstance(message, AIMessageChunk)
        self.assertEqual(message.additional_kwargs.get("reasoning_content"), "好的")
        self.assertEqual(_extract_reasoning_from_chunk(message), "好的")


if __name__ == "__main__":
    unittest.main()
