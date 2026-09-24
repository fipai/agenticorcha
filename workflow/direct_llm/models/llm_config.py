"""
LlmConfig — 大模型配置 ORM 模型

数据源:02AgenticOrcha/gateway 写入的 SQLite (data/dev.db.llm_configs),
即 Console Models 页面管理的同一张表。

字段定义对齐 gateway/db/models.py:LlmConfig:
    id, model_id, display_name, base_url, model_name, api_key, is_default, created_at

为了让原有 LLM 适配器(ChatGpt/Deepseek/Doubao/...)无须修改即可工作,
保留了通过 @property 暴露的别名:
    config.endpoint         -> config.base_url
    config.key              -> config.api_key
    config.llm_name         -> config.model_name
    config.type             -> LlmFactory 推断 (azure.com -> 1=ChatGpt)
以及 Azure OpenAI 强依赖的字段(不在 gateway 表里):
    config.llm_version      -> env 'azure.version' or '2024-02-01'
    config.encoding_name    -> env 'azure.encoding_name' or 'cl100k_base'
    config.max_tokens       -> 4096
    config.max_response_token -> 2048
    config.token_per_msg    -> 4
    config.replay_token     -> 4
这些值在 ChatGpt 等适配器里以 self.config.max_response_token 等形式读取。
"""

from __future__ import annotations

import os
from datetime import datetime
from typing import Annotated

from sqlmodel import SQLModel, Field, Column, DateTime, String, Boolean


# Azure OpenAI 专用默认值(不在 gateway 表里,但 ChatGpt 需要)
_AZURE_API_VERSION_DEFAULT = os.getenv('azure.version', '2024-02-01')
_AZURE_ENCODING_DEFAULT = os.getenv('azure.encoding_name', 'cl100k_base')
_MAX_TOKENS_DEFAULT = 4096
_MAX_RESPONSE_TOKEN_DEFAULT = 2048
_TOKEN_PER_MSG_DEFAULT = 4
_REPLAY_TOKEN_DEFAULT = 4


class LlmConfig(SQLModel, table=True):
    """大模型配置 — 与 gateway.db.models.LlmConfig 同 schema。

    由 gateway/unified_main.py 的 /api/v1/models 接口写入,
    direct_llm 与 gateway 共享此表作为唯一 source of truth。
    """

    __tablename__ = 'llm_configs'

    id: Annotated[int, Field(primary_key=True, description='id')]
    model_id: Annotated[str, Field(sa_column=Column('model_id', String(64), unique=True, index=True), description='模型标识(前端传入)')]
    display_name: Annotated[str, Field(sa_column=Column('display_name', String(128)), description='展示名')]
    base_url: Annotated[str, Field(sa_column=Column('base_url', String(255)), description='大模型 base URL / Azure endpoint')]
    model_name: Annotated[str, Field(sa_column=Column('model_name', String(128)), description='Azure 部署名 / OpenAI 模型名')]
    api_key: Annotated[str, Field(sa_column=Column('api_key', String(255)), description='大模型 API key')]
    is_default: Annotated[bool, Field(sa_column=Column('is_default', Boolean, default=False), description='是否为默认模型')]
    created_at: Annotated[datetime, Field(sa_column=Column('created_at', DateTime, default=datetime.utcnow), description='创建时间')]

    # ── 旧字段别名(兼容 ChatGpt/Deepseek/... 的 self.config.<xxx> 访问)──

    @property
    def endpoint(self) -> str:
        """旧字段别名:原 Azure endpoint → 现行 base_url。"""
        return self.base_url or ''

    @property
    def key(self) -> str:
        """旧字段别名:原 API key → 现行 api_key。"""
        return self.api_key or ''

    @property
    def llm_name(self) -> str:
        """旧字段别名:原 Azure deployment name / OpenAI 模型名 → 现行 model_name。"""
        return self.model_name or ''

    @property
    def name(self) -> str:
        """旧字段别名:原配置名称 → 现行 model_id(前端传入的标识)。"""
        return self.model_id or ''

    @property
    def type(self) -> int:
        """由 base_url 推断类型,与 LlmFactory.create() 的 type 分支保持一致。

        规则(与 llm_factory.create 的 elif 链对齐):
            azure.com                  -> 1 (ChatGpt)
            dashscope.aliyuncs.com     -> 3 (Qwen)
            moonshot.cn                -> 4 (Moonshot)
            deepseek.com               -> 5 (Deepseek)
            volcengine / doubao        -> 6 (Doubao)
            其余 OpenAI 兼容             -> 7 (DeepseekReasoner, 占位)
        """
        url = (self.base_url or '').lower()
        if 'azure.com' in url or 'openai.azure' in url:
            return 1
        if 'dashscope' in url:
            return 3
        if 'moonshot' in url:
            return 4
        if 'deepseek' in url:
            return 5
        if 'volcengine' in url or 'doubao' in url:
            return 6
        return 7

    # ── 旧硬编码字段(不在 gateway 表里,但适配器需要)──

    @property
    def llm_version(self) -> str:
        """Azure api_version。仅 ChatGpt 使用;其他适配器忽略。"""
        return _AZURE_API_VERSION_DEFAULT

    @property
    def encoding_name(self) -> str:
        """tiktoken 编码名,默认 cl100k_base。"""
        return _AZURE_ENCODING_DEFAULT

    @property
    def max_tokens(self) -> int:
        """上下文总 token 上限。"""
        return _MAX_TOKENS_DEFAULT

    @property
    def max_response_token(self) -> int:
        """单次回复最大 token。"""
        return _MAX_RESPONSE_TOKEN_DEFAULT

    @property
    def token_per_msg(self) -> int:
        """消息间额外 token。"""
        return _TOKEN_PER_MSG_DEFAULT

    @property
    def replay_token(self) -> int:
        """回复消息额外 token。"""
        return _REPLAY_TOKEN_DEFAULT

    def __repr__(self) -> str:
        masked = (self.api_key[:6] + '...' + self.api_key[-4:]) if self.api_key else '(empty)'
        return (
            f'<LlmConfig id={self.id} model_id={self.model_id!r} '
            f'display_name={self.display_name!r} base_url={self.base_url!r} '
            f'model_name={self.model_name!r} api_key={masked} type={self.type}>'
        )
