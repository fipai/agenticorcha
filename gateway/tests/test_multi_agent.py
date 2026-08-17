from __future__ import annotations
"""Tests for multi-agent forced behavior through GatewayRouter."""
import pytest
from unittest.mock import AsyncMock

from gateway.router import GatewayRouter
from gateway.channels.channel_base import ChatContext, ChannelResponse


@pytest.mark.asyncio
async def test_force_multi_agent_routes_to_runtime():
    router = GatewayRouter()
    ctx = ChatContext(force_channel="multi_agent")
    router._proxy_to_runtime = AsyncMock(
        return_value=ChannelResponse(
            content="[Multi Agent] completed",
            channel="multi_agent",
            metadata={"orchestration": "multi_agent"},
        )
    )

    result = await router.route("请多智能体协作分析", ctx)
    assert result.channel == "multi_agent"
    assert "Multi Agent" in result.content
    router._proxy_to_runtime.assert_awaited_once()


@pytest.mark.asyncio
async def test_stream_force_multi_agent_routes_to_runtime_stream():
    router = GatewayRouter()
    ctx = ChatContext(force_channel="multi_agent")

    async def fake_stream(*args, **kwargs):
        yield "data: mchunk\n\n"
        yield "event: done\ndata: \n\n"

    router._proxy_stream_to_runtime = fake_stream
    chunks = []
    async for c in router.route_stream("多智能体任务", ctx):
        chunks.append(c)

    assert any("mchunk" in c for c in chunks)
