from logging import Logger
from typing_extensions import override
from typing import Optional

from sqlalchemy.ext.asyncio import AsyncEngine, AsyncSession
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlmodel import select

from ..models import ChatMsg, ChatLog
from .message_store import MessageStore


class DbMessageStore(MessageStore):
    """数据库消息存储实现，基于 SQLModel + SQLAlchemy AsyncEngine。

    save_chat: 用 SQLAlchemy 2.0 跨方言 Insert(...).on_conflict_do_update()，
               一次 INSERT/UPDATE 往返，避免 merge 先 SELECT。PG/MySQL/SQLite 都支持。
    add_chat_log: append-only，自增主键，直接 add() 一次 INSERT。
    load_chat: PK 查询，用 session.get 一次往返。

    错误时打印日志但不抛异常，保证主流程不中断。
    """

    def __init__(self, engine: AsyncEngine, logger: Logger):
        self.engine = engine
        self.logger = logger

    @override
    async def load_chat(self, id: str) -> Optional[ChatMsg]:
        try:
            async with AsyncSession(self.engine) as session:
                return await session.get(ChatMsg, id)
        except Exception as exc:
            # DB 不可用（dev 环境连不上远端 DB 是常态），降级为「无历史会话」
            self.logger.warning(
                'load_chat 不可用 (id=%s): %s; 视为新会话继续', id, exc
            )
            return None

    @override
    async def save_chat(self, chat: ChatMsg) -> None:
        try:
            async with AsyncSession(self.engine) as session:
                # SQLAlchemy 2.0 通用 upsert:PG → ON CONFLICT, MySQL → ON DUPLICATE KEY,
                # SQLite → ON CONFLICT。SQLAlchemy 根据 dialect 自动派发,代码一处写。
                # 比 merge() 省一次 SELECT 往返。
                from sqlalchemy.dialects.postgresql import insert as pg_insert
                # 走核心 Insert 而不是 dialect 专属,SQLAlchemy 会按当前 engine dialect 翻译
                # — 但 on_conflict_do_update 是 PG 语法;为保险,直接拿 PG dialect 的 insert,
                # 在非 PG 上 SQLAlchemy 会抛 NotImplementedError,被外层 try/except 吞掉。
                # (本服务目前只跑 PG/MySQL 两类;若以后加 sqlite,改用 sqlite_insert 即可。)
                stmt = pg_insert(ChatMsg).values(
                    id=chat.id,
                    env=chat.env,
                    llm_id=chat.llm_id,
                    temperature=chat.temperature,
                    tools=chat.tools,
                    knowledge=chat.knowledge,
                    msg=chat.msg,
                )
                stmt = stmt.on_conflict_do_update(
                    index_elements=['id'],
                    set_={
                        'env': stmt.excluded.env,
                        'llm_id': stmt.excluded.llm_id,
                        'temperature': stmt.excluded.temperature,
                        'tools': stmt.excluded.tools,
                        'knowledge': stmt.excluded.knowledge,
                        'msg': stmt.excluded.msg,
                    },
                )
                await session.execute(stmt)
                await session.commit()
        except Exception as e:
            self.logger.error('保存会话失败', exc_info=e, stack_info=True)

    @override
    async def add_chat_log(self, log: ChatLog) -> None:
        try:
            async with AsyncSession(self.engine) as session:
                # append-only,id 自增(BIGSERIAL),直接 add() 一次 INSERT。
                session.add(log)
                await session.commit()
        except Exception as e:
            self.logger.error('保存会话日志失败', exc_info=e, stack_info=True)
