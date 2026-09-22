"""LangGraph checkpointer configuration for session persistence.

SQLite (default) is a first-class, long-lived backend for Phase 1 and private
deployments. Do not remove or replace this module when adding PostgreSQL in
Phase 2; add a separate factory branch and select via AGENT_CHECKPOINT_BACKEND.
See docs/project-roadmap.md section "会话 Checkpointer 演进策略".
"""

from __future__ import annotations

import logging
import os
import time
from collections.abc import AsyncIterator, Awaitable, Callable
from contextlib import asynccontextmanager
from dataclasses import dataclass
from copy import deepcopy
from pathlib import Path
from typing import Any, TypeVar
from urllib.parse import urlparse, urlunparse

from langgraph.checkpoint.base import BaseCheckpointSaver
from langgraph.checkpoint.postgres.base import BasePostgresSaver

from shared.checkpoint_pg_logging import (
    build_aget_delta_extra,
    build_aget_tuple_extra,
    build_aput_extra,
    build_aput_writes_extra,
    merge_pool_timing_extra,
    timed_pg_op,
    wrap_postgres_checkpointer,
)

logger = logging.getLogger("checkpoint_pg")

T = TypeVar("T")

PROJECT_ROOT = Path(__file__).resolve().parent
DEFAULT_CHECKPOINT_DIR = PROJECT_ROOT / "data"
DEFAULT_CHECKPOINT_PATH = DEFAULT_CHECKPOINT_DIR / "agent_checkpoints.db"
PARTNER_THREAD_PREFIX = "partner:"


def checkpoint_backend_from_env() -> str:
    """Return ``memory``, ``postgres``, or ``sqlite`` (default ``sqlite``)."""
    raw = os.environ.get("AGENT_CHECKPOINT_BACKEND", "sqlite").strip().lower()
    if raw in {"memory", "mem", "ram"}:
        return "memory"
    if raw in {"postgres", "postgresql", "pg"}:
        return "postgres"
    return "sqlite"


def resolve_checkpoint_db_path() -> Path:
    """Resolve SQLite file path from ``AGENT_CHECKPOINT_PATH`` or default under ``data/``."""
    raw = os.environ.get("AGENT_CHECKPOINT_PATH", "").strip()
    path = Path(raw) if raw else DEFAULT_CHECKPOINT_PATH
    if not path.is_absolute():
        path = PROJECT_ROOT / path
    return path


def resolve_checkpoint_postgres_url() -> str:
    """Resolve PostgreSQL URL from ``AGENT_CHECKPOINT_POSTGRES_URL``."""
    raw = os.environ.get("AGENT_CHECKPOINT_POSTGRES_URL", "").strip()
    if not raw:
        msg = (
            "AGENT_CHECKPOINT_POSTGRES_URL is required when "
            "AGENT_CHECKPOINT_BACKEND=postgres"
        )
        raise ValueError(msg)
    return raw


def postgres_uses_connection_pool() -> bool:
    """Return whether PostgreSQL checkpoint I/O uses a connection pool."""
    raw = os.environ.get("AGENT_CHECKPOINT_POSTGRES_POOL", "1").strip().lower()
    return raw not in {"0", "false", "no", "off"}


def _env_positive_int(name: str, default: int) -> int:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError:
        return default
    return value if value > 0 else default


def resolve_postgres_pool_min_size() -> int:
    return _env_positive_int("AGENT_CHECKPOINT_POSTGRES_POOL_MIN", 2)


def resolve_postgres_pool_max_size() -> int:
    return _env_positive_int("AGENT_CHECKPOINT_POSTGRES_POOL_MAX", 20)


def _log_pool_checkout(pool: object, *, waited_ms: float, phase: str) -> None:
    stats = pool.get_stats()  # type: ignore[union-attr]
    logger.info(
        "pg pool %s waited_ms=%.1f pool_size=%s pool_available=%s requests_waiting=%s",
        phase,
        waited_ms,
        stats.get("pool_size"),
        stats.get("pool_available"),
        stats.get("requests_waiting"),
    )


class PooledPostgresCheckpointer(BasePostgresSaver):
    """Checkpointer that borrows one pool connection per checkpoint read/write."""

    def __init__(self, pool: object) -> None:
        super().__init__()
        self._pool = pool
        self.supports_pipeline = False

    @asynccontextmanager
    async def _borrow_saver(
        self,
        *,
        op: str,
        thread_id: str | None = None,
        extra: dict[str, Any] | None = None,
    ) -> AsyncIterator[Any]:
        from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver

        wait_start = time.monotonic()
        async with self._pool.connection() as conn:  # type: ignore[union-attr]
            waited_ms = (time.monotonic() - wait_start) * 1000.0
            _log_pool_checkout(self._pool, waited_ms=waited_ms, phase=f"checkout:{op}")
            op_extra = merge_pool_timing_extra(
                extra,
                pool=self._pool,
                pool_checkout_waited_ms=waited_ms,
            )
            async with timed_pg_op(op, thread_id=thread_id, extra=op_extra):
                yield AsyncPostgresSaver(conn=conn)

    async def _run(
        self,
        op: str,
        factory: Callable[[Any], Awaitable[T]],
        *,
        thread_id: str | None = None,
        extra: dict[str, Any] | None = None,
    ) -> T:
        async with self._borrow_saver(op=op, thread_id=thread_id, extra=extra) as saver:
            return await factory(saver)

    async def setup(self) -> None:
        async def _setup(saver: Any) -> None:
            await saver.setup()

        await self._run("setup", _setup)

    async def aget_tuple(self, config: Any) -> Any:
        thread_id = config.get("configurable", {}).get("thread_id")
        return await self._run(
            "aget_tuple",
            lambda saver: saver.aget_tuple(config),
            thread_id=thread_id,
            extra=build_aget_tuple_extra(config),
        )

    async def aput(
        self,
        config: Any,
        checkpoint: Any,
        metadata: Any,
        new_versions: Any,
    ) -> Any:
        thread_id = config.get("configurable", {}).get("thread_id")
        return await self._run(
            "aput",
            lambda saver: saver.aput(config, checkpoint, metadata, new_versions),
            thread_id=thread_id,
            extra=build_aput_extra(config, checkpoint, metadata),
        )

    async def aput_writes(
        self,
        config: Any,
        writes: Any,
        task_id: str,
        task_path: str = "",
    ) -> None:
        thread_id = config.get("configurable", {}).get("thread_id")
        await self._run(
            "aput_writes",
            lambda saver: saver.aput_writes(config, writes, task_id, task_path),
            thread_id=thread_id,
            extra=build_aput_writes_extra(config, writes, task_id, task_path),
        )

    async def adelete_thread(self, thread_id: str) -> None:
        await self._run(
            "adelete_thread",
            lambda saver: saver.adelete_thread(thread_id),
            thread_id=thread_id,
        )

    async def aget_delta_channel_history(
        self,
        *,
        config: Any,
        channels: Any,
    ) -> Any:
        thread_id = config.get("configurable", {}).get("thread_id")
        return await self._run(
            "aget_delta_channel_history",
            lambda saver: saver.aget_delta_channel_history(
                config=config,
                channels=channels,
            ),
            thread_id=thread_id,
            extra=build_aget_delta_extra(channels),
        )

    async def alist(
        self,
        config: Any,
        *,
        filter: dict[str, Any] | None = None,
        before: Any = None,
        limit: int | None = None,
    ) -> AsyncIterator[Any]:
        thread_id = (
            config.get("configurable", {}).get("thread_id") if isinstance(config, dict) else None
        )
        async with self._borrow_saver(
            op="alist",
            thread_id=thread_id,
            extra={"limit": limit},
        ) as saver:
            async for item in saver.alist(
                config,
                filter=filter,
                before=before,
                limit=limit,
            ):
                yield item


@asynccontextmanager
async def borrow_postgres_connection(
    checkpointer: BaseCheckpointSaver,
) -> AsyncIterator[Any]:
    """Borrow one PostgreSQL connection for raw SQL against checkpoint tables."""
    from langgraph.checkpoint.postgres import _ainternal

    if isinstance(checkpointer, PooledPostgresCheckpointer):
        wait_start = time.monotonic()
        async with checkpointer._pool.connection() as conn:  # type: ignore[union-attr]
            waited_ms = (time.monotonic() - wait_start) * 1000.0
            _log_pool_checkout(checkpointer._pool, waited_ms=waited_ms, phase="checkout:sql")
            yield conn
        return

    conn = getattr(checkpointer, "conn", None)
    lock = getattr(checkpointer, "lock", None)
    if conn is None:
        msg = "postgres checkpointer connection is unavailable"
        raise TypeError(msg)
    if lock is None:
        async with _ainternal.get_connection(conn) as db:
            yield db
    else:
        async with lock:
            async with _ainternal.get_connection(conn) as db:
                yield db


@dataclass
class PostgresCheckpointPool:
    """Shared PostgreSQL pool; connections are borrowed per checkpoint operation."""

    conn_string: str
    min_size: int
    max_size: int
    _pool: object
    checkpointer: PooledPostgresCheckpointer

    @classmethod
    @asynccontextmanager
    async def open(cls) -> AsyncIterator[PostgresCheckpointPool]:
        """Open a connection pool and run checkpoint schema setup once."""
        from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
        from psycopg.rows import dict_row
        from psycopg_pool import AsyncConnectionPool

        conn_string = resolve_checkpoint_postgres_url()
        min_size = resolve_postgres_pool_min_size()
        max_size = resolve_postgres_pool_max_size()
        if max_size < min_size:
            max_size = min_size
        masked_url = mask_checkpoint_postgres_url(conn_string)
        logger.info(
            "postgres checkpoint pool opening url=%s min_size=%s max_size=%s",
            masked_url,
            min_size,
            max_size,
        )
        pool = AsyncConnectionPool(
            conn_string,
            min_size=min_size,
            max_size=max_size,
            kwargs={
                "autocommit": True,
                "prepare_threshold": 0,
                "row_factory": dict_row,
            },
            open=False,
        )
        await pool.open()
        checkpointer = PooledPostgresCheckpointer(pool)
        async with timed_pg_op("pool_setup"):
            await checkpointer.setup()
        instance = cls(
            conn_string=conn_string,
            min_size=min_size,
            max_size=max_size,
            _pool=pool,
            checkpointer=checkpointer,
        )
        try:
            logger.info(
                "postgres checkpoint pool ready url=%s min_size=%s max_size=%s",
                masked_url,
                min_size,
                max_size,
            )
            yield instance
        finally:
            await pool.close()
            logger.info("postgres checkpoint pool closed url=%s", masked_url)


def mask_checkpoint_postgres_url(url: str) -> str:
    """Return a log-safe PostgreSQL URL with the password redacted."""
    try:
        parsed = urlparse(url)
        if not parsed.password:
            return url
        host = parsed.hostname or ""
        port = f":{parsed.port}" if parsed.port else ""
        user = parsed.username or ""
        auth = f"{user}:***@" if user else ":***@"
        netloc = f"{auth}{host}{port}"
        return urlunparse(parsed._replace(netloc=netloc))
    except Exception:
        return "<invalid-postgres-url>"


@asynccontextmanager
async def open_checkpointer() -> AsyncIterator[BaseCheckpointSaver]:
    """Open the configured checkpointer (memory, SQLite file, or PostgreSQL)."""
    backend = checkpoint_backend_from_env()
    if backend == "memory":
        from langgraph.checkpoint.memory import MemorySaver

        yield MemorySaver()
        return

    if backend == "postgres":
        if postgres_uses_connection_pool():
            msg = (
                "open_checkpointer() does not open a pooled postgres checkpointer; "
                "use PostgresCheckpointPool.open() for production gateways"
            )
            raise RuntimeError(msg)

        from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver

        conn_string = resolve_checkpoint_postgres_url()
        masked_url = mask_checkpoint_postgres_url(conn_string)
        logger.info("postgres checkpointer connecting url=%s", masked_url)
        async with AsyncPostgresSaver.from_conn_string(conn_string) as checkpointer:
            async with timed_pg_op("open_setup"):
                await checkpointer.setup()
            logger.info("postgres checkpointer ready url=%s", masked_url)
            yield wrap_postgres_checkpointer(checkpointer)
        logger.info("postgres checkpointer closed url=%s", masked_url)
        return

    from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

    db_path = resolve_checkpoint_db_path()
    db_path.parent.mkdir(parents=True, exist_ok=True)
    async with AsyncSqliteSaver.from_conn_string(str(db_path)) as checkpointer:
        await checkpointer.setup()
        yield checkpointer


def is_memory_checkpointer(checkpointer: BaseCheckpointSaver) -> bool:
    """Return whether *checkpointer* is an in-memory saver (tests / debug)."""
    from langgraph.checkpoint.memory import InMemorySaver

    return isinstance(checkpointer, InMemorySaver)


def is_postgres_checkpointer(checkpointer: BaseCheckpointSaver) -> bool:
    """Return whether *checkpointer* is a PostgreSQL saver."""
    from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver

    if isinstance(checkpointer, (AsyncPostgresSaver, PooledPostgresCheckpointer)):
        return True
    return False


def is_pooled_postgres_checkpointer(checkpointer: BaseCheckpointSaver) -> bool:
    """Return whether *checkpointer* borrows connections per checkpoint operation."""
    return isinstance(checkpointer, PooledPostgresCheckpointer)


def is_sqlite_checkpointer(checkpointer: BaseCheckpointSaver) -> bool:
    """Return whether *checkpointer* is a SQLite saver."""
    from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

    return isinstance(checkpointer, AsyncSqliteSaver)


def format_chat_thread_id(
    user_id: str,
    session_id: str,
    *,
    checkpointer: BaseCheckpointSaver | None = None,
) -> str:
    """Return the checkpoint thread id for one chat session."""
    del checkpointer  # uniform format across SQLite and PostgreSQL
    return f"{user_id}:{session_id}"


def thread_id_pattern_for_user(
    user_id: str,
    checkpointer: BaseCheckpointSaver | None = None,
) -> str:
    """Return the SQL ``LIKE`` pattern for listing one user's chat threads."""
    del checkpointer
    return f"{user_id}:%"


async def duplicate_thread_checkpoints(
    checkpointer: BaseCheckpointSaver,
    source_thread_id: str,
    target_thread_id: str,
) -> None:
    """Copy all checkpoints and writes from one thread to another."""
    if source_thread_id == target_thread_id:
        msg = "source and target thread ids must differ"
        raise ValueError(msg)
    if is_memory_checkpointer(checkpointer):
        _duplicate_in_memory_thread(checkpointer, source_thread_id, target_thread_id)
        return
    if is_postgres_checkpointer(checkpointer):
        await _duplicate_postgres_thread(checkpointer, source_thread_id, target_thread_id)
        return
    if is_sqlite_checkpointer(checkpointer):
        await _duplicate_sqlite_thread(checkpointer, source_thread_id, target_thread_id)
        return
    msg = f"unsupported checkpointer type: {type(checkpointer).__name__}"
    raise TypeError(msg)


def _duplicate_in_memory_thread(
    checkpointer: BaseCheckpointSaver,
    source_thread_id: str,
    target_thread_id: str,
) -> None:
    storage = getattr(checkpointer, "storage", None)
    writes = getattr(checkpointer, "writes", None)
    blobs = getattr(checkpointer, "blobs", None)
    if storage is None or writes is None or blobs is None:
        msg = "unsupported in-memory checkpointer layout"
        raise TypeError(msg)
    if source_thread_id not in storage:
        msg = "source session not found or empty"
        raise ValueError(msg)
    storage[target_thread_id] = deepcopy(storage[source_thread_id])
    for key, value in list(writes.items()):
        thread_id, checkpoint_ns, checkpoint_id = key
        if thread_id != source_thread_id:
            continue
        writes[(target_thread_id, checkpoint_ns, checkpoint_id)] = deepcopy(value)
    for key, value in list(blobs.items()):
        thread_id, checkpoint_ns, channel, version = key
        if thread_id != source_thread_id:
            continue
        blobs[(target_thread_id, checkpoint_ns, channel, version)] = deepcopy(value)


async def _duplicate_postgres_thread(
    checkpointer: BaseCheckpointSaver,
    source_thread_id: str,
    target_thread_id: str,
) -> None:
    async with timed_pg_op(
        "duplicate_thread",
        thread_id=target_thread_id,
        extra={"source_thread_id": source_thread_id},
    ):
        async with borrow_postgres_connection(checkpointer) as db:
            await _duplicate_postgres_thread_body(
                db,
                source_thread_id,
                target_thread_id,
            )


async def _duplicate_postgres_thread_body(
    db: object,
    source_thread_id: str,
    target_thread_id: str,
) -> None:
    async with db.cursor() as cur:  # type: ignore[union-attr]
        await cur.execute(
            "SELECT COUNT(*) AS count FROM checkpoints WHERE thread_id = %s",
            (source_thread_id,),
        )
        row = await cur.fetchone()
        if not row:
            msg = "source session not found or empty"
            raise ValueError(msg)
        count = int(row["count"]) if isinstance(row, dict) else int(row[0])
        if count == 0:
            msg = "source session not found or empty"
            raise ValueError(msg)

        await cur.execute(
            "DELETE FROM checkpoint_blobs WHERE thread_id = %s",
            (target_thread_id,),
        )
        await cur.execute(
            "DELETE FROM checkpoint_writes WHERE thread_id = %s",
            (target_thread_id,),
        )
        await cur.execute(
            "DELETE FROM checkpoints WHERE thread_id = %s",
            (target_thread_id,),
        )
        await cur.execute(
            """
            INSERT INTO checkpoints (
                thread_id, checkpoint_ns, checkpoint_id, parent_checkpoint_id,
                type, checkpoint, metadata
            )
            SELECT %s, checkpoint_ns, checkpoint_id, parent_checkpoint_id,
                   type, checkpoint, metadata
            FROM checkpoints
            WHERE thread_id = %s
            ON CONFLICT (thread_id, checkpoint_ns, checkpoint_id) DO UPDATE SET
                parent_checkpoint_id = EXCLUDED.parent_checkpoint_id,
                type = EXCLUDED.type,
                checkpoint = EXCLUDED.checkpoint,
                metadata = EXCLUDED.metadata
            """,
            (target_thread_id, source_thread_id),
        )
        await cur.execute(
            """
            INSERT INTO checkpoint_writes (
                thread_id, checkpoint_ns, checkpoint_id, task_id, idx,
                channel, type, blob, task_path
            )
            SELECT %s, checkpoint_ns, checkpoint_id, task_id, idx,
                   channel, type, blob, task_path
            FROM checkpoint_writes
            WHERE thread_id = %s
            ON CONFLICT (
                thread_id, checkpoint_ns, checkpoint_id, task_id, idx
            ) DO UPDATE SET
                channel = EXCLUDED.channel,
                type = EXCLUDED.type,
                blob = EXCLUDED.blob,
                task_path = EXCLUDED.task_path
            """,
            (target_thread_id, source_thread_id),
        )
        await cur.execute(
            """
            INSERT INTO checkpoint_blobs (
                thread_id, checkpoint_ns, channel, version, type, blob
            )
            SELECT %s, checkpoint_ns, channel, version, type, blob
            FROM checkpoint_blobs
            WHERE thread_id = %s
            ON CONFLICT (thread_id, checkpoint_ns, channel, version) DO UPDATE SET
                type = EXCLUDED.type,
                blob = EXCLUDED.blob
            """,
            (target_thread_id, source_thread_id),
        )
        logger.info(
            "postgres duplicate_thread copied checkpoints=%s "
            "source_thread_id=%s target_thread_id=%s",
            count,
            source_thread_id,
            target_thread_id,
        )


async def _duplicate_sqlite_thread(
    checkpointer: BaseCheckpointSaver,
    source_thread_id: str,
    target_thread_id: str,
) -> None:
    conn = getattr(checkpointer, "conn", None)
    lock = getattr(checkpointer, "lock", None)
    if conn is None:
        msg = "sqlite checkpointer connection is unavailable"
        raise TypeError(msg)

    async def _run_copy() -> None:
        async with conn.execute(
            "SELECT COUNT(*) FROM checkpoints WHERE thread_id = ?",
            (source_thread_id,),
        ) as cursor:
            row = await cursor.fetchone()
            if not row or int(row[0]) == 0:
                msg = "source session not found or empty"
                raise ValueError(msg)

        await conn.execute(
            "DELETE FROM checkpoints WHERE thread_id = ?",
            (target_thread_id,),
        )
        await conn.execute(
            "DELETE FROM writes WHERE thread_id = ?",
            (target_thread_id,),
        )
        await conn.execute(
            """
            INSERT OR REPLACE INTO checkpoints (
                thread_id, checkpoint_ns, checkpoint_id, parent_checkpoint_id,
                type, checkpoint, metadata
            )
            SELECT ?, checkpoint_ns, checkpoint_id, parent_checkpoint_id,
                   type, checkpoint, metadata
            FROM checkpoints
            WHERE thread_id = ?
            """,
            (target_thread_id, source_thread_id),
        )
        await conn.execute(
            """
            INSERT OR REPLACE INTO writes (
                thread_id, checkpoint_ns, checkpoint_id, task_id, idx,
                channel, type, value
            )
            SELECT ?, checkpoint_ns, checkpoint_id, task_id, idx,
                   channel, type, value
            FROM writes
            WHERE thread_id = ?
            """,
            (target_thread_id, source_thread_id),
        )
        await conn.commit()

    if lock is not None:
        async with lock:
            await _run_copy()
    else:
        await _run_copy()
