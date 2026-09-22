"""Tests for streaming tool_call_chunks in agent_stream."""

from __future__ import annotations

import asyncio
import io
import json
from types import SimpleNamespace
import unittest

from langchain_core.messages import AIMessage, HumanMessage, SystemMessage, ToolMessage

from agent_stream import (
    MAX_SELECTED_SKILLS,
    ToolCallChunkStreamer,
    ToolCallRunStats,
    _archive_thread_id,
    _build_selected_skill_prompt_append,
    _emit_update_message,
    _execute_tool_result_tail,
    _injected_selected_skill_names,
    _tool_result_failed,
    build_thread_config,
    stream_agent,
)
from langgraph.graph.message import add_messages
from shared.stream_log import StreamLog


class TestToolCallChunkStreamer(unittest.TestCase):
    def test_streams_args_incrementally(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        streamer = ToolCallChunkStreamer(log)

        streamer.feed(
            [
                {"index": 0, "id": "call-1", "name": "execute", "args": '{"command":'},
            ]
        )
        streamer.feed([{"index": 0, "args": ' "ls"}'}])
        streamer.finalize_all()

        output = buffer.getvalue()
        self.assertIn("[tool_call:execute] ", output)
        self.assertIn('{"command":', output)
        self.assertIn(' "ls"}', output)
        self.assertTrue(
            streamer.was_streamed(
                {
                    "id": "call-1",
                    "name": "execute",
                    "args": {"command": "ls"},
                }
            )
        )

    def test_execute_tool_result_tail_includes_current_time(self) -> None:
        tail = _execute_tool_result_tail(
            "hello\n\nCommand succeeded with exit code 0\n\n"
            "当前时间：2026-06-08T17:45:30+08:00"
        )

        self.assertEqual(tail, "当前时间：2026-06-08T17:45:30+08:00")

    def test_execute_tool_result_tail_accepts_legacy_current_time(self) -> None:
        tail = _execute_tool_result_tail(
            "hello\n\nCommand succeeded with exit code 0\n\n"
            "Current time: 2026-06-08T17:45:30+08:00"
        )

        self.assertEqual(tail, "Current time: 2026-06-08T17:45:30+08:00")

    def test_execute_tool_result_tail_includes_exit_code_and_current_time(self) -> None:
        tail = _execute_tool_result_tail(
            "hello\n\nExit code: 2\n\n当前时间：2026-06-08T17:45:30+08:00"
        )

        self.assertEqual(
            tail,
            "Exit code: 2\n当前时间：2026-06-08T17:45:30+08:00",
        )

    def test_tool_result_failed_detects_command_failed_summary(self) -> None:
        message = ToolMessage(
            content="Command failed with exit code 2",
            tool_call_id="call-1",
            name="execute",
        )

        self.assertTrue(_tool_result_failed(message, message.content))

    def test_tool_result_failed_detects_artifact_exit_code(self) -> None:
        message = ToolMessage(
            content="short output",
            tool_call_id="call-1",
            name="execute",
            artifact={"exit_code": "2"},
        )

        self.assertTrue(_tool_result_failed(message, message.content))

    def test_tool_result_failed_detects_exit_code_variants(self) -> None:
        message = ToolMessage(
            content='{"exit_code": 2, "output": "failed"}',
            tool_call_id="call-1",
            name="execute",
        )

        self.assertTrue(_tool_result_failed(message, message.content))

    def test_execute_summary_is_emitted_after_live_stream(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        log.begin_execute_output()
        log.write_execute_output("raw output")

        _emit_update_message(
            ToolMessage(
                content=(
                    "Execute output is too large and was saved to a file.\n"
                    "Path: /tmp/execute-output.txt"
                ),
                tool_call_id="call-1",
                name="execute",
            ),
            log,
            seen_tool_calls=set(),
            tool_call_streamer=None,
            run_stats=ToolCallRunStats(),
            live_execute_output=True,
            debug=False,
        )

        output = buffer.getvalue()
        self.assertIn("raw output", output)
        self.assertIn("Execute output is too large and was saved to a file.", output)
        self.assertIn("Path: /tmp/execute-output.txt", output)

    def test_buffers_args_until_name_arrives(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        streamer = ToolCallChunkStreamer(log)

        streamer.feed([{"index": 0, "args": '{"x":'}])
        streamer.feed(
            [{"index": 0, "name": "read_file", "id": "c2", "args": "1}"}],
        )
        streamer.finalize_all()

        output = buffer.getvalue()
        self.assertIn("[tool_call:read_file] ", output)
        self.assertIn('{"x":', output)
        self.assertIn("1}", output)

    def test_dedupe_matches_parsed_write_file_args(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        streamer = ToolCallChunkStreamer(log)

        streamer.feed(
            [
                {
                    "index": 0,
                    "id": "wf-1",
                    "name": "write_file",
                    "args": '{"file_path":"/tmp/a.txt","content":"hi"}',
                },
            ]
        )
        streamer.finalize_all()

        call = {
            "id": "wf-1",
            "name": "write_file",
            "args": {"file_path": "/tmp/a.txt", "content": "hi"},
        }
        self.assertTrue(streamer.was_streamed(call))
        events = buffer.getvalue().count("[tool_call:write_file]")
        self.assertEqual(events, 1)


class TestSelectedSkillPromptAppend(unittest.TestCase):
    def test_selected_skills_become_system_prompt_append(self) -> None:
        prompt_append = _build_selected_skill_prompt_append(["fast-search", "weather"])

        self.assertIn("## 已选技能上下文", prompt_append)
        self.assertIn("### 技能：fast-search", prompt_append)
        self.assertIn("已选技能名称：fast-search", prompt_append)
        self.assertIn("路径：/app/skills/fast-search/SKILL.md", prompt_append)
        self.assertIn("### 技能：weather", prompt_append)
        self.assertIn(
            "不要再次对 fast-search, weather 的 SKILL.md 调用 read_file。",
            prompt_append,
        )
        self.assertIn(
            "不要调用 glob、ls、grep 或 read_file 去检查这些已选技能",
            prompt_append,
        )
        self.assertIn(
            "先前的 execute/工具步骤失败",
            prompt_append,
        )
        self.assertIn("当前时间：", prompt_append)
        self.assertNotIn("tool_call_id", prompt_append)

    def test_selected_skill_prompt_append_is_capped(self) -> None:
        prompt_append = _build_selected_skill_prompt_append(
            [
                "fast-search",
                "weather",
                "upload",
                "generate-charts-skills",
                "context-html-report",
                "nxin-query-tasks",
            ]
        )

        self.assertEqual(prompt_append.count("### 技能："), MAX_SELECTED_SKILLS)
        self.assertNotIn("### 技能：nxin-query-tasks", prompt_append)

    def test_injected_selected_skill_names_parses_system_messages(self) -> None:
        messages = [
            SystemMessage(
                content="\n".join(
                    [
                        "## 已选技能上下文",
                        "已选技能名称：fast-search",
                        "已选技能名称：weather",
                        "Selected-Skill-Name: legacy",
                    ]
                )
            )
        ]

        self.assertEqual(
            _injected_selected_skill_names(messages),
            {"fast-search", "legacy", "weather"},
        )

    def test_thread_config_selected_skills_are_capped(self) -> None:
        config = build_thread_config(
            "thread-1",
            selected_skills=["a", "b", "c", "d", "e", "f"],
        )

        self.assertIsNotNone(config)
        self.assertEqual(
            config["configurable"]["selected_skills"],  # type: ignore[index]
            ["a", "b", "c", "d", "e"],
        )

    def test_thread_config_includes_selected_skill_prompt_append(self) -> None:
        config = build_thread_config(
            "thread-1",
            selected_skill_prompt_append="selected docs",
        )

        self.assertIsNotNone(config)
        self.assertEqual(
            config["configurable"]["selected_skill_prompt_append"],  # type: ignore[index]
            "selected docs",
        )
        self.assertEqual(
            config["configurable"]["system_prompt_language"],  # type: ignore[index]
            "zh-CN",
        )

    def test_stream_agent_only_appends_new_selected_skills(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.inputs = []

            async def aget_state(self, config):
                del config
                return SimpleNamespace(
                    values={
                        "messages": [],
                        "injected_selected_skills": ["fast-search"],
                    }
                )

            async def astream(self, input_data, stream_mode, config):
                del stream_mode, config
                self.inputs.append(input_data)
                if False:
                    yield None

        async def run() -> FakeAgent:
            agent = FakeAgent()
            log = StreamLog(write=lambda _text: None)
            exit_code = await stream_agent(
                agent,
                "hello",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                selected_skills=["fast-search", "weather"],
                owned_skills=["fast-search", "weather"],
            )
            self.assertEqual(exit_code, 0)
            return agent

        agent = asyncio.run(run())
        messages = agent.inputs[0]["messages"]
        self.assertIsInstance(messages[0], SystemMessage)
        self.assertIsInstance(messages[-1], HumanMessage)
        skill_content = messages[0].content
        self.assertIn("已选技能名称：weather", skill_content)
        self.assertNotIn("已选技能名称：fast-search", skill_content)
        self.assertNotIn("## Session Start Time", skill_content)
        self.assertEqual(len(messages), 2)

    def test_stream_agent_can_append_selected_skills_as_ai_message(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.inputs = []

            async def aget_state(self, config):
                del config
                return SimpleNamespace(values={"messages": []})

            async def astream(self, input_data, stream_mode, config):
                del stream_mode, config
                self.inputs.append(input_data)
                if False:
                    yield None

        async def run() -> FakeAgent:
            agent = FakeAgent()
            log = StreamLog(write=lambda _text: None)
            exit_code = await stream_agent(
                agent,
                "hello",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                selected_skills=["weather"],
                owned_skills=["weather"],
                selected_skill_context_role="ai",
            )
            self.assertEqual(exit_code, 0)
            return agent

        agent = asyncio.run(run())
        messages = agent.inputs[0]["messages"]
        self.assertIsInstance(messages[0], AIMessage)
        self.assertIsInstance(messages[-1], HumanMessage)
        self.assertIn("已选技能名称：weather", messages[0].content)
        self.assertNotIn("## Session Start Time", messages[0].content)
        self.assertEqual(len(messages), 2)

    def test_stream_agent_passes_multimodal_human_message(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.inputs: list[dict[str, object]] = []

            async def aget_state(self, config):
                del config
                return SimpleNamespace(values={"messages": []})

            async def astream(self, input_data, stream_mode, config):
                del stream_mode, config
                self.inputs.append(input_data)
                if False:
                    yield None

        async def run() -> tuple[FakeAgent, list[str]]:
            agent = FakeAgent()
            lines: list[str] = []
            log = StreamLog(write=lines.append)
            exit_code = await stream_agent(
                agent,
                "describe this",
                image_urls=["https://example.com/a.png"],
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
            )
            self.assertEqual(exit_code, 0)
            return agent, lines

        agent, lines = asyncio.run(run())
        human = agent.inputs[0]["messages"][-1]
        self.assertIsInstance(human, HumanMessage)
        self.assertIsInstance(human.content, list)
        self.assertEqual(human.content[0], {"type": "text", "text": "describe this"})
        self.assertEqual(
            human.content[1],
            {"type": "image_url", "image_url": {"url": "https://example.com/a.png"}},
        )
        user_lines = [line for line in lines if line.startswith("[user] ")]
        self.assertEqual(len(user_lines), 1)
        payload = user_lines[0][len("[user] ") :].strip()
        data = json.loads(payload)
        self.assertEqual(data["text"], "describe this")
        self.assertEqual(data["image_urls"], ["https://example.com/a.png"])

    def test_stream_agent_emits_token_usage_event(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.state_calls = 0

            async def aget_state(self, config):
                del config
                self.state_calls += 1
                if self.state_calls == 1:
                    return SimpleNamespace(values={"messages": [], "token_usage": {}})
                return SimpleNamespace(
                    values={
                        "messages": [],
                        "token_usage": {
                            "input_tokens": 100,
                            "output_tokens": 20,
                            "total_tokens": 120,
                            "cache_hit_tokens": 80,
                            "cache_miss_tokens": 20,
                            "cache_write_tokens": 0,
                        },
                    }
                )

            async def astream(self, input_data, stream_mode, config):
                del input_data, stream_mode, config
                yield (
                    "updates",
                    {
                        "model": {
                            "messages": [
                                AIMessage(
                                    content="ok",
                                    id="run-1",
                                    response_metadata={
                                        "token_usage": {
                                            "prompt_tokens": 100,
                                            "completion_tokens": 20,
                                            "total_tokens": 120,
                                            "prompt_cache_hit_tokens": 80,
                                            "prompt_cache_miss_tokens": 20,
                                        }
                                    },
                                )
                            ]
                        }
                    },
                )

        async def run() -> str:
            buffer = io.StringIO()
            log = StreamLog(write=buffer.write)
            exit_code = await stream_agent(
                FakeAgent(),
                "hello",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                model="test-model",
            )
            self.assertEqual(exit_code, 0)
            return buffer.getvalue()

        output = asyncio.run(run())
        usage_line = next(
            line for line in output.splitlines() if line.startswith("[token_usage] ")
        )
        payload = json.loads(usage_line.removeprefix("[token_usage] "))
        self.assertEqual(payload["model"], "test-model")
        self.assertEqual(payload["request"]["input_tokens"], 100)
        self.assertEqual(payload["request"]["cache_hit_tokens"], 80)
        self.assertEqual(payload["session"]["cache_miss_tokens"], 20)

    def test_stream_agent_stops_after_repeated_tool_failures(self) -> None:
        class FakeAgent:
            async def aget_state(self, config):
                del config
                return SimpleNamespace(values={"messages": []})

            async def astream(self, input_data, stream_mode, config):
                del input_data, stream_mode, config
                for index in range(10):
                    call_id = f"call-{index}"
                    yield (
                        "updates",
                        {
                            "model": {
                                "messages": [
                                    AIMessage(
                                        content="",
                                        tool_calls=[
                                            {
                                                "name": "execute",
                                                "args": {"command": "false"},
                                                "id": call_id,
                                            }
                                        ],
                                    )
                                ]
                            }
                        },
                    )
                    yield (
                        "updates",
                        {
                            "tools": {
                                "messages": [
                                    ToolMessage(
                                        content="Error: failed",
                                        tool_call_id=call_id,
                                        name="execute",
                                        status="error",
                                    )
                                ]
                            }
                        },
                    )
                yield (
                    "updates",
                    {"model": {"messages": [AIMessage(content="should not happen")]}},
                )

        async def run() -> str:
            buffer = io.StringIO()
            log = StreamLog(write=buffer.write)
            exit_code = await stream_agent(
                FakeAgent(),
                "hello",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
            )
            self.assertEqual(exit_code, 1)
            return buffer.getvalue()

        output = asyncio.run(run())
        self.assertIn("[error:tool_failures] 工具调用连续失败 10 次", output)
        self.assertIn("[tool_call_stats] ", output)
        self.assertNotIn("should not happen", output)

    def test_tool_failures_are_merged_across_tools(self) -> None:
        stats = ToolCallRunStats(max_consecutive_failures=2)

        first = stats.record_tool_result(
            ToolMessage(
                content="Error: failed",
                tool_call_id="call-1",
                name="execute",
                status="error",
            ),
            "Error: failed",
        )
        second = stats.record_tool_result(
            ToolMessage(
                content="Error: failed",
                tool_call_id="call-2",
                name="read_file",
                status="error",
            ),
            "Error: failed",
        )

        self.assertIsNone(first)
        self.assertIn("工具调用连续失败 2 次", second or "")

    def test_stream_agent_uses_configured_failure_limit(self) -> None:
        class FakeAgent:
            async def aget_state(self, config):
                del config
                return SimpleNamespace(values={"messages": []})

            async def astream(self, input_data, stream_mode, config):
                del input_data, stream_mode, config
                for index in range(2):
                    call_id = f"call-{index}"
                    yield (
                        "updates",
                        {
                            "model": {
                                "messages": [
                                    AIMessage(
                                        content="",
                                        tool_calls=[
                                            {
                                                "name": "execute",
                                                "args": {"command": "false"},
                                                "id": call_id,
                                            }
                                        ],
                                    )
                                ]
                            }
                        },
                    )
                    yield (
                        "updates",
                        {
                            "tools": {
                                "messages": [
                                    ToolMessage(
                                        content="Error: failed",
                                        tool_call_id=call_id,
                                        name="execute",
                                        status="error",
                                    )
                                ]
                            }
                        },
                    )

        async def run() -> str:
            buffer = io.StringIO()
            log = StreamLog(write=buffer.write)
            exit_code = await stream_agent(
                FakeAgent(),
                "hello",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                max_consecutive_tool_failures=2,
            )
            self.assertEqual(exit_code, 1)
            return buffer.getvalue()

        output = asyncio.run(run())
        self.assertIn("[error:tool_failures] 工具调用连续失败 2 次", output)

    def test_reading_new_skill_md_resets_tool_failures(self) -> None:
        stats = ToolCallRunStats(max_consecutive_failures=2)
        first_error = ToolMessage(
            content="Error: failed",
            tool_call_id="call-1",
            name="execute",
            status="error",
        )
        second_error = ToolMessage(
            content="Error: failed",
            tool_call_id="call-2",
            name="execute",
            status="error",
        )

        self.assertIsNone(stats.record_tool_result(first_error, "Error: failed"))
        stats.record_tool_call_context(
            "read_file",
            {"file_path": "/app/skills/weather/SKILL.md"},
        )
        self.assertEqual(stats.consecutive_failures, 0)
        self.assertIsNone(stats.record_tool_result(second_error, "Error: failed"))
        self.assertEqual(stats.consecutive_failures, 1)

    def test_successful_non_execute_tool_does_not_reset_failures(self) -> None:
        stats = ToolCallRunStats(max_consecutive_failures=3)
        error = ToolMessage(
            content="Error: failed",
            tool_call_id="call-1",
            name="execute",
            status="error",
        )
        read_success = ToolMessage(
            content="file content",
            tool_call_id="call-2",
            name="read_file",
        )

        self.assertIsNone(stats.record_tool_result(error, "Error: failed"))
        self.assertIsNone(stats.record_tool_result(read_success, "file content"))
        self.assertEqual(stats.consecutive_failures, 1)

    def test_successful_execute_does_not_reset_failures(self) -> None:
        stats = ToolCallRunStats(max_consecutive_failures=3)
        error = ToolMessage(
            content="Error: failed",
            tool_call_id="call-1",
            name="execute",
            status="error",
        )
        execute_success = ToolMessage(
            content="ok",
            tool_call_id="call-2",
            name="execute",
        )

        self.assertIsNone(stats.record_tool_result(error, "Error: failed"))
        self.assertIsNone(stats.record_tool_result(execute_success, "ok"))
        self.assertEqual(stats.consecutive_failures, 1)

    def test_stream_agent_compresses_and_archives_active_thread(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.states = {
                    "thread-1": {
                        "messages": [
                            HumanMessage(content="u1", id="u1"),
                            AIMessage(content="a1", id="a1"),
                            HumanMessage(content="u2", id="u2"),
                            AIMessage(content="a2", id="a2"),
                            HumanMessage(content="u3", id="u3"),
                            AIMessage(content="a3", id="a3"),
                        ],
                        "last_context_input_tokens": 950,
                        "last_owned_skills_key": "{\"owned\": [\"weather\"], \"selected\": []}",
                    }
                }
                self.inputs = []

            def _thread_id(self, config):
                return (config.get("configurable") or {})["thread_id"]

            async def aget_state(self, config):
                thread_id = self._thread_id(config)
                return SimpleNamespace(values=self.states.get(thread_id, {}))

            async def aupdate_state(self, config, values, as_node=None, task_id=None):
                del as_node, task_id
                thread_id = self._thread_id(config)
                state = dict(self.states.get(thread_id, {}))
                if "messages" in values:
                    state["messages"] = add_messages(
                        state.get("messages", []),
                        values["messages"],
                    )
                for key, value in values.items():
                    if key != "messages":
                        state[key] = value
                self.states[thread_id] = state
                return config

            async def ainvoke(self, input_data, config):
                del input_data, config
                return {"messages": [AIMessage(content="压缩摘要")]}

            async def astream(self, input_data, stream_mode, config):
                del stream_mode, config
                self.inputs.append(input_data)
                if False:
                    yield None

        async def run() -> tuple[FakeAgent, str]:
            agent = FakeAgent()
            buffer = io.StringIO()
            log = StreamLog(write=buffer.write)
            exit_code = await stream_agent(
                agent,
                "current",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                owned_skills=["weather"],
                compression_context_window_tokens=1000,
                compression_threshold_ratio=0.95,
                compression_recent_turns=2,
                compression_summary_max_chars=300,
            )
            self.assertEqual(exit_code, 0)
            return agent, buffer.getvalue()

        agent, output = asyncio.run(run())
        self.assertIn("[conversation_compression:start] ", output)
        self.assertIn("[conversation_compression:done] ", output)
        archive_state = agent.states[_archive_thread_id("thread-1", 1)]
        self.assertGreaterEqual(len(archive_state["messages"]), 7)
        self.assertIn("Conversation archive metadata", archive_state["messages"][0].content)

        active_messages = agent.states["thread-1"]["messages"]
        self.assertEqual(len(active_messages), 1)
        self.assertIsInstance(active_messages[0], SystemMessage)
        compressed_content = active_messages[0].content
        self.assertIn("历史摘要：压缩摘要", compressed_content)
        self.assertIn("最后2轮会话内容：", compressed_content)
        self.assertIn("用户消息：u2", compressed_content)
        self.assertIn("助手回复：a2", compressed_content)
        self.assertIn("用户消息：u3", compressed_content)
        self.assertIn("助手回复：a3", compressed_content)
        self.assertNotIn("第1轮", compressed_content)
        self.assertIn("压缩提示：会话经过压缩，技能列表可能发生过变化", compressed_content)
        self.assertEqual(agent.states["thread-1"]["compression_count"], 1)
        self.assertEqual(
            agent.states["thread-1"]["compression_archives"][0]["thread_id"],
            "thread-1:archive:1",
        )
        self.assertEqual(agent.inputs[0]["messages"], [HumanMessage(content="current")])

    def test_stream_agent_uses_ai_summary_for_vllm_compression(self) -> None:
        class FakeAgent:
            def __init__(self) -> None:
                self.states = {
                    "thread-1": {
                        "messages": [
                            HumanMessage(content="u1", id="u1"),
                            AIMessage(content="a1", id="a1"),
                        ],
                        "last_context_input_tokens": 10,
                        "last_owned_skills_key": "{\"owned\": [\"old\"], \"selected\": []}",
                    }
                }

            def _thread_id(self, config):
                return (config.get("configurable") or {})["thread_id"]

            async def aget_state(self, config):
                return SimpleNamespace(values=self.states.get(self._thread_id(config), {}))

            async def aupdate_state(self, config, values, as_node=None, task_id=None):
                del as_node, task_id
                thread_id = self._thread_id(config)
                state = dict(self.states.get(thread_id, {}))
                if "messages" in values:
                    state["messages"] = add_messages(
                        state.get("messages", []),
                        values["messages"],
                    )
                for key, value in values.items():
                    if key != "messages":
                        state[key] = value
                self.states[thread_id] = state
                return config

            async def ainvoke(self, input_data, config):
                del input_data, config
                return {"messages": [AIMessage(content="摘要")]}

            async def astream(self, input_data, stream_mode, config):
                del input_data, stream_mode, config
                if False:
                    yield None

        async def run() -> FakeAgent:
            agent = FakeAgent()
            log = StreamLog(write=lambda _text: None)
            exit_code = await stream_agent(
                agent,
                "current",
                log=log,
                probe_sandbox=False,
                thread_id="thread-1",
                owned_skills=["new"],
                selected_skill_context_role="ai",
                compression_context_window_tokens=1000,
            )
            self.assertEqual(exit_code, 0)
            return agent

        agent = asyncio.run(run())
        self.assertIsInstance(agent.states["thread-1"]["messages"][0], AIMessage)
        self.assertIn("历史摘要：摘要", agent.states["thread-1"]["messages"][0].content)
        self.assertIn(
            "压缩提示：会话经过压缩，技能列表可能发生过变化",
            agent.states["thread-1"]["messages"][0].content,
        )


if __name__ == "__main__":
    unittest.main()
