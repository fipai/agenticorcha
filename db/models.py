"""SQLAlchemy ORM 模型 — dev 数据库 schema。

10 张表对应前端的 8 个 list endpoint + chat 持久化 + 用户/模型配置。
字段命名贴近前端期望的 JSON 形状（snake_case DB / camelCase 经 API 层转）。
"""

from __future__ import annotations

from datetime import datetime

from sqlalchemy import (
    JSON,
    Boolean,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    String,
    Text,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .database import Base


# ── 工具：时间戳默认值 ─────────────────────────────────────────────────
def _utcnow() -> datetime:
    return datetime.utcnow()


# ═══════════════════════════════════════════════════════════════════════
# 1. 用户
# ═══════════════════════════════════════════════════════════════════════


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    username: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(128))
    email: Mapped[str] = mapped_column(String(128), default="")
    role: Mapped[str] = mapped_column(String(32), default="user")  # user/admin
    avatar: Mapped[str] = mapped_column(String(32), default="fa-user")
    avatar_color: Mapped[str] = mapped_column(String(16), default="#6366F1")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)

    sessions: Mapped[list["Session"]] = relationship(back_populates="user")


# ═══════════════════════════════════════════════════════════════════════
# 2. 智能体
# ═══════════════════════════════════════════════════════════════════════


class Agent(Base):
    __tablename__ = "agents"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(64), index=True)
    description: Mapped[str] = mapped_column(Text, default="")
    icon: Mapped[str] = mapped_column(String(64), default="fa-robot")
    bg: Mapped[str] = mapped_column(String(16), default="#FEF3C7")
    color: Mapped[str] = mapped_column(String(16), default="#D97706")
    status: Mapped[str] = mapped_column(String(16), default="active")  # active/inactive
    category: Mapped[str] = mapped_column(String(64), default="通用")
    sort_order: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


class AgentConfig(Base):
    """Agent draft/published configuration snapshot.

    Agent metadata stays on ``agents``; behavior is versioned here so a
    published runtime never reads an in-progress Console edit.
    """

    __tablename__ = "agent_configs"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    agent_id: Mapped[int] = mapped_column(
        ForeignKey("agents.id", ondelete="CASCADE"), unique=True, index=True
    )
    draft_json: Mapped[str] = mapped_column(Text, default="{}")
    published_json: Mapped[str] = mapped_column(Text, default="{}")
    draft_version: Mapped[int] = mapped_column(Integer, default=1)
    published_version: Mapped[int] = mapped_column(Integer, default=0)
    published_at: Mapped[datetime | None] = mapped_column(DateTime, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )


class AgentResourceBinding(Base):
    """Resources selected by an Agent, currently knowledge bases only."""

    __tablename__ = "agent_resource_bindings"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    agent_id: Mapped[int] = mapped_column(
        ForeignKey("agents.id", ondelete="CASCADE"), index=True
    )
    resource_id: Mapped[int] = mapped_column(Integer, index=True)
    resource_type: Mapped[str] = mapped_column(String(16), default="kb", index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)


Index(
    "uq_agent_resource_binding",
    AgentResourceBinding.agent_id,
    AgentResourceBinding.resource_type,
    AgentResourceBinding.resource_id,
    unique=True,
)


# ═══════════════════════════════════════════════════════════════════════
# 3. 技能
# ═══════════════════════════════════════════════════════════════════════


class Skill(Base):
    __tablename__ = "skills"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    name_cn: Mapped[str] = mapped_column(String(128))
    description: Mapped[str] = mapped_column(Text, default="")
    icon: Mapped[str] = mapped_column(String(64), default="fa-cog")
    bg: Mapped[str] = mapped_column(String(16), default="#E0F2FE")
    color: Mapped[str] = mapped_column(String(16), default="#0EA5E9")
    usage_count: Mapped[int] = mapped_column(Integer, default=0)
    category: Mapped[str] = mapped_column(String(64), default="通用")
    status: Mapped[str] = mapped_column(String(16), default="active")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


# ═══════════════════════════════════════════════════════════════════════
# 4. 资源（kb / ds / metric）
# ═══════════════════════════════════════════════════════════════════════


class Resource(Base):
    __tablename__ = "resources"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    title: Mapped[str] = mapped_column(String(255))
    meta: Mapped[str] = mapped_column(String(255), default="")
    type: Mapped[str] = mapped_column(String(16), index=True)  # kb / ds / metric
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


Index("ix_resources_type_id", Resource.type, Resource.id)


# ═══════════════════════════════════════════════════════════════════════
# 5. 会话
# ═══════════════════════════════════════════════════════════════════════


class Session(Base):
    """会话 — 一次完整的多轮对话。

    ``id`` 用字符串（UUID 也行），方便和前端 conversation_id 对齐。
    """

    __tablename__ = "sessions"

    id: Mapped[str] = mapped_column(String(64), primary_key=True)
    title: Mapped[str] = mapped_column(String(255), default="")
    agent_name: Mapped[str] = mapped_column(String(64), default="")
    status: Mapped[str] = mapped_column(String(16), default="active")  # active/completed
    user_id: Mapped[int | None] = mapped_column(
        ForeignKey("users.id", ondelete="SET NULL"), nullable=True, index=True
    )
    agent_id: Mapped[int | None] = mapped_column(
        ForeignKey("agents.id", ondelete="SET NULL"), nullable=True, index=True
    )
    last_message_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)

    user: Mapped[User | None] = relationship(back_populates="sessions")
    messages: Mapped[list["Message"]] = relationship(
        back_populates="session", cascade="all, delete-orphan", order_by="Message.created_at"
    )


# ═══════════════════════════════════════════════════════════════════════
# 6. 消息
# ═══════════════════════════════════════════════════════════════════════


class Message(Base):
    __tablename__ = "messages"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    session_id: Mapped[str] = mapped_column(
        ForeignKey("sessions.id", ondelete="CASCADE"), index=True
    )
    role: Mapped[str] = mapped_column(String(16))  # user / assistant / system / tool
    content: Mapped[str] = mapped_column(Text, default="")
    content_type: Mapped[str] = mapped_column(String(16), default="text")
    tool_calls: Mapped[list | None] = mapped_column(JSON, default=None)
    ex_id: Mapped[str | None] = mapped_column(String(64), default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)

    session: Mapped[Session] = relationship(back_populates="messages")


Index("ix_messages_session_created", Message.session_id, Message.created_at)


# ═══════════════════════════════════════════════════════════════════════
# 7b. 技能绑定（agent ↔ skill 多对多）
# ═══════════════════════════════════════════════════════════════════════


class SkillBinding(Base):
    """Skill ↔ Agent 多对多关系。

    一个 agent 可绑定多个 skill（不同能力组合）；
    一个 skill 可被多个 agent 共享（同一检索/查询能力复用）。
    """

    __tablename__ = "skill_bindings"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    agent_id: Mapped[int] = mapped_column(
        ForeignKey("agents.id", ondelete="CASCADE"), index=True
    )
    skill_id: Mapped[int] = mapped_column(
        ForeignKey("skills.id", ondelete="CASCADE"), index=True
    )
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)


# (agent_id, skill_id) 唯一约束：同一 agent 不能重复绑同一 skill
UniqueConstraint = __import__("sqlalchemy", fromlist=["UniqueConstraint"]).UniqueConstraint
Index("uq_skill_bindings_agent_skill", SkillBinding.agent_id, SkillBinding.skill_id, unique=True)


# ═══════════════════════════════════════════════════════════════════════
# 7. 任务（自动 / 手动）
# ═══════════════════════════════════════════════════════════════════════


class Task(Base):
    __tablename__ = "tasks"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    type: Mapped[str] = mapped_column(String(16), default="auto")  # auto / manual
    name: Mapped[str] = mapped_column(String(128))
    description: Mapped[str] = mapped_column(String(255), default="")
    status: Mapped[str] = mapped_column(String(16), default="待执行")  # 启用/待执行/已停止
    schedule: Mapped[str] = mapped_column(String(64), default="")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


# ═══════════════════════════════════════════════════════════════════════
# 8. 通知
# ═══════════════════════════════════════════════════════════════════════


class Notification(Base):
    __tablename__ = "notifications"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    title: Mapped[str] = mapped_column(String(255))
    description: Mapped[str] = mapped_column(Text, default="")
    time_label: Mapped[str] = mapped_column(String(32), default="")  # "10 分钟前"
    read: Mapped[bool] = mapped_column(Boolean, default=False, index=True)
    icon: Mapped[str] = mapped_column(String(64), default="fa-info-circle")
    color: Mapped[str] = mapped_column(String(16), default="#3B82F6")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


# ═══════════════════════════════════════════════════════════════════════
# 8b. 触发器（替代 Notification 充当 trigger 的临时方案）
# ═══════════════════════════════════════════════════════════════════════


class Trigger(Base):
    """触发器 — 调度型事件的真实存储。

    与 Notification 的区别：Notification 是 UI 通知（read=未读）；
    Trigger 是业务事件（schedule 触发 → 调对应 agent 执行任务）。
    原 trigger 列表临时从 Notification 派生（2026-08-30 之前的实现），
    现独立建表。
    """

    __tablename__ = "triggers"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(128))
    type: Mapped[str] = mapped_column(String(32), default="schedule")  # schedule / event / webhook
    schedule: Mapped[str] = mapped_column(String(128), default="")  # cron 表达式或 ISO 时间
    agent_id: Mapped[int | None] = mapped_column(
        ForeignKey("agents.id", ondelete="SET NULL"), index=True, nullable=True
    )
    enabled: Mapped[bool] = mapped_column(Boolean, default=True, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


# ═══════════════════════════════════════════════════════════════════════
# 9. 产出物
# ═══════════════════════════════════════════════════════════════════════


class Artifact(Base):
    __tablename__ = "artifacts"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    title: Mapped[str] = mapped_column(String(255))
    type: Mapped[str] = mapped_column(String(32), default="文档")
    time_label: Mapped[str] = mapped_column(String(32), default="")
    icon: Mapped[str] = mapped_column(String(64), default="fa-file")
    color: Mapped[str] = mapped_column(String(16), default="#EF4444")
    session_id: Mapped[str | None] = mapped_column(
        ForeignKey("sessions.id", ondelete="SET NULL"), nullable=True
    )
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


# ═══════════════════════════════════════════════════════════════════════
# 10. 大模型配置
# ═══════════════════════════════════════════════════════════════════════


class LlmConfig(Base):
    __tablename__ = "llm_configs"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    model_id: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(128))
    base_url: Mapped[str] = mapped_column(String(255), default="")
    model_name: Mapped[str] = mapped_column(String(128), default="")
    api_key: Mapped[str] = mapped_column(String(255), default="")
    is_default: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)


# ═══════════════════════════════════════════════════════════════════════
# 12. Token 用量(由 agent gateway 上报,DashboardToken 消费)
# ═══════════════════════════════════════════════════════════════════════


class TokenUsage(Base):
    """LLM token 用量 — 每条 chat 完成后 agent gateway 上报一行。

    ``provider`` = vendor (openai/anthropic/...), ``model`` = 实际模型名。
    ``at`` 用毫秒时间戳落库,方便时序聚合按 bucket 切。

    ``prompt_tokens`` / ``completion_tokens`` / ``cache_*`` 可以为 NULL：
    direct_llm 的 token 计数帧只带总量，拆分拿不到就留 NULL，
    不能写 0 —— 0 会被渲染成「没消耗 prompt token」这种不存在的结论。

    ``tenant_uuid`` / ``is_mock`` / ``per_model`` 三列是 credit 阶段 0 加的
    （2026-11-27）：用量计量口径见 08Contract 的 usage_conventions 段。
    """

    __tablename__ = "token_usage"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    conversation_id: Mapped[str | None] = mapped_column(String(64), default=None, index=True)
    user_id: Mapped[int | None] = mapped_column(
        ForeignKey("users.id", ondelete="SET NULL"), nullable=True, index=True
    )
    tenant_id: Mapped[str | None] = mapped_column(String(64), default=None, index=True)
    # 跨产品统一租户键 —— Account 的 tenant_uuid（取自已验签 JWT 的 claim）。
    # 与 tenant_id 并存：有的场景直填 uuid，有的场景只有本地 id 由采集侧换算，
    # 两列互相不替代。拿不到就留 NULL，不猜：没有依据的键比空键更糟。
    tenant_uuid: Mapped[str | None] = mapped_column(String(36), default=None, index=True)
    agent_name: Mapped[str | None] = mapped_column(String(64), default=None, index=True)
    provider: Mapped[str] = mapped_column(String(32), default="unknown", index=True)
    model: Mapped[str] = mapped_column(String(64), default="")
    prompt_tokens: Mapped[int | None] = mapped_column(Integer, nullable=True)
    completion_tokens: Mapped[int | None] = mapped_column(Integer, nullable=True)
    total_tokens: Mapped[int] = mapped_column(Integer, default=0)
    cache_hit_tokens: Mapped[int | None] = mapped_column(Integer, nullable=True)
    cache_miss_tokens: Mapped[int | None] = mapped_column(Integer, nullable=True)
    # mock 流量标记。**可空**：加列之前写的历史行无从判断是不是 mock，
    # 留 NULL 是「不知道」，填 0 是「断言不是 mock」。mock 照收照留痕，
    # 阶段 1 算 credit 时不进账 —— 留痕和计费是两件事。
    is_mock: Mapped[bool | None] = mapped_column(Boolean, default=None)
    # 一次聊天内各模型的完整 token 分布（JSON 字符串）。
    # 一行 = 一次 chat，多模型时 model 列只记最大的那个 —— 总量对、模型归属失真。
    # 这一列存完整分布，阶段 1 按 model 精确计价时用。行语义不变（Console 的
    # Token 页按 chat 聚合展示，改行数会动它的口径）。
    per_model: Mapped[str | None] = mapped_column(Text, default=None)
    at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow, index=True)


Index("ix_token_usage_at_agent", TokenUsage.at, TokenUsage.agent_name)
Index("ix_token_usage_at_provider", TokenUsage.at, TokenUsage.provider)


# ═══════════════════════════════════════════════════════════════════════
# 13. 审计日志(P2-3 — 独立表 + 写 hook)
# ═══════════════════════════════════════════════════════════════════════


class AuditLog(Base):
    """审计日志 — 任何写接口(POST/PUT/DELETE)落地一行。

    设计原则:
    - 只追加、不修改(append-only)。
    - ``target`` 拼出 "<table>:<id>" 或 "<table>:<action>:<id>",方便搜索。
    - ``metadata`` 用 JSON 落 diff / 请求头摘要 / IP / 调用方身份。
    - ``source`` 区分 admin / console / agent / api 四类调用方。
    """

    __tablename__ = "audit_log"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    actor: Mapped[str] = mapped_column(String(64), default="anonymous", index=True)
    actor_id: Mapped[int | None] = mapped_column(
        ForeignKey("users.id", ondelete="SET NULL"), nullable=True, index=True
    )
    action: Mapped[str] = mapped_column(String(16), index=True)  # create/update/delete/login/export
    target: Mapped[str] = mapped_column(String(128), default="", index=True)
    source: Mapped[str] = mapped_column(String(16), default="api", index=True)  # admin/console/agent/api
    tenant_id: Mapped[str | None] = mapped_column(String(64), default=None, index=True)
    ip: Mapped[str | None] = mapped_column(String(64), default=None)
    metadata_json: Mapped[str | None] = mapped_column(Text, default=None)  # JSON 字符串
    at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow, index=True)


Index("ix_audit_log_at_target", AuditLog.at, AuditLog.target)
Index("ix_audit_log_actor_at", AuditLog.actor, AuditLog.at)


# ═══════════════════════════════════════════════════════════════════════
# 14. 租户 (P2-4 — 独立 tenants 表,Console 做租户管理 + 配额 + SSO 配置)
# ═══════════════════════════════════════════════════════════════════════


class Tenant(Base):
    """租户 — 多客户共享平台时的隔离单位。

    设计要点:
    - ``name`` 唯一,前端按 name 路由。``display_name`` 给 UI 用。
    - ``plan`` ∈ {free, starter, pro, enterprise},控制后续配额策略。
    - ``quota_config`` 存 JSON:{tokens_per_day, agents_max, sessions_per_month, ...}。
    - ``sso_config`` 存 JSON:{provider, client_id, issuer, ...},对接 SAML/OIDC。
    - ``billing_email`` 计费 / 续费通知收件人。
    """

    __tablename__ = "tenants"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(128))
    plan: Mapped[str] = mapped_column(String(32), default="free", index=True)
    status: Mapped[str] = mapped_column(String(16), default="active", index=True)  # active/suspended/deleted
    quota_config: Mapped[str | None] = mapped_column(Text, default=None)  # JSON
    sso_config: Mapped[str | None] = mapped_column(Text, default=None)  # JSON
    billing_email: Mapped[str | None] = mapped_column(String(128), default=None)
    contact_name: Mapped[str | None] = mapped_column(String(64), default=None)
    contact_phone: Mapped[str | None] = mapped_column(String(32), default=None)
    note: Mapped[str | None] = mapped_column(Text, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )


# ═══════════════════════════════════════════════════════════════════════
# 17. Config KV (P2-7 — 配置中心: feature flags / 灰度比例 / 阈值 等)
# ═══════════════════════════════════════════════════════════════════════


class ConfigKV(Base):
    """通用 KV 配置 — 平台级 feature flags / 阈值 / 灰度比例。

    设计要点:
    - ``key`` 唯一,前端按 key 读。命名建议 ``section.sub.item``(e.g. ``rag.chunk_size``)。
    - ``value`` 落 JSON 字符串,bool/int/float/list 都用同一字段。
    - ``value_type`` 提示前端怎么反序列化(bool / int / float / str / json)。
    - ``is_secret`` 标记敏感配置(API key 等),列表返回时打码,详情接口透出。
    - ``description`` 给运维/PM 看,说明这个 key 控制什么。
    - ``updated_by`` 谁最后改的(可空,system default 不填)。
    """

    __tablename__ = "config_kv"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    key: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    value: Mapped[str] = mapped_column(Text, default="")
    value_type: Mapped[str] = mapped_column(String(16), default="str")
    is_secret: Mapped[bool] = mapped_column(Boolean, default=False, index=True)
    description: Mapped[str | None] = mapped_column(Text, default=None)
    category: Mapped[str] = mapped_column(String(64), default="general", index=True)
    updated_by: Mapped[str | None] = mapped_column(String(64), default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )


# ═══════════════════════════════════════════════════════════════════════
# 18. Eval Harness (P2-8 — 离线 / 线上 评测运行 + 评分)
# ═══════════════════════════════════════════════════════════════════════


class EvalRun(Base):
    """一次评测运行 — 一组用例对一组 agent / skill 配置的批量打分。

    设计要点:
    - ``target_kind`` ∈ {agent, skill, workflow},决定 ``target_id`` 指代什么。
    - ``target_id`` / ``target_name`` 冗余存 name 方便查询不 join。
    - ``dataset_size`` 总用例数;``dataset_passed`` 通过数(算 pass@1)。
    - ``metrics_json`` 存总分 + 分项指标(JSON),后续接 LangSmith 自定义 metric。
    - ``status`` ∈ {pending, running, completed, failed}。
    """

    __tablename__ = "eval_runs"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(128), index=True)
    target_kind: Mapped[str] = mapped_column(String(16), index=True)  # agent/skill/workflow
    target_id: Mapped[int | None] = mapped_column(Integer, nullable=True, index=True)
    target_name: Mapped[str | None] = mapped_column(String(128), default=None)
    dataset_name: Mapped[str] = mapped_column(String(128), default="default")
    dataset_size: Mapped[int] = mapped_column(Integer, default=0)
    dataset_passed: Mapped[int] = mapped_column(Integer, default=0)
    score: Mapped[float] = mapped_column(Integer, default=0)  # SQLite 没有 float 类型,这里走 Numeric 更准;先 Integer 占位
    metrics_json: Mapped[str | None] = mapped_column(Text, default=None)
    status: Mapped[str] = mapped_column(String(16), default="pending", index=True)
    note: Mapped[str | None] = mapped_column(Text, default=None)
    triggered_by: Mapped[str | None] = mapped_column(String(64), default=None)
    started_at: Mapped[datetime | None] = mapped_column(DateTime, default=None)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow, index=True)
    data_source: Mapped[str] = mapped_column(String(16), default="REAL", nullable=False)


class EvalResult(Base):
    """单条用例结果(挂在 EvalRun 下)。"""

    __tablename__ = "eval_results"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    run_id: Mapped[int] = mapped_column(
        ForeignKey("eval_runs.id", ondelete="CASCADE"), index=True
    )
    case_id: Mapped[str] = mapped_column(String(64), index=True)
    question: Mapped[str] = mapped_column(Text, default="")
    expected: Mapped[str | None] = mapped_column(Text, default=None)
    actual: Mapped[str | None] = mapped_column(Text, default=None)
    score: Mapped[float] = mapped_column(Integer, default=0)
    passed: Mapped[bool] = mapped_column(Boolean, default=False)
    latency_ms: Mapped[int] = mapped_column(Integer, default=0)
    tokens_used: Mapped[int] = mapped_column(Integer, default=0)
    error: Mapped[str | None] = mapped_column(Text, default=None)
    metadata_json: Mapped[str | None] = mapped_column(Text, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)


Index("ix_eval_results_run_passed", EvalResult.run_id, EvalResult.passed)


# ═══════════════════════════════════════════════════════════════════════
# 15. MCP Servers (P2-5 — Model Context Protocol 接入点管理)
# ═══════════════════════════════════════════════════════════════════════


class McpServer(Base):
    """MCP Server — Model Context Protocol 接入点管理。

    设计要点:
    - ``transport`` ∈ {stdio, http, sse, websocket}。
    - ``url`` 远端 URL;stdio 模式下留空,command/args 走 env_config。
    - ``tools_json`` 缓存 server 暴露的工具列表(health check 时刷新)。
    - ``status`` 由 health check 周期刷新:healthy / unhealthy / unknown。
    - ``enabled`` 用户控制启用/停用,跟 status 解耦。
    """

    __tablename__ = "mcp_servers"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(128))
    description: Mapped[str] = mapped_column(Text, default="")
    transport: Mapped[str] = mapped_column(String(16), default="http")
    url: Mapped[str | None] = mapped_column(String(512), default=None)
    env_config: Mapped[str | None] = mapped_column(Text, default=None)  # JSON: 命令/环境变量
    tools_json: Mapped[str | None] = mapped_column(Text, default=None)  # JSON: [{name, description}]
    enabled: Mapped[bool] = mapped_column(Boolean, default=True, index=True)
    status: Mapped[str] = mapped_column(String(16), default="unknown", index=True)
    last_check_at: Mapped[datetime | None] = mapped_column(DateTime, default=None)
    last_error: Mapped[str | None] = mapped_column(Text, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )


# ═══════════════════════════════════════════════════════════════════════
# 16. Channels (P2-6 — 消息通道:webhook / email / slack / wecom 等)
# ═══════════════════════════════════════════════════════════════════════


class Channel(Base):
    """消息通道 — 外部系统对接(Agent 输出 / 通知 / 报警触达渠道)。

    设计要点:
    - ``type`` ∈ {webhook, email, slack, wecom, dingtalk, feishu, sms}。
    - ``config`` JSON 存 type-specific 配置(webhook url / slack token / email smtp)。
    - ``agents`` 关联该通道的 agent 名列表(JSON 数组)。
    - ``status`` 由 health check 周期刷新:healthy / unhealthy / unknown。
    """

    __tablename__ = "channels"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    name: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(128))
    type: Mapped[str] = mapped_column(String(16), index=True)
    config_json: Mapped[str | None] = mapped_column(Text, default=None)
    agents_json: Mapped[str | None] = mapped_column(Text, default=None)  # JSON: ["销售分析", "周报生成"]
    enabled: Mapped[bool] = mapped_column(Boolean, default=True, index=True)
    status: Mapped[str] = mapped_column(String(16), default="unknown", index=True)
    last_check_at: Mapped[datetime | None] = mapped_column(DateTime, default=None)
    last_error: Mapped[str | None] = mapped_column(Text, default=None)
    note: Mapped[str | None] = mapped_column(Text, default=None)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime, default=_utcnow, onupdate=_utcnow
    )


# ═══════════════════════════════════════════════════════════════════════
# 18. 判断留痕 (judgements)
# ═══════════════════════════════════════════════════════════════════════


class JudgementRecord(Base):
    """判断留痕落库行 —— 对应契约层 schemas/judgement-record.schema.json。

    **索引列是文档的投影，不是另存一份。** ``judgement`` 列是权威来源，
    其余各列都等于文档里对应位置的值（x-fip-consistency 六条）。同一件事
    记两遍必然分叉，分叉之后没人知道该信哪一份。

    租户键：``tenant_id`` 是本地键（企业 id 的字符串形式），``tenant_uuid``
    是跨产品键 —— 本产品换算不出 Account 的 tenant_uuid 时留 None，
    **不猜**：没有依据的键比空键更糟。换算在 AuditHub 采集侧做。
    """

    __tablename__ = "judgements"

    id: Mapped[str] = mapped_column(String(64), primary_key=True)
    tenant_id: Mapped[str | None] = mapped_column(String(128), default=None, index=True)
    tenant_uuid: Mapped[str | None] = mapped_column(String(128), default=None, index=True)
    produced_at: Mapped[datetime] = mapped_column(DateTime, index=True)
    subject_type: Mapped[str] = mapped_column(String(100), index=True)
    subject_id: Mapped[str] = mapped_column(String(128), index=True)
    action_ref: Mapped[str | None] = mapped_column(String(128), default=None)
    basis_method: Mapped[str] = mapped_column(String(16), index=True)
    basis_rule_ref: Mapped[str | None] = mapped_column(String(200), default=None)
    confidence_score: Mapped[float] = mapped_column(default=1.0)
    simulation_is_mock: Mapped[int] = mapped_column(Integer, default=0)
    judgement: Mapped[str] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)


Index("ix_judgements_subject", JudgementRecord.subject_type, JudgementRecord.subject_id)
