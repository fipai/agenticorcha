from __future__ import annotations
"""Tests for DirectLLM Channel"""
import pytest
from unittest.mock import AsyncMock, patch

from gateway.channels.direct_llm import DirectLLMChannel
from gateway.channels.channel_base import ChatContext


@pytest.fixture
def channel():
    """创建 channel 实例（不真实调用 API）"""
    with patch("gateway.channels.direct_llm.AsyncOpenAI") as mock_client:
        yield DirectLLMChannel(api_key="test-key")


@pytest.fixture
def simple_context():
    return ChatContext(session_id="test-session")


class TestDirectLLMChannel:
    """通道一：直接 LLM 测试"""

    def test_channel_name(self, channel):
        assert channel.channel_name == "direct_llm"

    def test_can_handle_simple_question(self, channel):
        """简单问答应该被通道一处理"""
        context = ChatContext()
        assert channel.can_handle("你好", context) is True
        assert channel.can_handle("今天天气怎么样？", context) is True

    def test_cannot_handle_long_message(self, channel):
        """超过 50 字符的消息不应由通道一处理"""
        context = ChatContext()
        long_msg = "请帮我分析一下最近一周的销售数据趋势，并给出优化建议，同时总结一下主要问题和改进方向"
        assert channel.can_handle(long_msg, context) is False

    def test_cannot_handle_tool_keywords(self, channel):
        """包含工具/技能关键词的不应由通道一处理"""
        context = ChatContext()
        assert channel.can_handle("帮我调用天气API", context) is False
        assert channel.can_handle("执行工作流", context) is False

    def test_cannot_handle_complex_keywords(self, channel):
        """包含复杂任务关键词的不应由通道一处理"""
        context = ChatContext()
        assert channel.can_handle("帮我分析一下这个问题", context) is False
        assert channel.can_handle("请规划一下项目", context) is False

    def test_force_channel(self, channel):
        """强制指定通道应该生效"""
        context = ChatContext(force_channel="direct_llm")
        # 即使是长消息，强制指定也应该能处理
        assert channel.can_handle("随便什么内容", context) is True

    @pytest.mark.asyncio
    async def test_invoke_success(self, channel, simple_context):
        """测试成功调用"""
        mock_response = AsyncMock()
        mock_response.choices = [AsyncMock(message=AsyncMock(content="你好！有什么可以帮助你的？"))]
        mock_response.usage = AsyncMock(
            prompt_tokens=10,
            completion_tokens=20,
            total_tokens=30,
        )

        mock_client = AsyncMock()
        mock_client.chat.completions.create = AsyncMock(return_value=mock_response)
        channel._client = mock_client
        result = await channel.invoke("你好", simple_context)

        assert result.channel == "direct_llm"
        assert result.content == "你好！有什么可以帮助你的？"
        assert result.error is None
        assert "usage" in result.metadata

    @pytest.mark.asyncio
    async def test_invoke_error(self, channel, simple_context):
        """测试调用失败"""
        mock_client = AsyncMock()
        mock_client.chat.completions.create = AsyncMock(
            side_effect=Exception("API Error")
        )
        channel._client = mock_client
        result = await channel.invoke("你好", simple_context)

        assert result.error is not None
        assert "API Error" in result.error


class TestChatContext:
    """ChatContext 测试"""

    def test_default_values(self):
        ctx = ChatContext()
        assert ctx.session_id is None
        assert ctx.temperature == 0.7
        assert ctx.stream is False

    def test_custom_values(self):
        ctx = ChatContext(
            session_id="sess_123",
            user_id="user_456",
            tenant_id="tenant_789",
            model="gpt-4o",
            temperature=0.9,
        )
        assert ctx.session_id == "sess_123"
        assert ctx.model == "gpt-4o"
        assert ctx.temperature == 0.9
