from __future__ import annotations
"""Tests for single-agent forced behavior through GatewayRouter."""
import pytest
from unittest.mock import AsyncMock

from gateway.router import GatewayRouter
from gateway.channels.channel_base import ChatContext, ChannelResponse


@pytest.mark.asyncio
async def test_force_single_agent_routes_to_runtime():
    router = GatewayRouter()
    ctx = ChatContext(force_channel="single_agent")
    router._proxy_to_runtime = AsyncMock(
        return_value=ChannelResponse(
            content="[Single Agent] ok",
            channel="single_agent",
            metadata={"execution_type": "skill"},
        )
    )

    result = await router.route("计算 1+1", ctx)
    assert result.channel == "single_agent"
    assert "Single Agent" in result.content
    router._proxy_to_runtime.assert_awaited_once()


@pytest.mark.asyncio
async def test_stream_force_single_agent_routes_to_runtime_stream():
    router = GatewayRouter()
    ctx = ChatContext(force_channel="single_agent")

    async def fake_stream(*args, **kwargs):
        yield "data: chunk-1\n\n"
        yield "event: done\ndata: \n\n"

    router._proxy_stream_to_runtime = fake_stream
    chunks = []
    async for c in router.route_stream("复杂任务", ctx):
        chunks.append(c)

    assert any("chunk-1" in c for c in chunks)
