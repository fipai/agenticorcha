"""store the Agent selected for each chat session"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "a7e6c5d4b3f2"
down_revision: Union[str, Sequence[str], None] = "9f4d2a7c1e8b"
branch_labels = None
depends_on = None


def upgrade() -> None:
    with op.batch_alter_table("sessions", schema=None) as batch_op:
        batch_op.add_column(sa.Column("agent_id", sa.Integer(), nullable=True))
        batch_op.create_index("ix_sessions_agent_id", ["agent_id"], unique=False)
        batch_op.create_foreign_key(
            "fk_sessions_agent_id_agents", "agents", ["agent_id"], ["id"], ondelete="SET NULL"
        )


def downgrade() -> None:
    with op.batch_alter_table("sessions", schema=None) as batch_op:
        batch_op.drop_constraint("fk_sessions_agent_id_agents", type_="foreignkey")
        batch_op.drop_index("ix_sessions_agent_id")
        batch_op.drop_column("agent_id")
