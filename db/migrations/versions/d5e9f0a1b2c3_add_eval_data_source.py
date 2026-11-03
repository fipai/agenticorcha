"""mark seeded demo eval runs with data_source

seed.py 灌的 2 条 eval run（id 1 / id 2）是编出来的历史基线：dataset_size=50
却只挂了 3 条 eval_result，通过率 84% / 68% 是写死的常量。它们跟用户真实
跑出来的评测混在同一个列表里，界面上分不出哪个是演示数据、哪个是真实效果。

这列把它们标成 DEMO，由 API 层透出给前端打「演示数据」标记。

⚠️ 不可逆点：downgrade 只能删列，不能还原标记。执行前必须备份 dev.db。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "d5e9f0a1b2c3"
down_revision: Union[str, Sequence[str], None] = "c4d8e9f1a2b3"
branch_labels = None
depends_on = None


# seed.py 里 EvalRun(id=1) / EvalRun(id=2) —— 写死 id 而不是按时间区间推断
_DEMO_EVAL_RUN_IDS = (1, 2)


def upgrade() -> None:
    with op.batch_alter_table("eval_runs", schema=None) as batch_op:
        batch_op.add_column(
            sa.Column(
                "data_source",
                sa.String(length=16),
                nullable=False,
                server_default="REAL",
            )
        )

    op.execute(
        sa.text("UPDATE eval_runs SET data_source = 'DEMO' WHERE id IN :ids").bindparams(
            sa.bindparam("ids", value=list(_DEMO_EVAL_RUN_IDS), expanding=True)
        )
    )


def downgrade() -> None:
    with op.batch_alter_table("eval_runs", schema=None) as batch_op:
        batch_op.drop_column("data_source")
