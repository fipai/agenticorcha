"""allow token_usage split columns to be NULL

direct_llm 的 token 计数帧只带总量（``{"<模型名>": <总token数>}``），
prompt / completion / cache 的拆分拿不到。这四列原先是 NOT NULL，
上报端只能写 0 —— 而 0 会被渲染成「没消耗 prompt token」这种不存在的结论，
和「数据源没接上」完全不是一回事。

改成可空：拿不到就留 NULL，Console 的 Token 页据此显示「未接入」。

SQLite 不支持 ALTER COLUMN，走 batch 模式重建表（数据保留）。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "f1a2b3c4d5e6"
down_revision: Union[str, Sequence[str], None] = "e6a1b2c3d4f5"
branch_labels = None
depends_on = None


# 可以是 NULL 的拆分列 —— 拿不到就留空，不写 0
_NULLABLE_SPLIT_COLUMNS = (
    "prompt_tokens",
    "completion_tokens",
    "cache_hit_tokens",
    "cache_miss_tokens",
)


def upgrade() -> None:
    for column in _NULLABLE_SPLIT_COLUMNS:
        with op.batch_alter_table("token_usage", schema=None) as batch_op:
            batch_op.alter_column(column, existing_type=sa.Integer(), nullable=True)


def downgrade() -> None:
    # 旧 schema 不允许 NULL —— 先把空值补成 0，再收回 NOT NULL。
    # 这会把「未接入」重新变成「0」，是降级的预期代价。
    for column in _NULLABLE_SPLIT_COLUMNS:
        op.execute(
            sa.text(f"UPDATE token_usage SET {column} = 0 WHERE {column} IS NULL")
        )
        with op.batch_alter_table("token_usage", schema=None) as batch_op:
            batch_op.alter_column(column, existing_type=sa.Integer(), nullable=False)
