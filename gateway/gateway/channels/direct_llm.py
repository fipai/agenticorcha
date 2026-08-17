from __future__ import annotations
"""Channel 1: Direct LLM - 简单问答，直接调用大模型"""
import logging
from openai import AsyncOpenAI
from openai.types.chat import ChatCompletion

from gateway.channels.channel_base import BaseChannel, ChannelResponse, ChatContext
from gateway.config_client import get_config_client
from gateway.settings import settings

logger = logging.getLogger(__name__)


class DirectLLMChannel(BaseChannel):
    """
    通道一：直接调用大模型

    适用场景：
    - 简单问答、常识查询
    - 无需工具/技能调用
    - 低延迟同步响应
    """

    channel_name = "direct_llm"

    def __init__(
        self,
        api_key: str | None = None,
        default_model: str | None = None,
        base_url: str | None = None,
    ):
        # If explicit model/provider params are provided, keep them stable and
        # skip runtime config hot-reload to avoid unintentionally replacing
        # injected test clients or explicit overrides.
        self._runtime_sync_enabled = (
            api_key is None and default_model is None and base_url is None
        )
        self.api_key = api_key or settings.openai_api_key
        self.base_url = base_url or settings.openai_base_url
        self.default_model = default_model or settings.openai_default_model
        self.default_temperature = settings.openai_default_temperature
        self._client: AsyncOpenAI | None = None

    @property
    def client(self) -> AsyncOpenAI:
        if self._client is None:
            self._client = AsyncOpenAI(
                api_key=self.api_key,
                base_url=self.base_url,
            )
        return self._client

    def _sync_runtime_config(self) -> None:
        """Sync model/provider config from gateway local runtime config store."""
        if not self._runtime_sync_enabled:
            return

        cfg = get_config_client().get_openai_config()

        next_api_key = cfg.get("api_key") or settings.openai_api_key
        next_base_url = cfg.get("base_url") or settings.openai_base_url
        next_model = cfg.get("default_model") or settings.openai_default_model
        next_temp = cfg.get("default_temperature")
        if not isinstance(next_temp, (int, float)):
            next_temp = settings.openai_default_temperature

        changed = (
            next_api_key != self.api_key
            or next_base_url != self.base_url
            or next_model != self.default_model
            or float(next_temp) != float(self.default_temperature)
        )

        if changed:
            self.api_key = str(next_api_key)
            self.base_url = str(next_base_url)
            self.default_model = str(next_model)
            self.default_temperature = float(next_temp)
            # Recreate OpenAI client with the latest runtime configuration.
            self._client = None

    def can_handle(self, message: str, context: ChatContext) -> bool:
        """判断逻辑：消息短且无工具意图"""
        self._sync_runtime_config()

        # 强制指定通道
        if context.force_channel == "direct_llm":
            return True

        # 长度限制
        if len(message) > get_config_client().get_channel1_max_length():
            return False

        # 关键词排除
        tool_keywords = ["工作流", "技能", "调用", "tool", "workflow", "agent"]
        if any(kw in message.lower() for kw in tool_keywords):
            return False

        # 复杂任务关键词排除
        complex_keywords = ["分析", "规划", "拆解", "为什么", "讨论", "多个", "协作"]
        if any(kw in message for kw in complex_keywords):
            return False

        return True

    async def invoke(self, message: str, context: ChatContext) -> ChannelResponse:
        """直接调用 LLM，返回完整响应"""
        try:
            self._sync_runtime_config()
            model = context.model or self.default_model
            temperature = context.temperature or self.default_temperature

            # 构建 messages
            messages = []

            # 自定义 system_prompt
            system_prompt = context.extra.get("system_prompt") if context.extra else None
            messages.append({"role": "system", "content": system_prompt or "你是一个有用的AI助手。"})

            # 对话历史
            history = context.extra.get("history") if context.extra else None
            if history:
                for msg in history:
                    messages.append({"role": msg.get("role", "user"), "content": msg.get("content", "")})

            # 当前消息
            messages.append({"role": "user", "content": message})

            response: ChatCompletion = await self.client.chat.completions.create(
                model=model,
                messages=messages,
                temperature=temperature,
                stream=False,
                max_tokens=context.extra.get("max_tokens") if context.extra else None,
            )

            content = response.choices[0].message.content or ""
            usage = {}
            if response.usage:
                usage = {
                    "prompt_tokens": response.usage.prompt_tokens,
                    "completion_tokens": response.usage.completion_tokens,
                    "total_tokens": response.usage.total_tokens,
                }

            return ChannelResponse(
                content=content,
                channel=self.channel_name,
                metadata={
                    "model": model,
                    "usage": usage,
                },
            )

        except Exception as e:
            logger.exception("DirectLLMChannel invoke failed")
            return ChannelResponse(
                content="",
                channel=self.channel_name,
                error=f"LLM调用失败: {str(e)}",
            )

    async def stream(self, message: str, context: ChatContext):
        """SSE 流式响应"""
        try:
            self._sync_runtime_config()
            model = context.model or self.default_model
            temperature = context.temperature or self.default_temperature

            # 构建 messages
            messages = []
            system_prompt = context.extra.get("system_prompt") if context.extra else None
            messages.append({"role": "system", "content": system_prompt or "你是一个有用的AI助手。"})

            history = context.extra.get("history") if context.extra else None
            if history:
                for msg in history:
                    messages.append({"role": msg.get("role", "user"), "content": msg.get("content", "")})

            messages.append({"role": "user", "content": message})

            stream = await self.client.chat.completions.create(
                model=model,
                messages=messages,
                temperature=temperature,
                stream=True,
                max_tokens=context.extra.get("max_tokens") if context.extra else None,
            )

            async for chunk in stream:
                content = chunk.choices[0].delta.content
                if content:
                    yield f"data: {content}\n\n"

            yield "event: done\ndata: \n\n"

        except Exception as e:
            logger.exception("DirectLLMChannel stream failed")
            yield f"event: error\ndata: {str(e)}\n\n"
