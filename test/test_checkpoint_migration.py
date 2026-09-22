"""Tests for SQLite -> PostgreSQL checkpoint migration."""

from __future__ import annotations

import asyncio
import os
import tempfile
import unittest
from pathlib import Path
from typing import Annotated

from langchain_core.messages import AIMessage, HumanMessage
from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from typing_extensions import TypedDict

import sys
from pathlib import Path

_SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
if str(_SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(_SCRIPTS_DIR))

from agent_stream import build_thread_config
from checkpoint_migration import (
    copy_thread_checkpoints_sqlite_to_postgres,
    list_sqlite_thread_ids,
    migrate_checkpoints_sqlite_to_postgres,
    open_postgres_checkpointer,
    open_sqlite_checkpointer,
)


async def _postgres_self_parent_count(postgres_cp: AsyncPostgresSaver, thread_id: str) -> int:
    conn = postgres_cp.conn
    async with conn.cursor() as cur:
        await cur.execute(
            """
            SELECT COUNT(*)
            FROM checkpoints
            WHERE thread_id = %s AND parent_checkpoint_id = checkpoint_id
            """,
            (thread_id,),
        )
        row = await cur.fetchone()
    return int(row["count"]) if isinstance(row, dict) else int(row[0])


def _postgres_test_url() -> str:
    return os.environ.get(
        "TEST_POSTGRES_URL",
        "postgresql://postgres:test123@localhost:5432/testdb",
    )


async def _postgres_is_available(url: str) -> bool:
    try:
        from psycopg import AsyncConnection
    except ImportError:
        return False
    try:
        async with await AsyncConnection.connect(url) as conn:
            await conn.execute("SELECT 1")
        return True
    except Exception:
        return False


class State(TypedDict):
    messages: Annotated[list, add_messages]


def _echo_node(state: State) -> dict:
    last = state["messages"][-1]
    content = getattr(last, "content", str(last))
    return {"messages": [AIMessage(content=f"echo:{content}")]}


class TestCheckpointMigration(unittest.TestCase):
    def test_list_sqlite_thread_ids(self) -> None:
        async def run() -> None:
            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "threads.db"
                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)
                async with AsyncSqliteSaver.from_conn_string(str(db)) as cp:
                    await cp.setup()
                    agent = graph.compile(checkpointer=cp)
                    for thread_name in ("thread-a", "thread-b"):
                        config = build_thread_config(thread_name)
                        assert config is not None
                        await agent.ainvoke(
                            {"messages": [HumanMessage(content=thread_name)]},
                            config,
                        )
                thread_ids = await list_sqlite_thread_ids(db)
                self.assertEqual(thread_ids, ["thread-a", "thread-b"])

        asyncio.run(run())

    def test_migrate_sqlite_thread_to_postgres(self) -> None:
        try:
            from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-postgres not installed")

        url = _postgres_test_url()

        async def run() -> None:
            if not await _postgres_is_available(url):
                self.skipTest(f"postgres unavailable: {url}")

            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "source.db"
                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)
                config = build_thread_config("migrate-demo-thread")
                assert config is not None

                async with AsyncSqliteSaver.from_conn_string(str(db)) as sqlite_cp:
                    await sqlite_cp.setup()
                    agent = graph.compile(checkpointer=sqlite_cp)
                    await agent.ainvoke(
                        {"messages": [HumanMessage(content="round1")]},
                        config,
                    )
                    await agent.ainvoke(
                        {"messages": [HumanMessage(content="round2")]},
                        config,
                    )

                async with open_sqlite_checkpointer(db) as sqlite_cp:
                    async with open_postgres_checkpointer(url) as postgres_cp:
                        await postgres_cp.adelete_thread("migrate-demo-thread")
                        result = await copy_thread_checkpoints_sqlite_to_postgres(
                            sqlite_cp,
                            postgres_cp,
                            "migrate-demo-thread",
                        )
                        self.assertEqual(result, "copied")
                        agent = graph.compile(checkpointer=postgres_cp)
                        state = await agent.aget_state(config)
                        contents = [
                            getattr(message, "content", "")
                            for message in state.values["messages"]
                        ]
                        self.assertIn("round1", contents)
                        self.assertIn("round2", contents)
                        self.assertEqual(
                            await _postgres_self_parent_count(
                                postgres_cp,
                                "migrate-demo-thread",
                            ),
                            0,
                        )

                        skipped = await copy_thread_checkpoints_sqlite_to_postgres(
                            sqlite_cp,
                            postgres_cp,
                            "migrate-demo-thread",
                        )
                        self.assertEqual(skipped, "skipped")

                        await postgres_cp.adelete_thread("migrate-demo-thread")
                        copied_again = await copy_thread_checkpoints_sqlite_to_postgres(
                            sqlite_cp,
                            postgres_cp,
                            "migrate-demo-thread",
                            overwrite=True,
                        )
                        self.assertEqual(copied_again, "copied")

        asyncio.run(run())

    def test_migrate_all_threads(self) -> None:
        try:
            from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-postgres not installed")

        url = _postgres_test_url()

        async def run() -> None:
            if not await _postgres_is_available(url):
                self.skipTest(f"postgres unavailable: {url}")

            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "all.db"
                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)

                async with AsyncSqliteSaver.from_conn_string(str(db)) as sqlite_cp:
                    await sqlite_cp.setup()
                    agent = graph.compile(checkpointer=sqlite_cp)
                    for thread_name in ("all-a", "all-b"):
                        config = build_thread_config(thread_name)
                        assert config is not None
                        await agent.ainvoke(
                            {"messages": [HumanMessage(content=thread_name)]},
                            config,
                        )

                async with open_postgres_checkpointer(url) as postgres_cp:
                    await postgres_cp.adelete_thread("all-a")
                    await postgres_cp.adelete_thread("all-b")

                summary = await migrate_checkpoints_sqlite_to_postgres(
                    sqlite_path=db,
                    postgres_url=url,
                    overwrite=True,
                )
                self.assertEqual(summary.total_threads, 2)
                self.assertEqual(summary.copied, 2)
                self.assertEqual(summary.skipped, 0)
                self.assertEqual(summary.empty, 0)

        asyncio.run(run())

    def test_migrate_preserves_thread_id(self) -> None:
        try:
            from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-postgres not installed")

        url = _postgres_test_url()

        async def run() -> None:
            if not await _postgres_is_available(url):
                self.skipTest(f"postgres unavailable: {url}")

            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "prefix.db"
                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)
                source_thread_id = "alice:prefix-test"
                config = {"configurable": {"thread_id": source_thread_id}}

                async with AsyncSqliteSaver.from_conn_string(str(db)) as sqlite_cp:
                    await sqlite_cp.setup()
                    agent = graph.compile(checkpointer=sqlite_cp)
                    await agent.ainvoke(
                        {"messages": [HumanMessage(content="hello")]},
                        config,
                    )

                async with open_sqlite_checkpointer(db) as sqlite_cp:
                    async with open_postgres_checkpointer(url) as postgres_cp:
                        await postgres_cp.adelete_thread("alice:prefix-test")
                        result = await copy_thread_checkpoints_sqlite_to_postgres(
                            sqlite_cp,
                            postgres_cp,
                            source_thread_id,
                        )
                        self.assertEqual(result, "copied")
                        target = await postgres_cp.aget_tuple(
                            {"configurable": {"thread_id": "alice:prefix-test"}},
                        )
                        self.assertIsNotNone(target)
                        self.assertEqual(
                            await _postgres_self_parent_count(
                                postgres_cp,
                                "alice:prefix-test",
                            ),
                            0,
                        )

        asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
