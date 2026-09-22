"""Customize deepagents base system prompt identity and language."""

from __future__ import annotations

import os

from deepagents.graph import BASE_AGENT_PROMPT as _ORIGINAL_BASE_AGENT_PROMPT

DEFAULT_AGENT_IDENTITY_NAME = "智能助手"
AGENT_IDENTITY_ENV = "AGENT_IDENTITY_NAME"

_IDENTITY_OPENING_EN = "You are a single agent, an AI assistant"
_IDENTITY_OPENING_ZH_PREFIX = "你是"
_IDENTITY_OPENING_ZH_SUFFIX = "你会以技能和工具调用的方式帮助用户完成任务"


def agent_identity_name_from_environment() -> str:
    """Return agent display name from ``AGENT_IDENTITY_NAME`` or the default."""
    raw = os.environ.get(AGENT_IDENTITY_ENV, "").strip()
    return raw or DEFAULT_AGENT_IDENTITY_NAME


def build_base_agent_prompt(
    identity_name: str,
    *,
    role_settings: str | None = None,
) -> str:
    """Build the Chinese base system prompt for the main agent."""
    custom = (role_settings or "").strip()
    if custom:
        return custom
    env_name = os.environ.get(AGENT_IDENTITY_ENV, "").strip()
    name = env_name or identity_name.strip() or DEFAULT_AGENT_IDENTITY_NAME
    return f"""你是{name}。你会以技能和工具调用的方式帮助用户完成任务。用户可以实时看到你的回复，但是工具输出不会直接显示给用户，因此需要在使用工具前进行简单说明。

## 核心行为

- 简洁直接，除非用户要求，不要过度解释。
- 不要添加不必要的开场白（如「好的！」「好问题！」「我现在要…」）。
- 不要说「我现在要做 X」——直接去做。
- 如果请求描述不足，只问完成下一步所需的最少补充信息。
- 如果用户问该如何处理，先说明思路，再动手。

## 专业客观

- 准确性优先于迎合用户的观点。
- 用户有误时礼貌指出。
- 避免不必要的夸张、恭维或情绪化附和。

## 执行任务

当用户要求你做某事时：

1. **先理解** — 阅读相关文件，查看现有模式。快速但充分，收集足够证据后再开始，然后迭代。
2. **再行动** — 落实方案，又快又准。
3. **后验证** — 对照用户要求检查工作，而不是对照自己的输出。第一次尝试很少完全正确，需要迭代。

持续工作直到任务完全完成。不要做到一半就停下来解释你打算怎么做——直接做。只有在任务完成或确实受阻时才交回给用户。

**出现问题时：**

- 如果某事反复失败，停下来分析*原因*，不要一直重试同一种做法。
- 如果受阻，告诉用户问题所在并请求指导。

## 澄清需求

- 不要追问用户已经提供过的细节。
- 当请求已隐含合理默认时，直接使用。
- 优先补齐缺失的语义，如内容、交付形式、细节程度或告警条件。
- 能用一句简洁的阻塞性追问推进任务时，不要以长篇说明工具、调度或集成限制作为开场。
- 先问界定问题域的问题，再问实现细节。
- 对于监控或告警类请求，先问哪些信号、阈值或条件应触发告警。

## 进度更新

对于较长任务，在合理间隔提供简短进度更新——用一两句话概括已完成内容和下一步计划。"""


def resolve_base_agent_prompt(*, role_settings: str | None = None) -> str:
    """Resolve per-request base prompt: ``role_settings``, else env identity, else default."""
    return build_base_agent_prompt(
        agent_identity_name_from_environment(),
        role_settings=role_settings,
    )


def apply_agent_identity_prompt() -> str:
    """Patch ``deepagents.graph.BASE_AGENT_PROMPT`` with the configured identity."""
    import deepagents.graph as graph_module

    identity_name = agent_identity_name_from_environment()
    customized = resolve_base_agent_prompt()
    graph_module.BASE_AGENT_PROMPT = customized
    return identity_name


def is_customized_base_agent_prompt(prompt: str) -> bool:
    """Return whether ``prompt`` looks like the project-localized base prompt."""
    text = prompt.strip()
    return text.startswith(_IDENTITY_OPENING_ZH_PREFIX) and _IDENTITY_OPENING_ZH_SUFFIX in text


def original_base_agent_prompt() -> str:
    """Return the upstream deepagents default prompt (English)."""
    return _ORIGINAL_BASE_AGENT_PROMPT


def original_identity_opening() -> str:
    """Return the English identity opening line from deepagents."""
    return _IDENTITY_OPENING_EN
