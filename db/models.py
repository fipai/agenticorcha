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
    last_message_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=_utcnow)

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
