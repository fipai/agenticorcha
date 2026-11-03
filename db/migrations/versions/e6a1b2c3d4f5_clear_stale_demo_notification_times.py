"""clear stale relative time labels on seeded demo notifications

seed.py 给演示通知写死了相对时间文案（"10分钟前" / "1小时前" / "昨天"）。
那是 seed 当天算出来的相对时间，落库之后就成了永久文本 —— 生产库里这些行是
2026-09-10 灌的，到今天已经两个多月，界面上却还写着"10分钟前"，把演示数据
说成刚发生的消息。

这里把演示行的 time_label 清空，序列化时回落到 created_at（与 artifacts
同一个口径）。标题 / 描述不动，演示数据仍然带着「演示数据」标记。

⚠️ 不可逆点：downgrade 无法还原原本的相对时间文案 —— 那本来就是过期的值，
还原回去等于把假的"10分钟前"写回去。
"""

from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "e6a1b2c3d4f5"
down_revision: Union[str, Sequence[str], None] = "d5e9f0a1b2c3"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute(sa.text("UPDATE notifications SET time_label = '' WHERE data_source = 'DEMO'"))


def downgrade() -> None:
    # 原本的相对时间文案是 seed 当天算出来的，现在还原回去只会把假的时间写回去。
    pass
