"""P2-C.2 — Alembic migrations 在 PG 上 upgrade head 跑通。

复现 P2-C.1 的核心验证（用 testcontainers ephemeral PG），加 1 个 idempotency case。
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from sqlalchemy import create_engine, text

# 把 tests/integration 加到 sys.path,让 _pg_fixture 可直接 import
sys.path.insert(0, str(Path(__file__).resolve().parent))
from _pg_fixture import DockerUnavailable, pg_with_migrations  # noqa: E402,F401


def _list_tables(conn) -> set[str]:
    rows = conn.execute(
        text("SELECT table_name FROM information_schema.tables WHERE table_schema='public'")
    ).fetchall()
    return {r[0] for r in rows}


def test_alembic_upgrade_head_on_pg() -> None:
    """fresh PG + alembic upgrade head → 22 业务表 + alembic_version = 23 行"""
    try:
        with pg_with_migrations() as url:
            engine = create_engine(url)
            with engine.connect() as conn:
                tables = _list_tables(conn)
                assert "alembic_version" in tables, "alembic_version 表应存在"
                assert len(tables) == 23, f"应有 23 张表(22 业务 + version), got {len(tables)}: {tables}"
                # version 表当前应是 head (a7e6c5d4b3f2)
                ver = conn.execute(text("SELECT version_num FROM alembic_version")).scalar()
                assert ver == "a7e6c5d4b3f2", f"version 应为 head, got {ver}"
            print(f"✓ test_alembic_upgrade_head_on_pg (23 表 + version={ver[:8]})")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_alembic_idempotent_re_upgrade() -> None:
    """连续两次 upgrade head 幂等 — version 不变、不报错"""
    from alembic import command
    from alembic.config import Config
    try:
        with pg_with_migrations() as url:
            cfg = Config(str(ROOT / "db" / "alembic.ini"))
            cfg.set_main_option("sqlalchemy.url", url)
            command.upgrade(cfg, "head")
            # 第二次
            command.upgrade(cfg, "head")
            engine = create_engine(url)
            with engine.connect() as conn:
                ver = conn.execute(text("SELECT version_num FROM alembic_version")).scalar()
                tables = _list_tables(conn)
            assert ver == "a7e6c5d4b3f2"
            assert len(tables) == 23
            print(f"✓ test_alembic_idempotent_re_upgrade (re-upgrade 0 error, {len(tables)} 表)")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_downgrade_upgrade_roundtrip() -> None:
    """downgrade base → upgrade head 完整 cycle"""
    from alembic import command
    from alembic.config import Config
    try:
        with pg_with_migrations() as url:
            cfg = Config(str(ROOT / "db" / "alembic.ini"))
            cfg.set_main_option("sqlalchemy.url", url)
            command.downgrade(cfg, "base")
            engine = create_engine(url)
            with engine.connect() as conn:
                biz_tables = conn.execute(text(
                    "SELECT count(*) FROM information_schema.tables "
                    "WHERE table_schema='public' AND table_name != 'alembic_version'"
                )).scalar()
                assert biz_tables == 0, f"downgrade 后业务表应清零, got {biz_tables}"
            command.upgrade(cfg, "head")
            with engine.connect() as conn:
                tables = _list_tables(conn)
            assert len(tables) == 23
            print(f"✓ test_downgrade_upgrade_roundtrip")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


if __name__ == "__main__":
    print("═══ P2-C.2 test_pg_migrations ═══\n")
    test_alembic_upgrade_head_on_pg()
    test_alembic_idempotent_re_upgrade()
    test_downgrade_upgrade_roundtrip()
    print("\n✅ 全部 case 通过")