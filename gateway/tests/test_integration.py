from __future__ import annotations
"""Light integration tests for gateway route behavior."""
import pytest
from unittest.mock import AsyncMock, patch

from gateway.router import GatewayRouter
from gateway.channels.channel_base import ChatContext, ChannelResponse
from gateway.main import app


@pytest.mark.asyncio
async def test_simple_chat_prefers_direct_llm():
    router = GatewayRouter()
    ctx = ChatContext(session_id="t1")

    with patch("gateway.channels.direct_llm.AsyncOpenAI"):
        router._direct_llm.invoke = AsyncMock(
            return_value=ChannelResponse(content="你好", channel="direct_llm")
        )
        result = await router.route("你好", ctx)

    assert result.channel == "direct_llm"


@pytest.mark.asyncio
async def test_complex_chat_uses_runtime_proxy():
    router = GatewayRouter()
    ctx = ChatContext(session_id="t2")
    router._proxy_to_runtime = AsyncMock(
        return_value=ChannelResponse(content="done", channel="single_agent")
    )

    result = await router.route("帮我分析并规划今年目标", ctx)
    assert result.channel == "single_agent"
    router._proxy_to_runtime.assert_awaited_once()


@pytest.mark.asyncio
async def test_invalid_force_channel_falls_back_to_auto_route():
    router = GatewayRouter()
    ctx = ChatContext(force_channel="nonexistent_channel")
    router._direct_llm.invoke = AsyncMock(
        return_value=ChannelResponse(content="fallback", channel="direct_llm")
    )
    result = await router.route("hello", ctx)
    assert result.channel == "direct_llm"


def test_gateway_uses_lifespan_instead_of_on_startup_handlers():
    assert len(app.router.on_startup) == 0
