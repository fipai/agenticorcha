from __future__ import annotations
"""Base classes for all channels"""
from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from typing import Any, AsyncIterator


@dataclass
class ChannelResponse:
    """统一响应格式"""
    content: str
    channel: str
    metadata: dict = field(default_factory=dict)
    stream: bool = False
    error: str | None = None

    def to_dict(self) -> dict:
        return {
            "content": self.content,
            "channel": self.channel,
            "metadata": self.metadata,
            "error": self.error,
        }


@dataclass
class ChatContext:
    """对话上下文"""
    session_id: str | None = None
    user_id: str | None = None
    tenant_id: str | None = None
    model: str | None = None
    temperature: float = 0.7
    stream: bool = False
    force_channel: str | None = None  # 强制指定通道
    extra: dict = field(default_factory=dict)


class BaseChannel(ABC):
    """三个通道的统一抽象"""

    @property
    @abstractmethod
    def channel_name(self) -> str:
        """通道名称标识"""
        pass

    @abstractmethod
    async def invoke(self, message: str, context: ChatContext) -> ChannelResponse:
        """同步调用 - 等待完整响应"""
        pass

    async def stream(self, message: str, context: ChatContext) -> AsyncIterator[str]:
        """流式调用 - yield 每个 token"""
        # 默认实现：调用 invoke 后分词返回
        response = await self.invoke(message, context)
        if response.error:
            yield f"error: {response.error}"
            return
        # 简单实现：直接返回完整内容
        yield response.content

    def can_handle(self, message: str, context: ChatContext) -> bool:
        """
        判断是否应该由此通道处理。
        路由层按顺序遍历，返回 True 则选择此通道。
        子类可重写自定义逻辑。
        """
        return False

    async def health_check(self) -> bool:
        """通道健康检查"""
        return True
