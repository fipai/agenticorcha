"""add token_usage credit-stage-0 columns (tenant_uuid / is_mock / per_model)

credit 阶段 0（用量计量）的第一个迁移 —— 只加列，不动已有列的语义，
不改 token_usage 的行语义（一行 = 一次 chat，Console 的 Token 页按 chat 聚合展示）。

三列各自解决一个已知缺口：

- ``tenant_uuid`` —— 跨产品统一租户键（Account 的 tenant_uuid）。
  ``tenant_id`` 列一直都在，但网关上报时压根没传过 → 每一行 token 消耗
  都不属于任何租户，汇总时无法归因到公司。
- ``is_mock`` —— mock 流量标记。**可空**：加列之前的历史行无从判断是不是
  mock，留 NULL 是「不知道」，填 0 是「断言不是 mock」。mock 照收照留痕，
  阶段 1 算 credit 时不进账 —— 留痕和计费是两件事。
- ``per_model`` —— 一次聊天内各模型的完整 token 分布（JSON）。
  ``model`` 列只记 token 最多的那个模型，一次 chat 调多模型时总量对、
  模型归属失真。阶段 1 按 model 精确计价时用这一列。

SQLite 支持 ALTER TABLE ADD COLUMN，直接加；不需要 batch 重建表。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "b2c3d4e5f6a7"
down_revision: Union[str, Sequence[str], None] = "a1b2c3d4e5f6"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "token_usage",
        sa.Column("tenant_uuid", sa.String(length=36), nullable=True),
    )
    op.create_index("ix_token_usage_tenant_uuid", "token_usage", ["tenant_uuid"], unique=False)
    op.add_column("token_usage", sa.Column("is_mock", sa.Boolean(), nullable=True))
    op.add_column("token_usage", sa.Column("per_model", sa.Text(), nullable=True))


def downgrade() -> None:
    op.drop_column("token_usage", "per_model")
    op.drop_column("token_usage", "is_mock")
    op.drop_index("ix_token_usage_tenant_uuid", table_name="token_usage")
    op.drop_column("token_usage", "tenant_uuid")
