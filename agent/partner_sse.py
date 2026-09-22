"""Adapt internal agent SSE events to the partner start/generating/end protocol."""

from __future__ import annotations

import json
import time
from collections.abc import Callable
from typing import Any

from agent.skill_selection import normalize_skill_name

PartnerEmitLineCallback = Callable[[dict[str, Any]], None]

_SKILLS_PREFIX = "/app/skills/"
_SKILL_ARG_KEYS = ("file_path", "path", "command")


def _extract_skill_name_from_path(text: str) -> str | None:
    idx = text.find(_SKILLS_PREFIX)
    if idx < 0:
        return None
    rest = text[idx + len(_SKILLS_PREFIX) :]
    name: list[str] = []
    for ch in rest:
        if ch in '/"\' \t\n\\}':
            break
        name.append(ch)
    skill = "".join(name).strip()
    return skill or None


def _extract_quoted_value(rest: str) -> str:
    if not rest:
        return ""
    quote = rest[0]
    if quote in "\"'":
        index = 1
        while index < len(rest):
            if rest[index] == "\\":
                index += 2
                continue
            if rest[index] == quote:
                return rest[1:index]
            index += 1
        return rest[1:]
    end = len(rest)
    for sep in (",", "}"):
        pos = rest.find(sep)
        if pos >= 0:
            end = min(end, pos)
    return rest[:end].strip()


def _tool_args_payload_complete(payload: str) -> bool:
    text = payload.strip()
    if not text:
        return False
    if not text.startswith("{"):
        return True
    try:
        json.loads(text)
    except json.JSONDecodeError:
        return False
    return True


def _extract_skill_name_from_payload(payload: str) -> str | None:
    if not payload:
        return None

    text = payload.strip()
    if text.startswith("{"):
        try:
            data = json.loads(text)
        except json.JSONDecodeError:
            data = None
        if isinstance(data, dict):
            for key in _SKILL_ARG_KEYS:
                value = data.get(key)
                if isinstance(value, str):
                    skill = _extract_skill_name_from_path(value)
                    if skill:
                        return skill

    for key in _SKILL_ARG_KEYS:
        marker = f"{key}="
        start = 0
        while True:
            idx = payload.find(marker, start)
            if idx < 0:
                break
            value = _extract_quoted_value(payload[idx + len(marker) :].lstrip())
            skill = _extract_skill_name_from_path(value)
            if skill:
                return skill
            start = idx + len(marker)

    return _extract_skill_name_from_path(payload)


_TOOL_CALL_DESCRIPTIONS: dict[str, str] = {
    "execute": "正在执行任务...\n",
    "read_file": "正在读取文件...\n",
    "write_file": "正在写入文件...\n",
    "edit_file": "正在编辑文件...\n",
    "glob": "正在搜索文件...\n",
    "grep": "正在检索文件内容...\n",
    "ls": "正在列出目录...\n",
    "write_todos": "正在更新任务计划...\n",
    "write_todo": "正在更新任务计划...\n",
    "todo": "正在更新任务计划...\n",
    "python": "正在运行 Python 脚本...\n",
    "bash": "正在执行 Shell 命令...\n",
}

_TOOL_RESULT_DESCRIPTIONS: dict[str, str] = {
    "execute": "任务执行完成\n",
    "read_file": "文件读取完成\n",
    "write_file": "文件写入完成\n",
    "edit_file": "文件编辑完成\n",
    "glob": "文件搜索完成\n",
    "grep": "文件检索完成\n",
    "ls": "目录列出完成\n",
    "write_todos": "任务计划已更新\n",
    "write_todo": "任务计划已更新\n",
    "todo": "任务计划已更新\n",
}

_TOOL_NAME_CN: dict[str, str] = {
    "execute": "执行任务",
    "read_file": "读取文件",
    "write_file": "写入文件",
    "edit_file": "编辑文件",
    "glob": "搜索文件",
    "grep": "检索文件内容",
    "ls": "列出目录",
    "write_todos": "更新任务计划",
    "write_todo": "更新任务计划",
    "todo": "更新任务计划",
}

_TODO_STATUS_PREFIX: dict[str, str] = {
    "completed": "完成",
    "done": "完成",
    "in_progress": "正在",
    "doing": "正在",
    "pending": "即将",
    "todo": "即将",
}

_DROPPED_EVENTS = frozenset(
    {
        "user",
        "done",
        "tool_call_stats",
    }
)

THINK_DEEPLY_OPEN = "<think_deeply>"
THINK_DEEPLY_CLOSE = "</think_deeply>"


def format_partner_stream_line(body: dict[str, Any]) -> str:
    """Format one partner SSE ``data:`` line."""
    return f"data: {json.dumps(body, ensure_ascii=False)}\n\n"


def _tool_name(event_name: str) -> str:
    _, _, tool = event_name.partition(":")
    return tool or event_name


def _looks_like_compact_todo_item(part: str) -> bool:
    part = part.strip()
    if part == "...":
        return True
    if part.startswith("removed "):
        _, _, status = part.rpartition(":")
        return status.strip() in _TODO_STATUS_PREFIX
    _, _, status = part.rpartition(":")
    return status.strip() in _TODO_STATUS_PREFIX


def _split_compact_todo_items(inner: str) -> list[str]:
    raw_parts = inner.split(", ")
    items: list[str] = []
    buffer = ""
    for part in raw_parts:
        candidate = f"{buffer}, {part}".strip(", ") if buffer else part
        if _looks_like_compact_todo_item(candidate):
            items.append(candidate)
            buffer = ""
        else:
            buffer = candidate
    if buffer:
        items.append(buffer)
    return items


def _format_compact_todo_item(item: str) -> str | None:
    item = item.strip()
    if not item or item == "...":
        return None
    if item.startswith("removed "):
        removed = item[len("removed ") :]
        content, _, _status = removed.rpartition(":")
        content = content.strip()
        return f"已移除{content}" if content else None
    content, _, status = item.rpartition(":")
    content = content.strip()
    status = status.strip()
    if not content:
        return None
    prefix = _TODO_STATUS_PREFIX.get(status, "即将")
    return f"{prefix}{content}"


def _format_todo_result_message(payload: str) -> str | None:
    text = payload.strip()
    if not text or text == "Todo list unchanged.":
        return None

    prefix = "Updated todo list to "
    if not text.startswith(prefix):
        return None

    list_part = text[len(prefix) :].strip()
    if not list_part.startswith("[") or not list_part.endswith("]"):
        return None

    inner = list_part[1:-1].strip()
    if not inner:
        return None

    parts: list[str] = []
    for item in _split_compact_todo_items(inner):
        formatted = _format_compact_todo_item(item)
        if formatted:
            parts.append(formatted)

    if not parts:
        return None
    return "，".join(parts) + "\n"


def _resolve_skill_display_label(
    skill_name: str,
    skill_display_names: dict[str, str] | None,
) -> str:
    if not skill_display_names:
        return skill_name
    display = skill_display_names.get(normalize_skill_name(skill_name))
    if display:
        return display
    return skill_name


def describe_tool_call(
    event_name: str,
    payload: str = "",
    *,
    skill_name: str | None = None,
    skill_display_names: dict[str, str] | None = None,
) -> str:
    tool = _tool_name(event_name)
    resolved_skill = skill_name or _extract_skill_name_from_payload(payload)
    if resolved_skill:
        label = _resolve_skill_display_label(resolved_skill, skill_display_names)
        if tool == "read_file":
            return f"正在读取{label}技能信息\n"
        if tool == "execute":
            return f"正在执行{label}技能\n"
    tool_label = _TOOL_NAME_CN.get(tool, tool)
    return _TOOL_CALL_DESCRIPTIONS.get(tool, f"正在调用工具：{tool_label}\n")


def describe_tool_result(
    event_name: str,
    payload: str = "",
    *,
    skill_name: str | None = None,
    skill_display_names: dict[str, str] | None = None,
) -> str:
    tool = _tool_name(event_name)
    if tool in {"write_todos", "write_todo", "todo"}:
        todo_progress = _format_todo_result_message(payload)
        if todo_progress:
            return todo_progress
    if skill_name:
        label = _resolve_skill_display_label(skill_name, skill_display_names)
        if tool == "read_file":
            return f"{label}技能信息读取完成\n"
        if tool == "execute":
            return f"{label}技能执行完成\n"
    tool_label = _TOOL_NAME_CN.get(tool, tool)
    return _TOOL_RESULT_DESCRIPTIONS.get(tool, f"工具 {tool_label} 已完成\n")


class PartnerSseAdapter:
    """Translate internal stream events into partner SSE payloads."""

    def __init__(
        self,
        emit_line: PartnerEmitLineCallback,
        *,
        feedback_id: str,
        conversation_id: str,
        question_id: str,
        model_name: str,
        skill_display_names: dict[str, str] | None = None,
    ) -> None:
        self._emit_line = emit_line
        self._feedback_id = feedback_id
        self._conversation_id = conversation_id
        self._question_id = question_id
        self._model_name = model_name.strip() or "unknown"
        self._skill_display_names = skill_display_names
        self._started = False
        self._ended = False
        self._tool_call_emitted: set[str] = set()
        self._tool_call_payload_acc: dict[str, str] = {}
        self._pending_skill_names: dict[str, str] = {}
        self._execute_result_emitted = False
        self._token_total = 0
        self._token_usage_payload: dict[str, Any] | None = None
        self._last_generating_source = ""
        self._last_generating_ended_with_newline = True
        self._thinking_open = False

    @property
    def started(self) -> bool:
        return self._started

    @property
    def ended(self) -> bool:
        return self._ended

    def _ensure_start(self) -> None:
        if self._started:
            return
        self._started = True
        self._emit_line(
            {
                "type": "start",
                "time": int(time.time()),
                "feedback_id": self._feedback_id,
                "question_id": self._question_id,
                "conversation_id": self._conversation_id,
            }
        )

    def _emit_generating(
        self,
        content: str,
        *,
        source: str = "",
        sse_type: str = "generating",
    ) -> None:
        self._ensure_start()
        self._emit_line(
            {
                "type": sse_type,
                "feedback_id": self._feedback_id,
                "conversation_id": self._conversation_id,
                "content": content,
                "content_type": "text",
            }
        )
        self._last_generating_source = source
        self._last_generating_ended_with_newline = content.endswith("\n")

    def _close_thinking(self) -> None:
        if not self._thinking_open:
            return
        self._thinking_open = False
        self._emit_generating(THINK_DEEPLY_CLOSE, source="assistant_thinking")

    def _emit_thinking_generating(self, content: str) -> None:
        if not content:
            return
        if not self._thinking_open:
            self._thinking_open = True
            self._emit_generating(THINK_DEEPLY_OPEN, source="assistant_thinking")
        self._emit_generating(content, source="assistant_thinking")

    def _format_tool_call_content(self, content: str) -> str:
        if (
            self._last_generating_source == "assistant"
            and not self._last_generating_ended_with_newline
            and not content.startswith("\n")
        ):
            return "\n" + content
        return content

    def _emit_tool_call_caption(self, event_name: str) -> None:
        if event_name in self._tool_call_emitted:
            return
        tool = _tool_name(event_name)
        full_payload = self._tool_call_payload_acc.get(tool, "")
        skill_name = _extract_skill_name_from_payload(full_payload)
        if skill_name and tool in {"read_file", "execute"}:
            self._pending_skill_names[tool] = skill_name
        self._tool_call_emitted.add(event_name)
        content = self._format_tool_call_content(
            describe_tool_call(
                event_name,
                full_payload,
                skill_name=skill_name,
                skill_display_names=self._skill_display_names,
            )
        )
        self._emit_generating(content, source="tool_call", sse_type="caption")

    def _handle_tool_call_event(self, name: str, payload: str) -> None:
        self._ensure_start()
        if name in self._tool_call_emitted:
            return
        tool = _tool_name(name)
        if tool == "execute":
            self._execute_result_emitted = False
        self._tool_call_payload_acc[tool] = (
            self._tool_call_payload_acc.get(tool, "") + payload
        )
        full_payload = self._tool_call_payload_acc[tool]
        if tool in {"read_file", "execute"}:
            if not _tool_args_payload_complete(full_payload):
                return
        self._emit_tool_call_caption(name)

    def _resolved_model_name(self) -> str:
        if self._token_usage_payload is not None:
            model = self._token_usage_payload.get("model")
            if isinstance(model, str) and model.strip():
                return model.strip()
        return self._model_name

    def _record_token_usage(self, payload: str) -> None:
        try:
            data = json.loads(payload)
        except json.JSONDecodeError:
            return
        if not isinstance(data, dict):
            return
        self._token_usage_payload = data
        request = data.get("request")
        if not isinstance(request, dict):
            return
        total = request.get("total_tokens", 0)
        if isinstance(total, (int, float)) and total > 0:
            self._token_total = int(total)

    def _emit_token_usage(self) -> None:
        if self._token_usage_payload is None:
            return
        body: dict[str, Any] = {
            "type": "token_usage",
            "time": int(time.time()),
            "feedback_id": self._feedback_id,
            "question_id": self._question_id,
            "conversation_id": self._conversation_id,
            "request": self._token_usage_payload.get("request", {}),
            "session": self._token_usage_payload.get("session", {}),
        }
        model = self._token_usage_payload.get("model")
        if isinstance(model, str) and model.strip():
            body["model"] = model.strip()
        thread_id = self._token_usage_payload.get("thread_id")
        if isinstance(thread_id, str) and thread_id.strip():
            body["thread_id"] = thread_id.strip()
        self._emit_line(body)

    def on_internal_event(self, name: str, payload: str = "") -> None:
        if self._ended:
            return

        if name in _DROPPED_EVENTS:
            return

        if name == "token_usage":
            self._record_token_usage(payload)
            return

        if name.startswith("debug:"):
            return

        if name.startswith("conversation_compression:"):
            return

        if name == "assistant_thinking":
            if payload:
                self._emit_thinking_generating(payload)
            return

        if name == "assistant":
            self._close_thinking()
            if payload:
                self._emit_generating(payload, source="assistant")
            return

        if name.startswith("tool_call:"):
            self._close_thinking()
            self._handle_tool_call_event(name, payload)
            return

        if name.startswith("tool_result:"):
            self._close_thinking()
            self._ensure_start()
            tool = _tool_name(name)
            tool_call_name = f"tool_call:{tool}"
            if (
                tool_call_name not in self._tool_call_emitted
                and self._tool_call_payload_acc.get(tool)
            ):
                self._emit_tool_call_caption(tool_call_name)
            if tool == "execute":
                if self._execute_result_emitted:
                    self._tool_call_payload_acc.pop(tool, None)
                    return
                self._execute_result_emitted = True
            elif tool in {"write_todos", "write_todo", "todo"}:
                if payload.strip() == "Todo list unchanged.":
                    self._tool_call_emitted.discard(tool_call_name)
                    self._tool_call_payload_acc.pop(tool, None)
                    return
            self._tool_call_emitted.discard(tool_call_name)
            self._tool_call_payload_acc.pop(tool, None)
            skill_name = self._pending_skill_names.pop(tool, None)
            self._emit_generating(
                describe_tool_result(
                    name,
                    payload,
                    skill_name=skill_name,
                    skill_display_names=self._skill_display_names,
                ),
                source="tool_result",
                sse_type="caption",
            )
            return

        if name.startswith("error"):
            self._close_thinking()
            message = payload.strip() or name
            if len(message) > 200:
                message = message[:200]
            self._emit_generating(f"发生错误：{message}", source="error")
            return

        if name in {"stdout", "stderr"}:
            return

    def finish(self) -> None:
        if self._ended:
            return
        self._ended = True
        self._close_thinking()
        if not self._started:
            self._ensure_start()
        self._emit_token_usage()
        self._emit_line(
            {
                "type": "end",
                "time": int(time.time()),
                "feedback_id": self._feedback_id,
                "question_id": self._question_id,
                "conversation_id": self._conversation_id,
                "token_total": {self._resolved_model_name(): self._token_total},
            }
        )


def make_partner_on_event(
    queue_put: Callable[[str], None],
    *,
    feedback_id: str,
    conversation_id: str,
    question_id: str,
    model_name: str,
    skill_display_names: dict[str, str] | None = None,
) -> tuple[PartnerSseAdapter, Callable[[str, str], None]]:
    """Return adapter and callback suitable for ``SseStreamLog``."""

    def emit_line(body: dict[str, Any]) -> None:
        queue_put(format_partner_stream_line(body))

    adapter = PartnerSseAdapter(
        emit_line,
        feedback_id=feedback_id,
        conversation_id=conversation_id,
        question_id=question_id,
        model_name=model_name,
        skill_display_names=skill_display_names,
    )
    return adapter, adapter.on_internal_event
