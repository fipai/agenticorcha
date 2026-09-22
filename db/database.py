"""SQLite dev database — engine + session helpers.

dev 一键起、零外部依赖，所有 list endpoint 落到这里。
prod 切 PG 只需替换 ``DATABASE_URL``。
"""

from __future__ import annotations

import os
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator

from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker


# ── 项目根目录 ────────────────────────────────────────────────────────
PROJECT_ROOT = Path(__file__).resolve().parent.parent
DATA_DIR = PROJECT_ROOT / "data"
DEFAULT_DB_PATH = DATA_DIR / "dev.db"


def get_database_url() -> str:
    """优先读环境变量，否则落 SQLite。

    接受：
      - DATABASE_URL=sqlite:///abs/path.db
      - DATABASE_URL=postgresql+psycopg://...
      - 未设置 → SQLite://data/dev.db
    """
    url = (os.environ.get("DATABASE_URL") or "").strip()
    if url:
        return url
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    return f"sqlite:///{DEFAULT_DB_PATH}"


class Base(DeclarativeBase):
    """所有 ORM 模型的基类。"""


_engine: Engine | None = None
_SessionLocal: sessionmaker[Session] | None = None


def get_engine() -> Engine:
    global _engine
    if _engine is None:
        url = get_database_url()
        connect_args = {"check_same_thread": False} if url.startswith("sqlite") else {}
        _engine = create_engine(
            url,
            connect_args=connect_args,
            echo=False,
            pool_pre_ping=True,
        )
        # SQLite: 启用外键约束
        if url.startswith("sqlite"):
            @event.listens_for(_engine, "connect")
            def _enable_fk(dbapi_conn, _):  # noqa: ANN001
                cur = dbapi_conn.cursor()
                cur.execute("PRAGMA foreign_keys=ON")
                cur.close()

    return _engine


def get_session_factory() -> sessionmaker[Session]:
    global _SessionLocal
    if _SessionLocal is None:
        _SessionLocal = sessionmaker(
            bind=get_engine(), autoflush=False, autocommit=False, expire_on_commit=False
        )
    return _SessionLocal


@contextmanager
def session_scope() -> Iterator[Session]:
    """事务作用域：自动 commit / rollback。

    用法::

        with session_scope() as s:
            s.add(...)
            ...
    """
    factory = get_session_factory()
    session = factory()
    try:
        yield session
        session.commit()
    except Exception:
        session.rollback()
        raise
    finally:
        session.close()


def init_db() -> None:
    """创建所有表（首次启动时调用）。"""
    # 必须在 import models 之后才能 Base.metadata 看到表
    from . import models  # noqa: F401

    Base.metadata.create_all(bind=get_engine())


def is_db_ready() -> bool:
    """快速探测：所有核心表是否已建出来。"""
    try:
        from .models import Agent, Skill, Session as SessionRow, Message

        with session_scope() as s:
            s.query(Agent).count()
            s.query(Skill).count()
            s.query(SessionRow).count()
            s.query(Message).count()
        return True
    except Exception:
        return False
