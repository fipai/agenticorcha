"""PG testcontainers fixture — plain Python (无 pytest 依赖)。

提供 `pg_with_migrations()` context manager:
  1. 起 ephemeral PG 容器（postgres:16-alpine，~10s）
  2. 跑 alembic upgrade head
  3. yield DATABASE_URL (postgresql+psycopg://...)
  4. 容器自动 stop

无 docker daemon 时优雅 skip（raise _SkipDocker 让调用方捕获）。

设计：故意不复用 P2-C.1 的 pg-p2c 容器 — testcontainers 走 ephemeral 模式更可移植
（CI runner 无状态、并行 case 隔离），只多花 10s。
"""
from __future__ import annotations

import os
import sys
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator

# 让 tests/integration/ 能 import 项目根
ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))


class DockerUnavailable(RuntimeError):
    """Docker daemon 未跑 / testcontainers 不可用 → 跳过整个测试文件。"""


def _check_docker() -> None:
    try:
        from testcontainers.community.postgres import PostgresContainer
        # 仅 import 不实例化 — 实例化会立刻 pull image
        _ = PostgresContainer
    except ImportError as e:
        raise DockerUnavailable(f"testcontainers 未装: {e}") from e
    try:
        import docker
        client = docker.from_env()
        client.ping()
    except Exception as e:
        raise DockerUnavailable(f"docker daemon 不可用: {e}") from e


@contextmanager
def pg_with_migrations(image: str = "postgres:16-alpine") -> Iterator[str]:
    """起 PG + 跑 migrations + yield DATABASE_URL。

    Usage:
        with pg_with_migrations() as url:
            engine = create_engine(url)
            ...
    """
    _check_docker()
    from testcontainers.community.postgres import PostgresContainer
    from alembic import command
    from alembic.config import Config
    import db.database as _db

    with PostgresContainer(image) as pg:
        # testcontainers 默认返 postgresql+psycopg2:// — 改写为 psycopg3 driver
        # 与 requirements.txt 的 psycopg[binary]>=3.1.0 一致,避免 prod 用 psycopg3
        # 但 test 跑 psycopg2 的 schema 错位风险。
        raw_url = pg.get_connection_url()
        url = raw_url.replace("postgresql+psycopg2://", "postgresql+psycopg://")
        os.environ["DATABASE_URL"] = url
        # 清掉 db.database 的 module-global engine cache — 每个 test 独立连接
        _db._engine = None
        _db._SessionLocal = None
        cfg = Config(str(ROOT / "db" / "alembic.ini"))
        cfg.set_main_option("sqlalchemy.url", url)
        command.upgrade(cfg, "head")
        try:
            yield url
        finally:
            # 让下个 test 重新 init engine,避免前一个 container URL 残留在 cache
            _db._engine = None
            _db._SessionLocal = None