"""Tests for LangGraph checkpoint multi-turn thread isolation."""

from __future__ import annotations

import unittest
from typing import Annotated

from langchain_core.messages import AIMessage, HumanMessage
from langgraph.checkpoint.memory import MemorySaver
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from typing_extensions import TypedDict

from agent_stream import build_thread_config


class State(TypedDict):
    messages: Annotated[list, add_messages]


def _echo_node(state: State) -> dict:
    last = state["messages"][-1]
    content = getattr(last, "content", str(last))
    return {"messages": [AIMessage(content=f"echo:{content}")]}


class TestMultiTurnCheckpoint(unittest.TestCase):
    def test_same_thread_accumulates_messages(self) -> None:
        graph = StateGraph(State)
        graph.add_node("echo", _echo_node)
        graph.add_edge(START, "echo")
        graph.add_edge("echo", END)
        checkpointer = MemorySaver()
        agent = graph.compile(checkpointer=checkpointer)

        config = build_thread_config("test-thread-1")
        assert config is not None

        agent.invoke({"messages": [HumanMessage(content="hi")]}, config)
        agent.invoke({"messages": [HumanMessage(content="again")]}, config)

        state = agent.get_state(config)
        messages = state.values.get("messages", [])
        self.assertGreaterEqual(len(messages), 3)
        contents = [getattr(m, "content", "") for m in messages]
        self.assertIn("hi", contents)
        self.assertIn("again", contents)

    def test_different_threads_are_isolated(self) -> None:
        graph = StateGraph(State)
        graph.add_node("echo", _echo_node)
        graph.add_edge(START, "echo")
        graph.add_edge("echo", END)
        checkpointer = MemorySaver()
        agent = graph.compile(checkpointer=checkpointer)

        config_a = build_thread_config("thread-a")
        config_b = build_thread_config("thread-b")
        assert config_a is not None and config_b is not None

        agent.invoke({"messages": [HumanMessage(content="only-a")]}, config_a)
        agent.invoke({"messages": [HumanMessage(content="only-b")]}, config_b)

        state_a = agent.get_state(config_a)
        state_b = agent.get_state(config_b)
        contents_a = [getattr(m, "content", "") for m in state_a.values["messages"]]
        contents_b = [getattr(m, "content", "") for m in state_b.values["messages"]]

        self.assertTrue(any("only-a" in c for c in contents_a))
        self.assertFalse(any("only-b" in c for c in contents_a))
        self.assertTrue(any("only-b" in c for c in contents_b))
        self.assertFalse(any("only-a" in c for c in contents_b))


if __name__ == "__main__":
    unittest.main()
