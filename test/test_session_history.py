"""Tests for session history helpers and gateway APIs."""

from __future__ import annotations

import unittest
from typing import Annotated
from unittest.mock import AsyncMock, patch

from langchain_core.messages import AIMessage, HumanMessage, SystemMessage
from langgraph.checkpoint.memory import MemorySaver
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from typing_extensions import TypedDict

from agent_gateway import create_app, chat_thread_id
from model_config import load_models
from agent.user_registry import load_users
from session_history import (
    InvalidBranchIndexError,
    build_branch_points,
    build_debug_fork_session_id,
    first_user_message_title,
    is_listable_chat_thread,
    list_user_session_summaries,
    list_user_thread_ids,
    load_session_state,
    load_session_state_from_checkpointer,
    owned_skills_key_from_lists,
    parse_debug_fork_session_id,
    parse_chat_thread_id,
    parse_owned_skills_key,
    prepare_debug_fork_checkpoint_for_chat,
    serialize_message_events,
    validate_branch_at_message_index,
)


class _State(TypedDict):
    messages: Annotated[list, add_messages]


def _echo_node(state: _State) -> dict:
    last = state["messages"][-1]
    content = getattr(last, "content", str(last))
    return {"messages": [AIMessage(content=f"echo:{content}")]}


class TestSessionHistoryHelpers(unittest.TestCase):
    def test_parse_chat_thread_id(self) -> None:
        self.assertEqual(
            parse_chat_thread_id("alice:session-1"),
            ("alice", "session-1"),
        )
        self.assertIsNone(parse_chat_thread_id("partner:alice:session-1"))

    def test_is_listable_chat_thread_filters_archives(self) -> None:
        self.assertTrue(is_listable_chat_thread("alice:session-1"))
        self.assertFalse(
            is_listable_chat_thread("alice:session-1:archive:1"),
        )
        self.assertFalse(
            is_listable_chat_thread("alice:session-1:compression-summary"),
        )

    def test_first_user_message_title(self) -> None:
        messages = [
            SystemMessage(content="system"),
            HumanMessage(content="第一个问题是什么"),
            AIMessage(content="回答"),
        ]
        self.assertEqual(
            first_user_message_title(messages),
            "第一个问题是什么",
        )

    def test_serialize_message_events(self) -> None:
        messages = [
            HumanMessage(content="hi"),
            AIMessage(content="hello"),
        ]
        events = serialize_message_events(messages)
        self.assertEqual(events[0]["event"], "user")
        self.assertEqual(events[0]["message_index"], 0)
        self.assertEqual(events[1]["event"], "assistant")
        self.assertEqual(events[1]["message_index"], 1)

    def test_serialize_message_events_includes_thinking(self) -> None:
        messages = [
            HumanMessage(content="hi"),
            AIMessage(
                content="hello",
                additional_kwargs={"reasoning_content": "let me think"},
            ),
        ]
        events = serialize_message_events(messages)
        self.assertEqual(
            [item["event"] for item in events],
            ["user", "assistant_thinking", "assistant"],
        )
        self.assertEqual(events[1]["payload"], "let me think")
        self.assertEqual(events[1]["message_index"], 1)
        self.assertEqual(events[2]["payload"], "hello")

    def test_serialize_message_events_with_timestamps(self) -> None:
        messages = [
            HumanMessage(content="hi"),
            AIMessage(
                content="",
                tool_calls=[{"id": "1", "name": "execute", "args": {"command": "ls"}}],
            ),
            AIMessage(content="done"),
        ]
        timestamps = [
            "2026-07-02T09:02:31.134461+00:00",
            "2026-07-02T09:02:32.000000+00:00",
            "2026-07-02T09:02:33.000000+00:00",
        ]
        events = serialize_message_events(messages, message_timestamps=timestamps)
        self.assertEqual(events[0]["at"], timestamps[0])
        self.assertEqual(events[1]["event"], "tool_call:execute")
        self.assertEqual(events[1]["at"], timestamps[1])
        self.assertEqual(events[2]["at"], timestamps[2])

    def test_debug_fork_session_id_roundtrip(self) -> None:
        new_id, forked_at_ms = build_debug_fork_session_id(
            "sess-1",
            branch_at_message_index=2,
            now_ms=1739520000123,
        )
        self.assertEqual(
            new_id,
            "sess-1-debug-checkpoint-1739520000123-branch-2",
        )
        parsed = parse_debug_fork_session_id(new_id)
        assert parsed is not None
        self.assertEqual(parsed["source_session_id"], "sess-1")
        self.assertEqual(parsed["forked_at_ms"], 1739520000123)
        self.assertEqual(parsed["branch_at_message_index"], 2)

    def test_build_branch_points(self) -> None:
        messages = [
            HumanMessage(content="first"),
            AIMessage(content="reply"),
            HumanMessage(content="second"),
        ]
        points = build_branch_points(messages)
        self.assertEqual(len(points), 2)
        self.assertEqual(points[0]["message_index"], 0)
        self.assertEqual(points[1]["message_index"], 2)

    def test_validate_branch_at_message_index_requires_human(self) -> None:
        messages = [
            HumanMessage(content="hi"),
            AIMessage(content="hello"),
        ]
        validate_branch_at_message_index(messages, 0)
        with self.assertRaises(InvalidBranchIndexError):
            validate_branch_at_message_index(messages, 1)

    def test_owned_skills_key_from_lists(self) -> None:
        key = owned_skills_key_from_lists(["b", "a"], ["a"])
        self.assertIn('"owned"', key)
        self.assertIn('"selected"', key)
        owned, selected = parse_owned_skills_key(key)
        self.assertEqual(owned, ["a", "b"])
        self.assertEqual(selected, ["a"])

    def test_title_and_count_from_message_writes(self) -> None:
        from langgraph.checkpoint.serde.jsonplus import JsonPlusSerializer
        from session_history import _title_and_count_from_message_writes

        serde = JsonPlusSerializer()
        first = serde.dumps_typed([HumanMessage(content="第一条")])
        second = serde.dumps_typed([AIMessage(content="reply")])
        title, count = _title_and_count_from_message_writes(
            serde,
            first_write=first,
            message_writes=[first, second],
        )
        self.assertEqual(title, "第一条")
        self.assertEqual(count, 2)

    def test_reconstruct_messages_from_writes(self) -> None:
        from langgraph.checkpoint.serde.jsonplus import JsonPlusSerializer
        from session_history import _reconstruct_messages_from_writes

        serde = JsonPlusSerializer()
        first = serde.dumps_typed([HumanMessage(content="one")])
        second = serde.dumps_typed([AIMessage(content="two")])
        messages = _reconstruct_messages_from_writes(serde, [first, second])
        self.assertEqual(len(messages), 2)
        self.assertEqual(messages[0].content, "one")
        self.assertEqual(messages[1].content, "two")


class TestSessionHistoryGateway(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self) -> None:
        self.checkpointer = MemorySaver()
        self.users = load_users()
        self.models = load_models()
        self.app = create_app(
            users=self.users,
            models=self.models,
            checkpointer=self.checkpointer,
        )
        graph = StateGraph(_State)
        graph.add_node("echo", _echo_node)
        graph.add_edge(START, "echo")
        graph.add_edge("echo", END)
        self.seed_agent = graph.compile(checkpointer=self.checkpointer)

    async def test_prepare_debug_fork_checkpoint_for_chat(self) -> None:
        agent = self.seed_agent
        thread_id = "alice:src-debug-checkpoint-1-branch-2"
        config = {"configurable": {"thread_id": thread_id}}
        messages = [
            HumanMessage(content="one"),
            AIMessage(content="echo:one"),
            HumanMessage(content="two"),
            AIMessage(content="echo:two"),
            HumanMessage(content="three"),
            AIMessage(content="echo:three"),
        ]
        agent.update_state(config, {"messages": messages})
        values = dict(agent.get_state(config).values)

        with patch(
            "session_history._replace_thread_messages",
            new_callable=AsyncMock,
        ) as replace_messages:
            # With fork metadata present, truncate even when the client flag is false.
            values_with_meta = dict(values)
            values_with_meta["debug_fork_branch_at"] = 2
            values_with_meta["debug_fork_full_message_count"] = len(messages)
            values_with_meta["debug_fork_first_chat_done"] = False
            truncated = await prepare_debug_fork_checkpoint_for_chat(
                agent,
                config,
                values_with_meta,
                truncate_to_branch=False,
            )
        replace_messages.assert_awaited_once()
        # branch_at=2 drops the edited HumanMessage; keep only prior turns.
        self.assertEqual(len(truncated["messages"]), 2)
        self.assertEqual(truncated["messages"][-1].content, "echo:one")
        self.assertEqual(truncated["debug_fork_branch_at"], 2)
        self.assertTrue(truncated["debug_fork_first_chat_done"])

        with patch(
            "session_history._replace_thread_messages",
            new_callable=AsyncMock,
        ) as replace_messages:
            # After first chat, do not truncate again.
            already_done = dict(truncated)
            already_done["messages"] = truncated["messages"] + [
                HumanMessage(content="new"),
                AIMessage(content="echo:new"),
            ]
            kept_after = await prepare_debug_fork_checkpoint_for_chat(
                agent,
                config,
                already_done,
                truncate_to_branch=True,
            )
        replace_messages.assert_not_awaited()
        self.assertEqual(len(kept_after["messages"]), 4)

        plain_thread = "alice:plain-session"
        plain_config = {"configurable": {"thread_id": plain_thread}}
        agent.update_state(plain_config, {"messages": messages})
        plain_values = dict(agent.get_state(plain_config).values)
        kept = await prepare_debug_fork_checkpoint_for_chat(
            agent,
            plain_config,
            plain_values,
            truncate_to_branch=True,
        )
        self.assertEqual(len(kept["messages"]), len(messages))

        # Legacy fork without metadata: honor the client flag.
        legacy_thread = "alice:src-debug-checkpoint-2-branch-2"
        legacy_config = {"configurable": {"thread_id": legacy_thread}}
        agent.update_state(legacy_config, {"messages": messages})
        legacy_values = dict(agent.get_state(legacy_config).values)
        with patch(
            "session_history._replace_thread_messages",
            new_callable=AsyncMock,
        ) as replace_messages:
            skipped = await prepare_debug_fork_checkpoint_for_chat(
                agent,
                legacy_config,
                legacy_values,
                truncate_to_branch=False,
            )
            self.assertEqual(len(skipped["messages"]), len(messages))
            replace_messages.assert_not_awaited()
            legacy_truncated = await prepare_debug_fork_checkpoint_for_chat(
                agent,
                legacy_config,
                legacy_values,
                truncate_to_branch=True,
            )
        replace_messages.assert_awaited_once()
        self.assertEqual(len(legacy_truncated["messages"]), 2)

    async def _seed_session(
        self,
        user_id: str,
        session_id: str,
        message: str,
        *,
        owned_skills: list[str] | None = None,
        selected_skills: list[str] | None = None,
    ) -> None:
        thread_id = chat_thread_id(user_id, session_id)
        config = {"configurable": {"thread_id": thread_id}}
        self.seed_agent.invoke({"messages": [HumanMessage(content=message)]}, config)
        if owned_skills:
            state = self.seed_agent.get_state(config)
            values = dict(state.values)
            values["last_owned_skills_key"] = owned_skills_key_from_lists(
                owned_skills,
                selected_skills,
            )
            self.seed_agent.update_state(config, values)

    async def _seed_multi_turn_session(
        self,
        user_id: str,
        session_id: str,
        user_messages: list[str],
    ) -> None:
        thread_id = chat_thread_id(user_id, session_id)
        config = {"configurable": {"thread_id": thread_id}}
        for message in user_messages:
            self.seed_agent.invoke({"messages": [HumanMessage(content=message)]}, config)

    async def test_list_and_detail_sessions(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        await self._seed_session(
            "alice",
            "hist-1",
            "如何生成图表",
            owned_skills=["fast-search", "generate-charts-skills"],
            selected_skills=["fast-search"],
        )
        await self._seed_session("alice", "hist-2", "天气怎么样")

        thread_ids = await list_user_thread_ids(self.checkpointer, "alice")
        self.assertIn("alice:hist-1", thread_ids)

        summaries = await list_user_session_summaries(self.checkpointer, "alice")
        titles = {item["title"] for item in summaries}
        self.assertIn("如何生成图表", titles)
        self.assertIn("天气怎么样", titles)
        self.assertIn("alice:hist-2", thread_ids)

        with TestClient(self.app) as client:
            list_response = client.get("/api/sessions", params={"user_id": "alice"})
            self.assertEqual(list_response.status_code, 200)
            sessions = list_response.json()["sessions"]
            titles = {item["title"] for item in sessions}
            self.assertIn("如何生成图表", titles)

            detail_state = await load_session_state_from_checkpointer(
                self.checkpointer,
                chat_thread_id("alice", "hist-1"),
            )
            self.assertEqual(detail_state["message_count"], 2)

            detail_response = client.get(
                "/api/sessions/detail",
                params={"user_id": "alice", "session_id": "hist-1"},
            )
            self.assertEqual(detail_response.status_code, 200)
            detail = detail_response.json()
            self.assertEqual(detail["title"], "如何生成图表")
            self.assertIsInstance(detail["owned_skills"], list)
            self.assertIsInstance(detail["selected_skills"], list)
            events = detail["events"]
            self.assertTrue(any(item["event"] == "user" for item in events))
            self.assertIn("branch_points", detail)
            self.assertIn("debug_fork", detail)

    async def test_fork_debug_session_keeps_full_messages(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        await self._seed_multi_turn_session(
            "alice",
            "fork-src",
            ["第一轮", "第二轮", "第三轮"],
        )

        with TestClient(self.app) as client:
            detail_response = client.get(
                "/api/sessions/detail",
                params={"user_id": "alice", "session_id": "fork-src"},
            )
            self.assertEqual(detail_response.status_code, 200)
            source_detail = detail_response.json()
            self.assertEqual(source_detail["message_count"], 6)

            branch_index = 2
            fork_response = client.post(
                "/api/sessions/fork-debug",
                json={
                    "user_id": "alice",
                    "source_session_id": "fork-src",
                    "branch_at_message_index": branch_index,
                },
            )
            self.assertEqual(fork_response.status_code, 200)
            forked = fork_response.json()
            self.assertIn("-debug-checkpoint-", forked["session_id"])
            self.assertEqual(forked["branch_at_message_index"], branch_index)
            self.assertEqual(forked["message_count"], source_detail["message_count"])
            self.assertEqual(forked["debug_fork"]["source_session_id"], "fork-src")
            self.assertEqual(
                forked["debug_fork"]["branch_at_message_index"],
                branch_index,
            )
            self.assertEqual(forked["debug_fork"].get("first_chat_done"), False)

            source_after = client.get(
                "/api/sessions/detail",
                params={"user_id": "alice", "session_id": "fork-src"},
            ).json()
            self.assertEqual(source_after["message_count"], 6)

            list_response = client.get("/api/sessions", params={"user_id": "alice"})
            forked_items = [
                item
                for item in list_response.json()["sessions"]
                if item["session_id"] == forked["session_id"]
            ]
            self.assertEqual(len(forked_items), 1)
            self.assertEqual(
                forked_items[0]["debug_fork"]["branch_at_message_index"],
                branch_index,
            )

    async def test_fork_debug_invalid_branch_index_400(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        await self._seed_session("alice", "fork-invalid", "only one turn")

        with TestClient(self.app) as client:
            response = client.post(
                "/api/sessions/fork-debug",
                json={
                    "user_id": "alice",
                    "source_session_id": "fork-invalid",
                    "branch_at_message_index": 99,
                },
            )
        self.assertEqual(response.status_code, 400)

    async def test_session_detail_404_for_missing(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get(
                "/api/sessions/detail",
                params={"user_id": "alice", "session_id": "missing-session"},
            )
        self.assertEqual(response.status_code, 404)

    async def test_list_sessions_for_unregistered_user_id(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        await self._seed_session("1787161", "partner-sess-1", "partner question")

        with TestClient(self.app) as client:
            response = client.get("/api/sessions", params={"user_id": "1787161"})
        self.assertEqual(response.status_code, 200)
        sessions = response.json()["sessions"]
        titles = {item["title"] for item in sessions}
        self.assertIn("partner question", titles)


if __name__ == "__main__":
    unittest.main()
