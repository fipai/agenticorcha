from __future__ import annotations
"""Tests for current GatewayRouter implementation."""
import pytest
from unittest.mock import AsyncMock

from gateway.router import GatewayRouter, get_router, is_simple_message
from gateway.channels.channel_base import ChatContext, ChannelResponse


class TestGatewayRouter:
    @pytest.fixture
    def router(self):
        return GatewayRouter()

    def test_singleton(self):
        r1 = get_router()
        r2 = get_router()
        assert r1 is r2

    def test_is_simple_message(self):
        assert is_simple_message("你好") is True
        assert is_simple_message("帮我分析这个问题") is False

    @pytest.mark.asyncio
    async def test_route_force_direct_llm(self, router):
        ctx = ChatContext(force_channel="direct_llm")
        router._direct_llm.invoke = AsyncMock(
            return_value=ChannelResponse(content="ok", channel="direct_llm")
        )

        result = await router.route("hello", ctx)
        assert result.channel == "direct_llm"
        router._direct_llm.invoke.assert_awaited_once()

    @pytest.mark.asyncio
    async def test_route_force_single_agent(self, router):
        ctx = ChatContext(force_channel="single_agent")
        router._proxy_to_runtime = AsyncMock(
            return_value=ChannelResponse(content="done", channel="single_agent")
        )

        result = await router.route("请执行", ctx)
        assert result.channel == "single_agent"
        router._proxy_to_runtime.assert_awaited_once()

    @pytest.mark.asyncio
    async def test_route_auto_simple_to_direct_llm(self, router):
        ctx = ChatContext()
        router._direct_llm.invoke = AsyncMock(
            return_value=ChannelResponse(content="hi", channel="direct_llm")
        )

        result = await router.route("你好", ctx)
        assert result.channel == "direct_llm"
        router._direct_llm.invoke.assert_awaited_once()

    @pytest.mark.asyncio
    async def test_route_auto_complex_to_runtime(self, router):
        ctx = ChatContext()
        router._proxy_to_runtime = AsyncMock(
            return_value=ChannelResponse(content="handled", channel="single_agent")
        )

        result = await router.route("帮我搜索并总结 AI 趋势", ctx)
        assert result.channel == "single_agent"
        router._proxy_to_runtime.assert_awaited_once()

    @pytest.mark.asyncio
    async def test_route_complex_with_scenario_rule_prefers_multi_agent(self, router):
        ctx = ChatContext(extra={"scenario": "planning"})
        router._routing_policy = lambda: {
            "enabled_channels": ["direct_llm", "single_agent", "multi_agent"],
            "channel_weights": {"direct_llm": 0.0, "single_agent": 1.0, "multi_agent": 1.0},
            "routing_rules": {
                "scenarios": {
                    "planning": {"preferred_channel": "multi_agent"},
                }
            },
        }
        router._proxy_to_runtime = AsyncMock(
            return_value=ChannelResponse(content="planned", channel="multi_agent")
        )

        result = await router.route("请帮我规划这周工作", ctx)
        assert result.channel == "multi_agent"
        proxied_ctx = router._proxy_to_runtime.await_args.args[1]
        assert proxied_ctx.force_channel == "multi_agent"

    @pytest.mark.asyncio
    async def test_route_simple_when_tenant_disables_direct_llm(self, router):
        ctx = ChatContext(tenant_id="tenant_strict")
        router._routing_policy = lambda: {
            "enabled_channels": ["direct_llm", "single_agent", "multi_agent"],
            "channel_weights": {"direct_llm": 0.0, "single_agent": 1.0, "multi_agent": 0.0},
            "routing_rules": {
                "tenants": {
                    "tenant_strict": {
                        "disable_direct_llm": True,
                        "default_complex_channel": "single_agent",
                    }
                }
            },
        }
        router._direct_llm.invoke = AsyncMock(
            return_value=ChannelResponse(content="unexpected", channel="direct_llm")
        )
        router._proxy_to_runtime = AsyncMock(
            return_value=ChannelResponse(content="go-runtime", channel="single_agent")
        )

        result = await router.route("你好", ctx)
        assert result.channel == "single_agent"
        router._direct_llm.invoke.assert_not_awaited()
        router._proxy_to_runtime.assert_awaited_once()

    def test_explain_route_forced(self, router):
        ctx = ChatContext(force_channel="multi_agent")
        result = router.explain_route("分析任务", ctx)
        assert result["decision"] == "multi_agent"
        assert result["reason"] == "forced_channel"
