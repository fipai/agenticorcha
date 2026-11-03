"""mark seeded demo rows with data_source so the UI can label them

生产库里 agents/skills/resources/tasks/notifications/triggers/artifacts 的全部行、
sessions 里的 sess-0001..sess-0005 都是 seed 灌进来的演示数据。
这些行以前和用户真实资产混在一起展示，界面无法区分，演示数据被当成
真实战绩。这列给每行打上 REAL / DEMO 标记，由 API 层透出给前端。

id 清单来自上线前的生产库核对（agents 1-8 / skills 1-8 / resources 1-9 /
tasks 1-6 / notifications 1-4 / triggers 1-7 / artifacts 1-5 /
sessions sess-0001..0005），
写死在这里而不是用 created_at 区间推断 —— seed 的时间戳在每次重建时都会变。

sessions 里另外 14 条（UUID 命名 / e2e-test / ecs-test-001 / mock-* /
perf-test* / t1 / t2 / test-conv-1）不是 seed 灌的，但同样是历次 e2e、
性能测试和人工 smoke test 留下的垃圾 —— user_id 全为 NULL，标题是
「hi」「用一句话介绍你自己」「性能测试」这类。留着 REAL 标记会让测试
垃圾以「真实用户会话」的姿态出现在界面上，所以一并归到 DEMO：
标标记不删数据，误判了也能改回来。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "c4d8e9f1a2b3"
down_revision: Union[str, Sequence[str], None] = "a7e6c5d4b3f2"
branch_labels = None
depends_on = None


_TABLES = (
    "agents",
    "skills",
    "resources",
    "tasks",
    "sessions",
    "notifications",
    "triggers",
    "artifacts",
)

# table -> demo row ids（生产库核对结果，见模块 docstring）
_DEMO_IDS: dict[str, tuple[int, ...]] = {
    "agents": (1, 2, 3, 4, 5, 6, 7, 8),
    "skills": (1, 2, 3, 4, 5, 6, 7, 8),
    "resources": (1, 2, 3, 4, 5, 6, 7, 8, 9),
    "tasks": (1, 2, 3, 4, 5, 6),
    "notifications": (1, 2, 3, 4),
    "triggers": (1, 2, 3, 4, 5, 6, 7),
    "artifacts": (1, 2, 3, 4, 5),
}
# sessions 用字符串主键
# 前 5 条是 seed 灌的；后面 14 条是历次 e2e / 性能测试 / 人工 smoke test 的残留
# （user_id 全为 NULL），同样不是用户资产，一起标 DEMO。
_DEMO_SESSION_IDS = (
    "sess-0001", "sess-0002", "sess-0003", "sess-0004", "sess-0005",
    "364bc2dd-bff2-4889-83ac-7a02458c8ea9",
    "86deeda0-735f-41a6-a103-5b8606cab5cf",
    "94aa3015-6cf9-4b26-bbda-4759fb6e4cbc",
    "e2e-test",
    "ecs-test-001",
    "f0010380-9972-4245-a0a4-de88b245cb74",
    "mock-1790215133137",
    "perf-test",
    "perf-test-1789087233833250773",
    "perf-test-1789087241305972320",
    "perf-test-1789087244706998585",
    "t1",
    "t2",
    "test-conv-1",
)


def upgrade() -> None:
    for table in _TABLES:
        with op.batch_alter_table(table, schema=None) as batch_op:
            batch_op.add_column(
                sa.Column(
                    "data_source",
                    sa.String(length=16),
                    nullable=False,
                    server_default="REAL",
                )
            )

    for table, ids in _DEMO_IDS.items():
        if not ids:
            continue
        op.execute(
            sa.text(f"UPDATE {table} SET data_source = 'DEMO' WHERE id IN :ids").bindparams(
                sa.bindparam("ids", value=list(ids), expanding=True)
            )
        )

    op.execute(
        sa.text("UPDATE sessions SET data_source = 'DEMO' WHERE id IN :ids").bindparams(
            sa.bindparam("ids", value=list(_DEMO_SESSION_IDS), expanding=True)
        )
    )


def downgrade() -> None:
    for table in _TABLES:
        with op.batch_alter_table(table, schema=None) as batch_op:
            batch_op.drop_column("data_source")
