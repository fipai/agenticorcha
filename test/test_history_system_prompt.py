"""Tests for history system prompt reconstruction."""

from __future__ import annotations

import json
import unittest

from langchain_core.messages import AIMessage, HumanMessage

from history_system_prompt import (
    build_history_llm_input_events,
    reconstruct_runtime_system_prompt,
)
from session_history import build_replay_events, merge_history_llm_input_events


class TestHistorySystemPrompt(unittest.TestCase):
    def test_reconstruct_runtime_system_prompt_includes_core_sections(self) -> None:
        prompt = reconstruct_runtime_system_prompt(["fast-search"])
        self.assertIn("## 技能系统", prompt)
        self.assertIn("fast-search", prompt)
        self.assertIn("**可用技能：**", prompt)
        self.assertIn("读取 `/app/skills/fast-search/SKILL.md`", prompt)
        self.assertNotIn("Read `/fast-search/SKILL.md`", prompt)
        self.assertIn("## 文件路径策略", prompt)
        self.assertIn("## 表格文件读法", prompt)
        self.assertIn("第 1 行常常是查询元数据", prompt)
        self.assertIn("## 回复语言", prompt)
        self.assertIn("### 用语通俗化", prompt)
        self.assertIn("Python → 代码", prompt)
        self.assertIn("## 工具使用说明", prompt)
        self.assertIn("### 文件工具", prompt)
        self.assertIn("面向用户可见的文字均须使用中文", prompt)
        self.assertNotIn("'type': 'text'", prompt)

    def test_build_history_llm_input_events_uses_full_then_delta(self) -> None:
        messages = [
            HumanMessage(content="first"),
            AIMessage(content="reply"),
            HumanMessage(content="second"),
        ]
        events = build_history_llm_input_events(messages, ["fast-search"])
        self.assertEqual(len(events), 2)
        self.assertEqual(events[0]["event"], "debug:llm_input#1")
        self.assertEqual(events[1]["event"], "debug:llm_input#2")

        first_payload = json.loads(events[0]["payload"])
        second_payload = json.loads(events[1]["payload"])
        self.assertEqual(first_payload["mode"], "full")
        self.assertIn("system_prompt", first_payload)
        self.assertIn("## 技能系统", first_payload["system_prompt"])
        self.assertIn("**可用技能：**", first_payload["system_prompt"])
        self.assertIn("读取 `/app/skills/fast-search/SKILL.md`", first_payload["system_prompt"])
        self.assertIn("## 工具使用说明", first_payload["system_prompt"])
        self.assertNotIn("'type': 'text'", first_payload["system_prompt"])
        self.assertEqual(second_payload["mode"], "delta")

    def test_merge_history_llm_input_events_inserts_after_user_turn(self) -> None:
        message_events = [
            {"event": "user", "payload": "hi", "message_index": 0},
            {"event": "assistant", "payload": "hello", "message_index": 1},
        ]
        llm_input_events = [
            {
                "event": "debug:llm_input#1",
                "payload": '{"mode":"full"}',
                "message_index": 0,
            }
        ]
        merged = merge_history_llm_input_events(message_events, llm_input_events)
        self.assertEqual(merged[0]["event"], "user")
        self.assertEqual(merged[1]["event"], "debug:llm_input#1")
        self.assertEqual(merged[2]["event"], "assistant")

    def test_build_replay_events_includes_reconstructed_llm_input(self) -> None:
        messages = [HumanMessage(content="hi"), AIMessage(content="hello")]
        events = build_replay_events(messages, owned_skills=["fast-search"])
        self.assertEqual(events[0]["event"], "user")
        self.assertEqual(events[1]["event"], "debug:llm_input#1")
        self.assertEqual(events[2]["event"], "assistant")
        payload = json.loads(events[1]["payload"])
        self.assertIn("system_prompt", payload)


if __name__ == "__main__":
    unittest.main()
