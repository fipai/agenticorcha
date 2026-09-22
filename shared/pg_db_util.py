"""PostgreSQL utility for conversation route persistence."""

from __future__ import annotations

import json
import logging
import os
from datetime import datetime
from typing import Any

import asyncpg

logger = logging.getLogger(__name__)

_ROUTE_TABLE = "query_route_log"


class PgDbUtil:
    """Async PostgreSQL helper for query route log read/write."""

    _host = ""
    _port = 5432
    _user = ""
    _password = ""
    _database = ""
    _config_ready = False
    _pool: asyncpg.Pool | None = None

    @classmethod
    def initialize(cls) -> None:
        """Load PG connection config from environment (sync, no network I/O)."""
        pg_url = os.getenv("PG_URL", "").strip()
        cls._user = os.getenv("PG_USER", "").strip()
        cls._password = os.getenv("PG_PWD", "")
        cls._database = os.getenv("PG_DB", "").strip()

        if not pg_url or not cls._user or not cls._database:
            cls._config_ready = False
            logger.warning(
                "PG config incomplete (PG_URL/PG_USER/PG_DB); route persistence disabled"
            )
            return

        cls._host, cls._port = cls._parse_pg_url(pg_url)
        cls._config_ready = True
        logger.info(
            "PostgreSQL config loaded: host=%s port=%d db=%s",
            cls._host,
            cls._port,
            cls._database,
        )

    @classmethod
    async def ensure_pool(cls) -> None:
        """Create the connection pool if config is ready and pool is absent."""
        if cls._pool is not None:
            return
        if not cls._config_ready:
            cls.initialize()
        if not cls._config_ready:
            return

        try:
            cls._pool = await asyncpg.create_pool(
                host=cls._host,
                port=cls._port,
                user=cls._user,
                password=cls._password,
                database=cls._database,
                min_size=1,
                max_size=5,
            )
            logger.info(
                "PostgreSQL pool ready: host=%s port=%d db=%s",
                cls._host,
                cls._port,
                cls._database,
            )
        except Exception:
            logger.exception("PostgreSQL pool creation failed")
            cls._pool = None

    @classmethod
    async def close(cls) -> None:
        if cls._pool is not None:
            await cls._pool.close()
            cls._pool = None
            logger.info("PostgreSQL pool closed")

    @classmethod
    async def get_latest_route(cls, conversation_id: str) -> dict[str, Any] | None:
        """Return the latest route record for conversation_id, or None if not found."""
        if not cls._config_ready:
            cls.initialize()
        await cls.ensure_pool()
        if cls._pool is None:
            return None

        sql = f"""
            SELECT id, conversation_id, query, route_tag, his_query_route_info, add_datetime
            FROM {_ROUTE_TABLE}
            WHERE conversation_id = $1
            ORDER BY add_datetime DESC
            LIMIT 1
        """
        try:
            async with cls._pool.acquire() as conn:
                row = await conn.fetchrow(sql, conversation_id)
            if row is None:
                return None
            record = dict(row)
            raw_his = record.get("his_query_route_info")
            if isinstance(raw_his, str):
                record["his_query_route_info"] = json.loads(raw_his)
            return record
        except Exception:
            logger.exception(
                "Failed to read route from pg for conversation_id=%s",
                conversation_id,
            )
            return None

    @classmethod
    async def save_route(
        cls,
        conversation_id: str,
        query: str,
        route_tag: str,
        his_query_route_info: dict[str, Any] | None = None,
    ) -> None:
        """Persist a route decision; errors are logged and do not propagate."""
        if not cls._config_ready:
            cls.initialize()
        await cls.ensure_pool()
        if cls._pool is None:
            logger.warning("Skip saving route: PostgreSQL pool is not available")
            return

        his_info = his_query_route_info if his_query_route_info is not None else {}
        add_datetime = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        sql = f"""
            INSERT INTO {_ROUTE_TABLE}
                (conversation_id, query, route_tag, his_query_route_info, add_datetime)
            VALUES ($1, $2, $3, $4::json, $5)
        """
        try:
            async with cls._pool.acquire() as conn:
                await conn.execute(
                    sql,
                    conversation_id,
                    query,
                    route_tag,
                    json.dumps(his_info, ensure_ascii=False),
                    add_datetime,
                )
        except Exception:
            logger.exception(
                "Failed to save route to pg for conversation_id=%s route_tag=%s",
                conversation_id,
                route_tag,
            )

    @staticmethod
    def _parse_pg_url(pg_url: str) -> tuple[str, int]:
        if ":" in pg_url:
            host, port_str = pg_url.rsplit(":", 1)
            try:
                return host.strip(), int(port_str.strip())
            except ValueError:
                logger.warning("Invalid PG_URL port %r, fallback to 5432", port_str)
        return pg_url.strip(), 5432
