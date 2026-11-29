"""add judgement_records

Revision ID: a1b2c3d4e5f6
Revises: f1a2b3c4d5e6
Create Date: 2026-11-27 02:10:00.000000

一次智能体判断落库之后那一行的形状。列规格与其它产品共用契约层的
``schemas/judgement-record.schema.json`` —— 表名固定 judgements，列不许各写各的，
否则跨产品汇总又要靠人肉对齐。

索引列（basis_method / basis_rule_ref / confidence_score / simulation_is_mock）
是 ``judgement`` 文档里对应位置的值，不是另存一份：同一件事记两遍必然分叉。

``tenant_uuid`` 留空是允许的 —— 本产品换算不出 Account 的 tenant_uuid，
换算在 AuditHub 采集侧做。没有依据的键比空键更糟。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


# revision identifiers, used by Alembic.
revision: str = "a1b2c3d4e5f6"
down_revision: Union[str, Sequence[str], None] = "f1a2b3c4d5e6"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    """Upgrade schema."""
    op.create_table(
        "judgements",
        sa.Column("id", sa.String(length=64), nullable=False),
        sa.Column("tenant_id", sa.String(length=128), nullable=True),
        sa.Column("tenant_uuid", sa.String(length=128), nullable=True),
        sa.Column("produced_at", sa.DateTime(), nullable=False),
        sa.Column("subject_type", sa.String(length=100), nullable=False),
        sa.Column("subject_id", sa.String(length=128), nullable=False),
        sa.Column("action_ref", sa.String(length=128), nullable=True),
        sa.Column("basis_method", sa.String(length=16), nullable=False),
        sa.Column("basis_rule_ref", sa.String(length=200), nullable=True),
        sa.Column("confidence_score", sa.Float(), nullable=False),
        sa.Column("simulation_is_mock", sa.Integer(), nullable=False),
        sa.Column("judgement", sa.Text(), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index("ix_judgements_tenant_id", "judgements", ["tenant_id"])
    op.create_index("ix_judgements_tenant_uuid", "judgements", ["tenant_uuid"])
    op.create_index("ix_judgements_produced_at", "judgements", ["produced_at"])
    op.create_index("ix_judgements_subject_type", "judgements", ["subject_type"])
    op.create_index("ix_judgements_subject_id", "judgements", ["subject_id"])
    op.create_index("ix_judgements_basis_method", "judgements", ["basis_method"])
    op.create_index(
        "ix_judgements_subject", "judgements", ["subject_type", "subject_id"]
    )


def downgrade() -> None:
    """Downgrade schema."""
    op.drop_index("ix_judgements_subject", table_name="judgements")
    op.drop_index("ix_judgements_basis_method", table_name="judgements")
    op.drop_index("ix_judgements_subject_id", table_name="judgements")
    op.drop_index("ix_judgements_subject_type", table_name="judgements")
    op.drop_index("ix_judgements_produced_at", table_name="judgements")
    op.drop_index("ix_judgements_tenant_uuid", table_name="judgements")
    op.drop_index("ix_judgements_tenant_id", table_name="judgements")
    op.drop_table("judgements")
