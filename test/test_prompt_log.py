"""Tests for LLM input debug formatting."""

from __future__ import annotations

import io
import json
import uuid

from langchain_core.messages import AIMessage, HumanMessage, SystemMessage, ToolMessage

from prompt_log import (
    SystemPromptLogHandler,
    format_llm_input_delta,
    format_llm_input_for_debug,
)
from shared.stream_log import StreamLog


def test_format_llm_input_for_debug_splits_system_and_messages() -> None:
    payload = format_llm_input_for_debug(
        [
            SystemMessage(content="Base instructions"),
            HumanMessage(content="Draw a chart"),
            AIMessage(content="", tool_calls=[]),
            ToolMessage(content="ok", tool_call_id="call-1", name="execute"),
        ]
    )

    assert payload["system_prompt"] == "Base instructions"
    assert len(payload["messages"]) == 3
    assert payload["messages"][0] == {
        "type": "HumanMessage",
        "content": "Draw a chart",
    }
    assert payload["messages"][2]["type"] == "ToolMessage"
    assert payload["messages"][2]["name"] == "execute"
    assert payload["messages"][2]["tool_call_id"] == "call-1"


def test_format_llm_input_for_debug_includes_image_urls() -> None:
    payload = format_llm_input_for_debug(
        [
            SystemMessage(content="Base"),
            HumanMessage(
                content=[
                    {"type": "text", "text": "描述图片"},
                    {
                        "type": "image_url",
                        "image_url": {"url": "https://example.com/a.png"},
                    },
                ]
            ),
        ]
    )

    assert payload["messages"] == [
        {
            "type": "HumanMessage",
            "content": "描述图片",
            "image_urls": ["https://example.com/a.png"],
        }
    ]


def test_format_llm_input_for_debug_joins_multiple_system_blocks() -> None:
    payload = format_llm_input_for_debug(
        [
            SystemMessage(
                content=[
                    {"type": "text", "text": "Part A"},
                    {"type": "text", "text": "Part B"},
                ]
            ),
            HumanMessage(content="hi"),
        ]
    )

    assert payload["system_prompt"] == "Part A\n\nPart B"
    assert payload["messages"] == [{"type": "HumanMessage", "content": "hi"}]


def test_format_llm_input_for_debug_keeps_later_system_messages_separate() -> None:
    payload = format_llm_input_for_debug(
        [
            SystemMessage(content="Base instructions"),
            SystemMessage(content="Selected Skill Context"),
            HumanMessage(content="hi"),
        ]
    )

    assert payload["system_prompt"] == "Base instructions"
    assert payload["messages"] == [
        {"type": "SystemMessage", "content": "Selected Skill Context"},
        {"type": "HumanMessage", "content": "hi"},
    ]


def test_format_llm_input_delta_first_call_is_full() -> None:
    current = {
        "system_prompt": "sys",
        "messages": [{"type": "HumanMessage", "content": "hi"}],
    }
    payload = format_llm_input_delta(current, previous=None)

    assert payload["mode"] == "full"
    assert payload["system_prompt"] == "sys"
    assert payload["messages"] == current["messages"]


def test_format_llm_input_delta_second_call_only_new_messages() -> None:
    previous = {
        "system_prompt": "sys",
        "messages": [
            {"type": "HumanMessage", "content": "hi"},
            {"type": "AIMessage", "content": "", "tool_calls": [{"name": "read_file"}]},
        ],
    }
    current = {
        "system_prompt": "sys",
        "messages": [
            *previous["messages"],
            {"type": "ToolMessage", "content": "skill text", "name": "read_file"},
        ],
    }

    payload = format_llm_input_delta(current, previous=previous)

    assert payload["mode"] == "delta"
    assert payload["system_prompt_unchanged"] is True
    assert payload["new_message_count"] == 1
    assert payload["total_message_count"] == 3
    assert payload["new_messages"][0]["type"] == "ToolMessage"


def test_format_llm_input_delta_system_prompt_append() -> None:
    previous = {
        "system_prompt": "base",
        "messages": [{"type": "HumanMessage", "content": "hi"}],
    }
    current = {
        "system_prompt": "base\n\nextra",
        "messages": previous["messages"],
    }

    payload = format_llm_input_delta(current, previous=previous)

    assert payload["system_prompt_unchanged"] is False
    assert payload["system_prompt_added"] == "extra"
    assert payload["new_messages"] == []


def test_system_prompt_log_handler_emits_incremental_events() -> None:
    buffer = io.StringIO()
    log = StreamLog(write=buffer.write, debug=True, debug_max_output_chars=-1)
    handler = SystemPromptLogHandler(log)

    handler.on_chat_model_start(
        {},
        [[SystemMessage(content="sys"), HumanMessage(content="user")]],
        run_id=uuid.uuid4(),
    )
    handler.on_chat_model_start(
        {},
        [
            [
                SystemMessage(content="sys"),
                HumanMessage(content="user"),
                AIMessage(content="", tool_calls=[{"name": "execute", "args": {}, "id": "1"}]),
                ToolMessage(content="done", tool_call_id="1", name="execute"),
            ]
        ],
        run_id=uuid.uuid4(),
    )

    output = buffer.getvalue()
    assert "[debug:llm_input#1]" in output
    assert "[debug:llm_input#2]" in output

    second_payload = output.split("[debug:llm_input#2] ", 1)[1]
    parsed = json.loads(second_payload.strip())
    assert parsed["mode"] == "delta"
    assert parsed["new_message_count"] == 2
    assert parsed["system_prompt_unchanged"] is True


def main() -> int:
    test_format_llm_input_for_debug_splits_system_and_messages()
    test_format_llm_input_for_debug_includes_image_urls()
    test_format_llm_input_for_debug_joins_multiple_system_blocks()
    test_format_llm_input_for_debug_keeps_later_system_messages_separate()
    test_format_llm_input_delta_first_call_is_full()
    test_format_llm_input_delta_second_call_only_new_messages()
    test_format_llm_input_delta_system_prompt_append()
    test_system_prompt_log_handler_emits_incremental_events()
    print("[ok] prompt_log tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
