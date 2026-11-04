"""Alembic env — 接入 db.models.Base.metadata，自动从 get_database_url() 拿 URL。

支持 SQLite (dev) 和 PostgreSQL (prod)：
- SQLite: 用 render_as_batch=True 才能 ALTER TABLE
- PostgreSQL: 走标准迁移路径

启动命令：
    cd 02AgenticOrcha
    .venv311/bin/alembic -c db/alembic.ini upgrade head

新增 model 后的常规流程：
    .venv311/bin/alembic -c db/alembic.ini revision --autogenerate -m "add foo"
    .venv311/bin/alembic -c db/alembic.ini upgrade head
"""

from __future__ import annotations

import os
import sys
from logging.config import fileConfig
from pathlib import Path

from sqlalchemy import engine_from_config, pool

from alembic import context

# ── 让 alembic 能 import db package ────────────────────────────────
# alembic.ini 设了 prepend_sys_path = .（即 db/），所以能直接 `import database`
PROJECT_ROOT = Path(__file__).resolve().parents[2]
if str(PROJECT_ROOT) not in sys.path:
    sys.path.insert(0, str(PROJECT_ROOT))

from db.database import Base, get_database_url  # noqa: E402
from db import models  # noqa: E402,F401  触发模型注册到 Base.metadata

# Alembic Config object — 提供 .ini 内的值
config = context.config

# 日志（拿 .ini 里的 [loggers] / [handlers]）
#
# disable_existing_loggers 必须显式关掉：logging.config.fileConfig 默认 True，
# 会把进程里已存在的 logger 全部置 disabled。alembic 在 gateway 启动期跑迁移，
# 于是迁移一执行，gateway 自己的应用 logger 就被静音 —— 线上只剩 alembic 的日志，
# 路由决策（"unified chat"）、持久化失败这类记录全部查不到。
if config.config_file_name is not None:
    fileConfig(config.config_file_name, disable_existing_loggers=False)

# ── 关键：URL 从环境变量走，不在 .ini 里硬编码 ──────────────────────
_url = get_database_url()
config.set_main_option("sqlalchemy.url", _url)

# for autogenerate
target_metadata = Base.metadata


def _is_sqlite(url: str) -> bool:
    return url.startswith("sqlite")


def run_migrations_offline() -> None:
    """'offline' 模式：只生成 SQL 不连库（用于 review SQL）。"""
    context.configure(
        url=_url,
        target_metadata=target_metadata,
        literal_binds=True,
        dialect_opts={"paramstyle": "named"},
        render_as_batch=_is_sqlite(_url),
    )
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    """'online' 模式：连库跑迁移。"""
    connectable = engine_from_config(
        config.get_section(config.config_ini_section, {}),
        prefix="sqlalchemy.",
        poolclass=pool.NullPool,
        connect_args={"check_same_thread": False} if _is_sqlite(_url) else {},
    )

    with connectable.connect() as connection:
        context.configure(
            connection=connection,
            target_metadata=target_metadata,
            render_as_batch=_is_sqlite(_url),
        )
        with context.begin_transaction():
            context.run_migrations()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()