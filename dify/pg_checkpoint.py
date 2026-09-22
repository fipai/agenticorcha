"""LangGraph PostgreSQL checkpointer（连接池，避免单连接并发夯死）。"""

from __future__ import annotations

import logging
import os

from langgraph.checkpoint.base import BaseCheckpointSaver
from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver

logger = logging.getLogger(__name__)


class PGCheckPoint:
    """建立 PG 连接池并初始化 checkpointer。

    注意：AsyncPostgresSaver 不能共用一条 AsyncConnection 做并发读写，
    否则 aget_state / aupdate_state 会互相堵死（表现为请求夯住、无日志）。
    """

    _checkpointer: BaseCheckpointSaver | None = None
    _pool: object | None = None

    @classmethod
    async def init_checkpointer(cls) -> BaseCheckpointSaver:
        if cls._checkpointer is not None:
            return cls._checkpointer

        uri = os.getenv("PG_CHECKPOINT_URI", "").strip()
        if uri:
            from psycopg_pool import AsyncConnectionPool

            # open=False：先建池再显式 open，避免构造时隐式连库难排查
            pool = AsyncConnectionPool(
                conninfo=uri,
                min_size=1,
                max_size=10,
                kwargs={"autocommit": True, "prepare_threshold": 0},
                open=False,
            )
            await pool.open()
            checkpointer = AsyncPostgresSaver(pool)
            await checkpointer.setup()
            cls._pool = pool
            cls._checkpointer = checkpointer
            logger.info("PostgreSQL checkpointer 初始化完成 (AsyncConnectionPool)")
            return checkpointer

        logger.warning(
            "PG_CHECKPOINT_URI not configured; LangGraph session history uses MemorySaver"
        )
        from langgraph.checkpoint.memory import MemorySaver

        cls._checkpointer = MemorySaver()
        cls._pool = None
        return cls._checkpointer

    @classmethod
    def get_checkpointer(cls) -> BaseCheckpointSaver | None:
        return cls._checkpointer

    @classmethod
    async def close_checkpointer(cls) -> None:
        if cls._checkpointer is None:
            return
        cls._checkpointer = None
        pool = cls._pool
        cls._pool = None
        if pool is not None:
            close = getattr(pool, "close", None)
            if close is not None:
                await close()
        logger.info("PostgreSQL checkpointer 已关闭")
