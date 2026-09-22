"""Diagnostic logging for PostgreSQL checkpoint I/O."""

from __future__ import annotations

import asyncio
import logging
import os
import time
from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from functools import wraps
from typing import Any, TypeVar

from langchain_core.runnables import RunnableConfig
from langgraph.checkpoint.base import BaseCheckpointSaver

logger = logging.getLogger("checkpoint_pg")

_inflight_pg_ops = 0
_inflight_lock = asyncio.Lock()

F = TypeVar("F", bound=Callable[..., Any])


def configure_checkpoint_pg_logging() -> None:
    """Align checkpoint_pg logger with GATEWAY_LOG_LEVEL."""
    level_name = os.environ.get("GATEWAY_LOG_LEVEL", "INFO").upper()
    level = getattr(logging, level_name, logging.INFO)
    logger.setLevel(level)


def _slow_ms() -> float:
    raw = os.environ.get("CHECKPOINT_PG_SLOW_MS", "2000").strip()
    try:
        return max(0.0, float(raw))
    except ValueError:
        return 2000.0


def _lock_wait_ms() -> float:
    raw = os.environ.get("CHECKPOINT_PG_LOCK_WAIT_MS", "100").strip()
    try:
        return max(0.0, float(raw))
    except ValueError:
        return 100.0


def _thread_id_from_config(config: RunnableConfig | None) -> str | None:
    if not config:
        return None
    configurable = config.get("configurable")
    if not isinstance(configurable, dict):
        return None
    thread_id = configurable.get("thread_id")
    return str(thread_id) if thread_id else None


def _approx_bytes(value: Any) -> int:
    if value is None:
        return 0
    if isinstance(value, (bytes, bytearray, memoryview)):
        return len(value)
    if isinstance(value, str):
        return len(value.encode("utf-8", errors="replace"))
    if isinstance(value, (list, tuple)):
        return sum(_approx_bytes(item) for item in value)
    if isinstance(value, dict):
        return sum(_approx_bytes(item) for item in value.values())
    return 0


def _rows_summary(rows: Any) -> dict[str, int]:
    if not rows:
        return {"row_count": 0, "approx_bytes": 0}
    row_count = len(rows)
    approx_bytes = 0
    for row in rows:
        if isinstance(row, dict):
            for key in ("blob", "checkpoint", "value"):
                if key in row:
                    approx_bytes += _approx_bytes(row[key])
        elif isinstance(row, (list, tuple)) and len(row) >= 3:
            approx_bytes += _approx_bytes(row[2])
    return {"row_count": row_count, "approx_bytes": approx_bytes}


@asynccontextmanager
async def timed_pg_op(
    op: str,
    *,
    thread_id: str | None = None,
    extra: dict[str, Any] | None = None,
) -> AsyncIterator[None]:
    """Log one PostgreSQL-related operation with duration and inflight count."""
    global _inflight_pg_ops
    slow_ms = _slow_ms()
    wait_start = time.monotonic()
    async with _inflight_lock:
        _inflight_pg_ops += 1
        inflight = _inflight_pg_ops
    waited_ms = (time.monotonic() - wait_start) * 1000.0
    if waited_ms >= _lock_wait_ms():
        logger.warning(
            "pg op queue delay op=%s thread_id=%s waited_ms=%.1f inflight=%s extra=%s",
            op,
            thread_id,
            waited_ms,
            inflight,
            extra or {},
        )
    start = time.monotonic()
    logger.info(
        "pg op start op=%s thread_id=%s inflight=%s extra=%s",
        op,
        thread_id,
        inflight,
        extra or {},
    )
    try:
        yield
    except Exception as exc:
        elapsed_ms = (time.monotonic() - start) * 1000.0
        logger.exception(
            "pg op error op=%s thread_id=%s elapsed_ms=%.1f inflight=%s "
            "exc_type=%s exc=%s extra=%s",
            op,
            thread_id,
            elapsed_ms,
            inflight,
            type(exc).__name__,
            exc,
            extra or {},
        )
        raise
    else:
        elapsed_ms = (time.monotonic() - start) * 1000.0
        is_slow = elapsed_ms >= slow_ms
        level = logging.WARNING if is_slow else logging.INFO
        message = "pg op slow done" if is_slow else "pg op done"
        logger.log(
            level,
            "%s op=%s thread_id=%s elapsed_ms=%.1f inflight=%s extra=%s",
            message,
            op,
            thread_id,
            elapsed_ms,
            inflight,
            extra or {},
        )
    finally:
        async with _inflight_lock:
            _inflight_pg_ops -= 1


class TimedAsyncLock:
    """Wrap asyncio.Lock and log long waits (possible PG contention)."""

    def __init__(self, lock: asyncio.Lock, *, name: str = "postgres_checkpointer") -> None:
        self._lock = lock
        self._name = name

    async def __aenter__(self) -> TimedAsyncLock:
        wait_start = time.monotonic()
        await self._lock.acquire()
        waited_ms = (time.monotonic() - wait_start) * 1000.0
        if waited_ms >= _lock_wait_ms():
            logger.warning(
                "pg lock acquired after wait lock=%s waited_ms=%.1f inflight_pg_ops=%s",
                self._name,
                waited_ms,
                _inflight_pg_ops,
            )
        return self

    async def __aexit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        self._lock.release()

    def locked(self) -> bool:
        return self._lock.locked()


def _wrap_async_method(
    checkpointer: BaseCheckpointSaver,
    method_name: str,
    op_name: str,
    *,
    build_extra: Callable[..., dict[str, Any]] | None = None,
) -> None:
    original = getattr(checkpointer, method_name)

    @wraps(original)
    async def logged(*args: Any, **kwargs: Any) -> Any:
        config = args[0] if args else kwargs.get("config")
        thread_id = _thread_id_from_config(config)
        extra = build_extra(*args, **kwargs) if build_extra else {}
        async with timed_pg_op(op_name, thread_id=thread_id, extra=extra or None):
            return await original(*args, **kwargs)

    setattr(checkpointer, method_name, logged)


def _wrap_alist(checkpointer: BaseCheckpointSaver) -> None:
    original = checkpointer.alist

    @wraps(original)
    async def logged_alist(
        config: RunnableConfig | None,
        *,
        filter: dict[str, Any] | None = None,
        before: RunnableConfig | None = None,
        limit: int | None = None,
    ) -> AsyncIterator[Any]:
        thread_id = _thread_id_from_config(config)
        async with timed_pg_op(
            "alist",
            thread_id=thread_id,
            extra={"limit": limit},
        ):
            async for item in original(
                config,
                filter=filter,
                before=before,
                limit=limit,
            ):
                yield item

    checkpointer.alist = logged_alist  # type: ignore[method-assign]


def _configurable(config: Any) -> dict[str, Any]:
    if not isinstance(config, dict):
        return {}
    configurable = config.get("configurable")
    return dict(configurable) if isinstance(configurable, dict) else {}


def build_aput_extra(
    config: Any,
    checkpoint: Any,
    metadata: Any | None = None,
) -> dict[str, Any]:
    if not isinstance(checkpoint, dict):
        checkpoint = {}
    channel_values = checkpoint.get("channel_values") or {}
    metadata_dict = metadata if isinstance(metadata, dict) else {}
    configurable = _configurable(config)
    return {
        "checkpoint_id": checkpoint.get("id"),
        "parent_checkpoint_id": configurable.get("checkpoint_id"),
        "channel_keys": list(channel_values.keys()) if isinstance(channel_values, dict) else [],
        "approx_checkpoint_bytes": _approx_bytes(checkpoint),
        "approx_channel_values_bytes": _approx_bytes(channel_values),
        "metadata_step": metadata_dict.get("step"),
        "metadata_source": metadata_dict.get("source"),
    }


def build_aput_writes_extra(
    config: Any,
    writes: Any,
    task_id: str,
    task_path: str = "",
) -> dict[str, Any]:
    write_items = list(writes or ())
    channels = [channel for channel, _value in write_items]
    bytes_by_channel: dict[str, int] = {}
    approx_writes_bytes = 0
    for channel, value in write_items:
        size = _approx_bytes(value)
        approx_writes_bytes += size
        channel_name = str(channel)
        bytes_by_channel[channel_name] = bytes_by_channel.get(channel_name, 0) + size
    configurable = _configurable(config)
    return {
        "checkpoint_id": configurable.get("checkpoint_id"),
        "write_count": len(write_items),
        "channels": channels,
        "approx_writes_bytes": approx_writes_bytes,
        "writes_bytes_by_channel": bytes_by_channel,
        "task_id": task_id,
        "task_path": task_path or None,
    }


def build_aget_tuple_extra(config: Any) -> dict[str, Any]:
    configurable = _configurable(config)
    return {
        "checkpoint_id": configurable.get("checkpoint_id"),
        "checkpoint_ns": configurable.get("checkpoint_ns"),
    }


def build_aget_delta_extra(channels: Any) -> dict[str, Any]:
    return {"channels": list(channels or [])}


def merge_pool_timing_extra(
    extra: dict[str, Any] | None,
    *,
    pool: object | None,
    pool_checkout_waited_ms: float,
) -> dict[str, Any]:
    payload = dict(extra or {})
    payload["pool_checkout_waited_ms"] = round(pool_checkout_waited_ms, 1)
    if pool is not None:
        stats = pool.get_stats()  # type: ignore[union-attr]
        payload["pool_size"] = stats.get("pool_size")
        payload["pool_available"] = stats.get("pool_available")
        payload["requests_waiting"] = stats.get("requests_waiting")
    return payload


def _aput_extra(*args: Any, **kwargs: Any) -> dict[str, Any]:
    config = args[0] if args else kwargs.get("config")
    checkpoint = args[1] if len(args) > 1 else kwargs.get("checkpoint", {})
    metadata = args[2] if len(args) > 2 else kwargs.get("metadata")
    return build_aput_extra(config, checkpoint, metadata)


def _aput_writes_extra(*args: Any, **kwargs: Any) -> dict[str, Any]:
    config = args[0] if args else kwargs.get("config")
    writes = args[1] if len(args) > 1 else kwargs.get("writes", ())
    task_id = args[2] if len(args) > 2 else kwargs.get("task_id", "")
    task_path = args[3] if len(args) > 3 else kwargs.get("task_path", "")
    return build_aput_writes_extra(config, writes, task_id, task_path)


def _wrap_adelete_thread(checkpointer: BaseCheckpointSaver) -> None:
    original = checkpointer.adelete_thread

    @wraps(original)
    async def logged(thread_id: str) -> None:
        async with timed_pg_op("adelete_thread", thread_id=thread_id):
            await original(thread_id)

    checkpointer.adelete_thread = logged  # type: ignore[method-assign]


def _wrap_aget_delta_channel_history(checkpointer: BaseCheckpointSaver) -> None:
    original = checkpointer.aget_delta_channel_history

    @wraps(original)
    async def logged(
        *,
        config: RunnableConfig,
        channels: Any,
    ) -> Any:
        thread_id = _thread_id_from_config(config)
        async with timed_pg_op(
            "aget_delta_channel_history",
            thread_id=thread_id,
            extra={"channels": list(channels)},
        ):
            return await original(config=config, channels=channels)

    checkpointer.aget_delta_channel_history = logged  # type: ignore[method-assign]


def wrap_postgres_checkpointer(checkpointer: BaseCheckpointSaver) -> BaseCheckpointSaver:
    """Instrument AsyncPostgresSaver in place for latency and contention logging."""
    from session_checkpointer import is_postgres_checkpointer

    if not is_postgres_checkpointer(checkpointer):
        return checkpointer
    if getattr(checkpointer, "_pg_logging_wrapped", False):
        return checkpointer

    raw_lock = getattr(checkpointer, "lock", None)
    if isinstance(raw_lock, asyncio.Lock):
        checkpointer.lock = TimedAsyncLock(raw_lock, name="postgres_checkpointer")  # type: ignore[method-assign]

    original_setup = checkpointer.setup

    @wraps(original_setup)
    async def logged_setup() -> None:
        async with timed_pg_op("setup"):
            await original_setup()

    checkpointer.setup = logged_setup  # type: ignore[method-assign]
    _wrap_async_method(checkpointer, "aget_tuple", "aget_tuple")
    _wrap_async_method(
        checkpointer,
        "aput",
        "aput",
        build_extra=_aput_extra,
    )
    _wrap_async_method(
        checkpointer,
        "aput_writes",
        "aput_writes",
        build_extra=_aput_writes_extra,
    )
    _wrap_adelete_thread(checkpointer)
    _wrap_aget_delta_channel_history(checkpointer)
    _wrap_alist(checkpointer)
    checkpointer._pg_logging_wrapped = True  # type: ignore[attr-defined]
    return checkpointer


def log_pg_query_result(
    op: str,
    *,
    thread_id: str | None = None,
    rows: Any = None,
    extra: dict[str, Any] | None = None,
) -> None:
    """Log row/blob size summary for raw SQL against checkpoint tables."""
    summary = _rows_summary(rows)
    payload = dict(extra or {})
    payload.update(summary)
    logger.info(
        "pg query result op=%s thread_id=%s %s",
        op,
        thread_id,
        payload,
    )
