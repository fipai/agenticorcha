"""Tests for SQLite / memory session checkpointer configuration."""

from __future__ import annotations

import asyncio
import os
import tempfile
import unittest
from pathlib import Path
from typing import Annotated

from langchain_core.messages import AIMessage, HumanMessage
from langgraph.checkpoint.memory import MemorySaver
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from typing_extensions import TypedDict

from agent_stream import build_thread_config
from session_checkpointer import (
    checkpoint_backend_from_env,
    duplicate_thread_checkpoints,
    format_chat_thread_id,
    is_postgres_checkpointer,
    mask_checkpoint_postgres_url,
    open_checkpointer,
    postgres_uses_connection_pool,
    resolve_checkpoint_db_path,
)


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


class TestSessionCheckpointer(unittest.TestCase):
    def tearDown(self) -> None:
        for key in (
            "AGENT_CHECKPOINT_BACKEND",
            "AGENT_CHECKPOINT_PATH",
            "AGENT_CHECKPOINT_POSTGRES_URL",
            "AGENT_CHECKPOINT_POSTGRES_POOL",
            "AGENT_CHECKPOINT_POSTGRES_POOL_MIN",
            "AGENT_CHECKPOINT_POSTGRES_POOL_MAX",
        ):
            os.environ.pop(key, None)

    def test_default_backend_is_sqlite(self) -> None:
        os.environ.pop("AGENT_CHECKPOINT_BACKEND", None)
        self.assertEqual(checkpoint_backend_from_env(), "sqlite")

    def test_memory_backend_aliases(self) -> None:
        for value in ("memory", "mem", "ram"):
            os.environ["AGENT_CHECKPOINT_BACKEND"] = value
            self.assertEqual(checkpoint_backend_from_env(), "memory")

    def test_postgres_backend_aliases(self) -> None:
        for value in ("postgres", "postgresql", "pg"):
            os.environ["AGENT_CHECKPOINT_BACKEND"] = value
            self.assertEqual(checkpoint_backend_from_env(), "postgres")

    def test_mask_checkpoint_postgres_url(self) -> None:
        masked = mask_checkpoint_postgres_url(
            "postgresql://postgres:secret@localhost:5432/testdb"
        )
        self.assertIn("postgres:***@", masked)
        self.assertNotIn("secret", masked)

    def test_format_chat_thread_id_uniform(self) -> None:
        os.environ["AGENT_CHECKPOINT_BACKEND"] = "postgres"
        os.environ["AGENT_CHECKPOINT_POSTGRES_URL"] = (
            "postgresql://postgres:test123@localhost:5432/testdb"
        )
        self.assertEqual(
            format_chat_thread_id("bob", "session-1"),
            "bob:session-1",
        )
        os.environ["AGENT_CHECKPOINT_BACKEND"] = "sqlite"
        self.assertEqual(
            format_chat_thread_id("bob", "session-1"),
            "bob:session-1",
        )

    def test_postgres_pool_enabled_by_default(self) -> None:
        os.environ.pop("AGENT_CHECKPOINT_POSTGRES_POOL", None)
        self.assertTrue(postgres_uses_connection_pool())

    def test_postgres_pool_can_be_disabled(self) -> None:
        os.environ["AGENT_CHECKPOINT_POSTGRES_POOL"] = "0"
        self.assertFalse(postgres_uses_connection_pool())

    def test_postgres_url_required(self) -> None:
        os.environ["AGENT_CHECKPOINT_BACKEND"] = "postgres"
        os.environ["AGENT_CHECKPOINT_POSTGRES_POOL"] = "0"
        os.environ.pop("AGENT_CHECKPOINT_POSTGRES_URL", None)

        async def run() -> None:
            with self.assertRaises(ValueError):
                async with open_checkpointer():
                    pass

        asyncio.run(run())

    def test_resolve_default_path_under_data(self) -> None:
        os.environ.pop("AGENT_CHECKPOINT_PATH", None)
        path = resolve_checkpoint_db_path()
        self.assertTrue(path.name.endswith(".db"))
        self.assertEqual(path.parent.name, "data")

    def test_sqlite_file_created_on_open(self) -> None:
        try:
            from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-sqlite not installed")

        async def run() -> None:
            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "test_cp.db"
                os.environ["AGENT_CHECKPOINT_BACKEND"] = "sqlite"
                os.environ["AGENT_CHECKPOINT_PATH"] = str(db)
                async with open_checkpointer() as cp:
                    self.assertIsInstance(cp, AsyncSqliteSaver)
                self.assertTrue(db.is_file())

        asyncio.run(run())

    def test_sqlite_persists_thread_across_connections(self) -> None:
        try:
            from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-sqlite not installed")

        async def run() -> None:
            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "persist.db"
                os.environ["AGENT_CHECKPOINT_BACKEND"] = "sqlite"
                os.environ["AGENT_CHECKPOINT_PATH"] = str(db)

                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)
                config = build_thread_config("sqlite-thread-1")
                assert config is not None

                async with open_checkpointer() as cp1:
                    agent1 = graph.compile(checkpointer=cp1)
                    await agent1.ainvoke(
                        {"messages": [HumanMessage(content="round1")]},
                        config,
                    )

                async with open_checkpointer() as cp2:
                    agent2 = graph.compile(checkpointer=cp2)
                    await agent2.ainvoke(
                        {"messages": [HumanMessage(content="round2")]},
                        config,
                    )
                    state = await agent2.aget_state(config)
                    contents = [
                        getattr(m, "content", "") for m in state.values["messages"]
                    ]
                    self.assertTrue(any("round1" in c for c in contents))
                    self.assertTrue(any("round2" in c for c in contents))

        asyncio.run(run())

    def test_memory_open_checkpointer(self) -> None:
        os.environ["AGENT_CHECKPOINT_BACKEND"] = "memory"

        async def run() -> None:
            async with open_checkpointer() as cp:
                self.assertIsInstance(cp, MemorySaver)

        asyncio.run(run())

    def test_duplicate_thread_checkpoints_memory(self) -> None:
        async def run() -> None:
            graph = StateGraph(State)
            graph.add_node("echo", _echo_node)
            graph.add_edge(START, "echo")
            graph.add_edge("echo", END)
            cp = MemorySaver()
            agent = graph.compile(checkpointer=cp)
            source_config = build_thread_config("dup-src")
            target_config = build_thread_config("dup-target")
            assert source_config is not None and target_config is not None
            await agent.ainvoke(
                {"messages": [HumanMessage(content="one")]},
                source_config,
            )
            await agent.ainvoke(
                {"messages": [HumanMessage(content="two")]},
                source_config,
            )
            await duplicate_thread_checkpoints(
                cp,
                source_config["configurable"]["thread_id"],
                target_config["configurable"]["thread_id"],
            )
            source_state = await agent.aget_state(source_config)
            target_state = await agent.aget_state(target_config)
            self.assertEqual(
                len(source_state.values["messages"]),
                len(target_state.values["messages"]),
            )

        asyncio.run(run())

    def test_duplicate_thread_checkpoints_sqlite(self) -> None:
        try:
            from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-sqlite not installed")

        async def run() -> None:
            with tempfile.TemporaryDirectory() as tmp:
                db = Path(tmp) / "dup.db"
                graph = StateGraph(State)
                graph.add_node("echo", _echo_node)
                graph.add_edge(START, "echo")
                graph.add_edge("echo", END)
                async with AsyncSqliteSaver.from_conn_string(str(db)) as cp:
                    await cp.setup()
                    agent = graph.compile(checkpointer=cp)
                    source_config = build_thread_config("dup-sqlite-src")
                    target_config = build_thread_config("dup-sqlite-target")
                    assert source_config is not None and target_config is not None
                    await agent.ainvoke(
                        {"messages": [HumanMessage(content="alpha")]},
                        source_config,
                    )
                    await agent.ainvoke(
                        {"messages": [HumanMessage(content="beta")]},
                        source_config,
                    )
                    await duplicate_thread_checkpoints(
                        cp,
                        source_config["configurable"]["thread_id"],
                        target_config["configurable"]["thread_id"],
                    )
                    source_state = await agent.aget_state(source_config)
                    target_state = await agent.aget_state(target_config)
                    self.assertEqual(
                        len(source_state.values["messages"]),
                        len(target_state.values["messages"]),
                    )

        asyncio.run(run())

    def test_postgres_persists_thread(self) -> None:
        try:
            from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
            from psycopg import AsyncConnection
        except ImportError:
            self.skipTest("langgraph-checkpoint-postgres not installed")

        url = _postgres_test_url()

        async def run() -> None:
            if not await _postgres_is_available(url):
                self.skipTest(f"postgres unavailable: {url}")

            os.environ["AGENT_CHECKPOINT_BACKEND"] = "postgres"
            os.environ["AGENT_CHECKPOINT_POSTGRES_URL"] = url
            os.environ["AGENT_CHECKPOINT_POSTGRES_POOL"] = "0"

            graph = StateGraph(State)
            graph.add_node("echo", _echo_node)
            graph.add_edge(START, "echo")
            graph.add_edge("echo", END)
            config = build_thread_config("postgres-thread-1")
            assert config is not None

            async with open_checkpointer() as cp1:
                self.assertTrue(is_postgres_checkpointer(cp1))
                self.assertIsInstance(cp1, AsyncPostgresSaver)
                self.assertIsInstance(cp1.conn, AsyncConnection)
                agent1 = graph.compile(checkpointer=cp1)
                await agent1.ainvoke(
                    {"messages": [HumanMessage(content="round1")]},
                    config,
                )

            async with open_checkpointer() as cp2:
                agent2 = graph.compile(checkpointer=cp2)
                await agent2.ainvoke(
                    {"messages": [HumanMessage(content="round2")]},
                    config,
                )
                state = await agent2.aget_state(config)
                contents = [getattr(m, "content", "") for m in state.values["messages"]]
                self.assertTrue(any("round1" in c for c in contents))
                self.assertTrue(any("round2" in c for c in contents))

        asyncio.run(run())

    def test_duplicate_thread_checkpoints_postgres(self) -> None:
        try:
            from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
        except ImportError:
            self.skipTest("langgraph-checkpoint-postgres not installed")

        url = _postgres_test_url()

        async def run() -> None:
            if not await _postgres_is_available(url):
                self.skipTest(f"postgres unavailable: {url}")

            os.environ["AGENT_CHECKPOINT_BACKEND"] = "postgres"
            os.environ["AGENT_CHECKPOINT_POSTGRES_URL"] = url
            os.environ["AGENT_CHECKPOINT_POSTGRES_POOL"] = "0"

            graph = StateGraph(State)
            graph.add_node("echo", _echo_node)
            graph.add_edge(START, "echo")
            graph.add_edge("echo", END)
            async with open_checkpointer() as cp:
                self.assertTrue(is_postgres_checkpointer(cp))
                self.assertIsInstance(cp, AsyncPostgresSaver)
                agent = graph.compile(checkpointer=cp)
                source_config = build_thread_config("dup-pg-src")
                target_config = build_thread_config("dup-pg-target")
                assert source_config is not None and target_config is not None
                await agent.ainvoke(
                    {"messages": [HumanMessage(content="alpha")]},
                    source_config,
                )
                await agent.ainvoke(
                    {"messages": [HumanMessage(content="beta")]},
                    source_config,
                )
                await duplicate_thread_checkpoints(
                    cp,
                    source_config["configurable"]["thread_id"],
                    target_config["configurable"]["thread_id"],
                )
                source_state = await agent.aget_state(source_config)
                target_state = await agent.aget_state(target_config)
                self.assertEqual(
                    len(source_state.values["messages"]),
                    len(target_state.values["messages"]),
                )

        asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
