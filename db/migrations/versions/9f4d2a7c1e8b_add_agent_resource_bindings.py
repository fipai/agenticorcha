"""add Agent resource bindings"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "9f4d2a7c1e8b"
down_revision: Union[str, Sequence[str], None] = "8c2a1e1b7d6f"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "agent_resource_bindings",
        sa.Column("id", sa.Integer(), autoincrement=True, nullable=False),
        sa.Column("agent_id", sa.Integer(), nullable=False),
        sa.Column("resource_id", sa.Integer(), nullable=False),
        sa.Column("resource_type", sa.String(length=16), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.ForeignKeyConstraint(["agent_id"], ["agents.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint(
            "agent_id", "resource_type", "resource_id",
            name="uq_agent_resource_binding",
        ),
    )
    with op.batch_alter_table("agent_resource_bindings", schema=None) as batch_op:
        batch_op.create_index(
            batch_op.f("ix_agent_resource_bindings_agent_id"), ["agent_id"], unique=False
        )
        batch_op.create_index(
            batch_op.f("ix_agent_resource_bindings_resource_id"), ["resource_id"], unique=False
        )
        batch_op.create_index(
            batch_op.f("ix_agent_resource_bindings_resource_type"), ["resource_type"], unique=False
        )


def downgrade() -> None:
    with op.batch_alter_table("agent_resource_bindings", schema=None) as batch_op:
        batch_op.drop_index(batch_op.f("ix_agent_resource_bindings_resource_type"))
        batch_op.drop_index(batch_op.f("ix_agent_resource_bindings_resource_id"))
        batch_op.drop_index(batch_op.f("ix_agent_resource_bindings_agent_id"))
    op.drop_table("agent_resource_bindings")
