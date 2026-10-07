"""Agent stream execution with optional debug logging."""

from __future__ import annotations

import json
import logging
import os
import re
from contextlib import nullcontext
from datetime import datetime
from typing import Any

from langchain_core.messages import (
    AIMessage,
    AIMessageChunk,
    BaseMessage,
    HumanMessage,
    SystemMessage,
    ToolMessage,
    RemoveMessage,
)
from langgraph.graph.message import REMOVE_ALL_MESSAGES

from agent.skill_selection import selection_key
from agent.local_command_sandbox import (
    LocalCommandSandbox,
    current_time_tool_footer,
    is_sandbox_unavailable_message,
)
from agent.skill_access import agent_request_scope, get_skill_access
from gateway.api_request_log import api_request_log_context, api_request_logging_enabled
from prompt_log import build_prompt_log_callbacks
from agent.skill_catalog import DEFAULT_SKILLS_DIR, skill_md_path
from shared.stream_log import StreamLog, debug_enabled, format_tool_args
from agent.system_prompt_middleware import system_prompt_scope
from agent.token_usage import (
    add_token_usage,
    diff_token_usage,
    empty_token_usage,
    extract_token_usage,
    has_token_usage,
    normalize_token_usage,
    token_usage_message_key,
)

logger = logging.getLogger(__name__)
MAX_SELECTED_SKILLS = 5
SELECTED_SKILL_MARKER_RE = re.compile(
    r"^(?:Selected-Skill-Name|已选技能名称)[:：]\s*(.+?)\s*$",
    re.MULTILINE,
)
MAX_CONSECUTIVE_TOOL_FAILURES = 10


def _normalize_tool_call_chunk(chunk: dict[str, Any]) -> dict[str, Any]:
    """Normalize provider tool call chunks for ``ToolCallChunkStreamer``."""
    normalized = dict(chunk)
    args = normalized.get("args")
    if isinstance(args, dict):
        normalized["args"] = json.dumps(args, ensure_ascii=False)
    elif args is not None and not isinstance(args, str):
        normalized["args"] = str(args)
    return normalized


def _collect_tool_call_chunks(token: AIMessageChunk | AIMessage) -> list[dict[str, Any]]:
    """Collect tool call chunks from ``tool_call_chunks`` or message content blocks."""
    raw = getattr(token, "tool_call_chunks", None) or []
    if raw:
        return [_normalize_tool_call_chunk(chunk) for chunk in raw if isinstance(chunk, dict)]

    blocks: list[Any] = []
    content = getattr(token, "content", None)
    if isinstance(content, list):
        blocks.extend(content)
    try:
        blocks.extend(getattr(token, "content_blocks", []) or [])
    except Exception:  # noqa: BLE001
        pass

    chunks: list[dict[str, Any]] = []
    for block in blocks:
        if not isinstance(block, dict):
            continue
        block_type = block.get("type")
        if block_type not in {"tool_call_chunk", "tool_call"}:
            continue
        chunk: dict[str, Any] = {
            "name": block.get("name"),
            "args": block.get("args"),
            "id": block.get("id"),
            "index": block.get("index"),
        }
        chunks.append(_normalize_tool_call_chunk(chunk))
    return chunks


def _extract_text(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts: list[str] = []
        for block in content:
            if isinstance(block, str):
                parts.append(block)
            elif isinstance(block, dict) and block.get("type") == "text":
                parts.append(str(block.get("text", "")))
        return "".join(parts)
    return str(content) if content else ""


_REASONING_BLOCK_TYPES = frozenset(
    {"reasoning", "thinking", "reasoning_content", "thought"}
)


def _reasoning_block_text(block: dict[str, Any]) -> str:
    for key in ("text", "reasoning", "content", "summary"):
        value = block.get(key)
        if isinstance(value, str) and value:
            return value
    return ""


def _extract_reasoning_text(content: Any) -> str:
    if isinstance(content, list):
        parts: list[str] = []
        for block in content:
            if isinstance(block, dict) and block.get("type") in _REASONING_BLOCK_TYPES:
                parts.append(_reasoning_block_text(block))
        return "".join(parts)
    return ""


def _extract_reasoning_from_chunk(token: AIMessageChunk | AIMessage) -> str:
    candidates: list[str] = []
    content = getattr(token, "content", "")
    reasoning = _extract_reasoning_text(content)
    if reasoning:
        candidates.append(reasoning)

    try:
        for block in getattr(token, "content_blocks", []) or []:
            if not isinstance(block, dict):
                continue
            if block.get("type") in _REASONING_BLOCK_TYPES:
                text = _reasoning_block_text(block)
                if text:
                    candidates.append(text)
    except Exception:  # noqa: BLE001
        pass

    additional = getattr(token, "additional_kwargs", None) or {}
    if isinstance(additional, dict):
        for key in ("reasoning_content", "reasoning", "thinking"):
            value = additional.get(key)
            if isinstance(value, str) and value:
                candidates.append(value)
            elif isinstance(value, dict):
                text = _reasoning_block_text(value)
                if text:
                    candidates.append(text)

    unique: list[str] = []
    for candidate in candidates:
        if candidate and candidate not in unique:
            unique.append(candidate)
    return "".join(unique)


def build_user_message_content(text: str, image_urls: list[str]) -> str | list[dict[str, Any]]:
    """Build HumanMessage content: plain str without images, multimodal blocks otherwise."""
    if not image_urls:
        return text
    blocks: list[dict[str, Any]] = []
    if text:
        blocks.append({"type": "text", "text": text})
    for url in image_urls:
        blocks.append({"type": "image_url", "image_url": {"url": url}})
    return blocks


def format_user_sse_payload(text: str, image_urls: list[str]) -> str:
    """Serialize the user SSE event payload (plain text or JSON when images are present)."""
    if not image_urls:
        return text
    return json.dumps({"text": text, "image_urls": image_urls}, ensure_ascii=False)


def _message_key(message: BaseMessage) -> str:
    if isinstance(message, ToolMessage):
        tool_call_id = getattr(message, "tool_call_id", None)
        if tool_call_id:
            return f"tool_result:{tool_call_id}"
    message_id = getattr(message, "id", None)
    if message_id:
        return str(message_id)
    return repr(
        (
            type(message).__name__,
            _extract_text(getattr(message, "content", "")),
            getattr(message, "tool_call_id", None),
        )
    )


def _normalize_tool_args(args: Any) -> Any:
    if isinstance(args, str):
        try:
            return json.loads(args)
        except json.JSONDecodeError:
            return args
    return args


def _tool_call_key(call: dict[str, Any]) -> str:
    call_id = call.get("id")
    if call_id:
        return str(call_id)
    name = call.get("name", "unknown")
    args = _normalize_tool_args(call.get("args", call.get("arguments", {})))
    return repr((name, args))


def _limited_selected_skills(selected_skills: list[str] | None) -> list[str]:
    """Return selected skill names capped to the amount injected into context."""
    if not selected_skills:
        return []
    return [str(name) for name in selected_skills[:MAX_SELECTED_SKILLS]]


def _read_selected_skill_content(skill_name: str) -> str:
    """Read a selected skill's SKILL.md from the local catalog."""
    scope = get_skill_access()
    disk_name = scope.disk_folder_for(skill_name) if scope is not None else skill_name
    skill_path = (DEFAULT_SKILLS_DIR / disk_name / "SKILL.md").resolve()
    skills_root = DEFAULT_SKILLS_DIR.resolve()
    try:
        skill_path.relative_to(skills_root)
    except ValueError:
        return f"Error: selected skill path is outside skills directory: {skill_name}"
    if not skill_path.is_file():
        return f"Error: selected skill SKILL.md not found: {skill_name}"
    return skill_path.read_text(encoding="utf-8")


def _build_selected_skill_prompt_append(
    selected_skills: list[str] | None,
) -> str:
    """Build transient system prompt text for selected skill documents."""
    limited = _limited_selected_skills(selected_skills)
    if not limited:
        return ""

    skill_names = ", ".join(limited)
    parts: list[str] = [
        "## 已选技能上下文",
        "",
        "用户为本请求选择了以下技能。其 SKILL.md 文档已预加载为对话系统上下文。",
        f"相关时请直接按这些说明执行。不要再次对 {skill_names} 的 SKILL.md 调用 "
        f"read_file。",
        "提示中的文件均位于技能目录内。在使用所选技能之前，不要调用 glob、ls、grep "
        "或 read_file 去检查这些已选技能目录、脚本或辅助文件。",
        "仅当先前的 execute/工具步骤失败，且需要文件内容来调试或修复该失败时，"
        "才检查这些已选技能目录内的支持文件。",
    ]
    for skill_name in limited:
        file_path = skill_md_path("/app/skills/", skill_name)
        content = _read_selected_skill_content(skill_name)
        parts.extend(
            [
                "",
                f"### 技能：{skill_name}",
                f"已选技能名称：{skill_name}",
                f"路径：{file_path}",
                "",
                content,
            ]
        )
    parts.extend(["", current_time_tool_footer()])
    return "\n".join(parts)


async def _checkpoint_values(agent: Any, config: dict[str, Any] | None) -> dict[str, Any]:
    """Return checkpointed state values for the configured thread."""
    if not config:
        return {}
    aget_state = getattr(agent, "aget_state", None)
    if not callable(aget_state):
        return {}
    try:
        state = await aget_state(config)
    except Exception as exc:  # noqa: BLE001
        logger.debug("Could not inspect agent checkpoint state: %s", exc)
        return {}
    values = getattr(state, "values", {}) or {}
    return dict(values)


async def _checkpoint_messages(agent: Any, config: dict[str, Any] | None) -> list[Any]:
    """Return checkpointed messages for the configured thread."""
    values = await _checkpoint_values(agent, config)
    messages = values.get("messages", []) or []
    return list(messages)


def _injected_selected_skill_names(messages: list[Any]) -> set[str]:
    """Parse selected skill markers already persisted in conversation messages."""
    injected: set[str] = set()
    for message in messages:
        if not isinstance(message, SystemMessage):
            continue
        content = _extract_text(getattr(message, "content", ""))
        injected.update(match.strip() for match in SELECTED_SKILL_MARKER_RE.findall(content))
    return injected


def _state_injected_selected_skill_names(values: dict[str, Any]) -> set[str]:
    """Return selected skill names persisted in checkpoint state."""
    raw = values.get("injected_selected_skills") or []
    return {str(name) for name in raw}


def _owned_skills_key(owned_skills: list[str] | None) -> str:
    """Return stable key for owned skill changes."""
    return selection_key(list(owned_skills or []), [])


def _compression_threshold_reached(
    *,
    context_window_tokens: int | None,
    threshold_ratio: float,
    last_input_tokens: Any,
) -> bool:
    """Return whether the previous request reached the compression threshold."""
    if not context_window_tokens:
        return False
    try:
        tokens = int(last_input_tokens or 0)
    except (TypeError, ValueError):
        return False
    return tokens >= int(context_window_tokens * threshold_ratio)


def _compression_reasons(
    values: dict[str, Any],
    *,
    owned_skills: list[str] | None,
    context_window_tokens: int | None,
    threshold_ratio: float,
) -> list[str]:
    """Return reasons that should trigger conversation compression."""
    reasons: list[str] = []
    if _compression_threshold_reached(
        context_window_tokens=context_window_tokens,
        threshold_ratio=threshold_ratio,
        last_input_tokens=values.get("last_context_input_tokens"),
    ):
        reasons.append("token_threshold")

    current_owned_key = _owned_skills_key(owned_skills)
    previous_owned_key = values.get("last_owned_skills_key")
    if previous_owned_key and previous_owned_key != current_owned_key:
        reasons.append("owned_skills_changed")
    return reasons


def _summary_prompt(max_chars: int) -> str:
    return (
        "请基于以上完整对话，生成压缩摘要。保留：目标、已确认事实、"
        f"未完成事项、偏好与约束。控制在{max_chars}字内。不要调用工具。"
    )


def _coerce_summary_text(result: Any, max_chars: int) -> str:
    """Extract summary text from an agent invocation result."""
    messages = result.get("messages") if isinstance(result, dict) else None
    if isinstance(messages, list) and messages:
        for message in reversed(messages):
            if isinstance(message, AIMessage):
                text = _extract_text(message.content).strip()
                if text:
                    return text[:max_chars]
    text = _extract_text(getattr(result, "content", result)).strip()
    return (text or "无可用历史摘要。")[:max_chars]


def _message_without_tool_calls(message: BaseMessage) -> BaseMessage:
    """Return a safe message copy for compressed history."""
    content = _extract_text(getattr(message, "content", ""))
    if isinstance(message, HumanMessage):
        return HumanMessage(content=content)
    if isinstance(message, AIMessage):
        return AIMessage(content=content)
    if isinstance(message, SystemMessage):
        return SystemMessage(content=content)
    return message


def _recent_user_assistant_turns_text(messages: list[Any], max_turns: int) -> str:
    """Return the last N user/assistant pairs as one compressed text block."""
    turns: list[tuple[HumanMessage, AIMessage]] = []
    pending_user: HumanMessage | None = None
    for message in messages:
        if isinstance(message, HumanMessage):
            pending_user = HumanMessage(content=_extract_text(message.content))
        elif isinstance(message, AIMessage) and pending_user is not None:
            content = _extract_text(message.content).strip()
            if content:
                turns.append((pending_user, AIMessage(content=content)))
                pending_user = None
    selected = turns[-max_turns:]
    parts: list[str] = []
    for user_message, assistant_message in selected:
        parts.extend(
            [
                f"用户消息：{_extract_text(user_message.content).strip()}",
                f"助手回复：{_extract_text(assistant_message.content).strip()}",
            ]
        )
    return "\n".join(parts)


def _compressed_summary_message(
    summary: str,
    *,
    role: str,
    recent_turns_text: str,
    recent_turns: int,
) -> BaseMessage:
    content = "\n\n".join(
        [
            f"历史摘要：{summary.strip()}",
            f"最后{recent_turns}轮会话内容：\n{recent_turns_text.strip() or '无'}",
            "压缩提示：会话经过压缩，技能列表可能发生过变化，以系统提到的技能为准。",
        ]
    )
    if role == "ai":
        return AIMessage(content=content)
    return SystemMessage(content=content)


def _archive_thread_id(thread_id: str, index: int) -> str:
    return f"{thread_id}:archive:{index}"


def _archive_metadata_message(
    *,
    source_thread_id: str,
    archive_index: int,
    reasons: list[str],
    created_at: str,
) -> SystemMessage:
    payload = {
        "source_thread_id": source_thread_id,
        "archive_index": archive_index,
        "reasons": reasons,
        "created_at": created_at,
    }
    return SystemMessage(
        content="Conversation archive metadata:\n"
        + json.dumps(payload, ensure_ascii=False, sort_keys=True)
    )


async def _summarize_checkpoint_messages(
    agent: Any,
    messages: list[Any],
    *,
    thread_id: str,
    config: dict[str, Any] | None,
    max_chars: int,
) -> str:
    summary_config = dict(config or {})
    configurable = dict(summary_config.get("configurable") or {})
    configurable["thread_id"] = f"{thread_id}:compression-summary"
    summary_config["configurable"] = configurable
    result = await agent.ainvoke(
        {
            "messages": [
                *[
                    _message_without_tool_calls(m)
                    for m in messages
                    if isinstance(m, BaseMessage) and not isinstance(m, ToolMessage)
                ],
                HumanMessage(content=_summary_prompt(max_chars)),
            ]
        },
        summary_config,
    )
    return _coerce_summary_text(result, max_chars)


_STATE_UPDATE_AS_NODES: tuple[str | None, ...] = (
    None,
    "model",
    "SystemPromptMiddleware.after_model",
    "tools",
)


async def _aupdate_agent_state(
    agent: Any,
    config: dict[str, Any],
    update: dict[str, Any],
) -> None:
    """Persist checkpoint values, retrying with ``as_node`` when required.

    After a debug-fork checkpoint duplicate, LangGraph may accept
    ``aupdate_state`` without ``as_node`` but silently drop private channels
    (and sometimes message replaces). Prefer an explicit writer node when the
    first attempt does not stick.
    """
    last_error: Exception | None = None
    for as_node in _STATE_UPDATE_AS_NODES:
        try:
            if as_node is None:
                await agent.aupdate_state(config, update)
            else:
                await agent.aupdate_state(config, update, as_node=as_node)
        except Exception as exc:  # noqa: BLE001
            last_error = exc
            continue
        # Verify non-message channels when present; message-only updates are
        # checked by callers that care about length.
        extra_keys = [key for key in update if key != "messages"]
        if not extra_keys:
            return
        try:
            state = await agent.aget_state(config)
            values = dict(getattr(state, "values", None) or {})
        except Exception:  # noqa: BLE001
            return
        if all(values.get(key) == update.get(key) for key in extra_keys):
            return
        last_error = RuntimeError(
            "aupdate_state did not persist keys: " + ", ".join(extra_keys)
        )
    if last_error is not None:
        raise last_error


async def _replace_thread_messages(
    agent: Any,
    config: dict[str, Any] | None,
    messages: list[BaseMessage],
    *,
    extra_state: dict[str, Any] | None = None,
) -> None:
    if not config:
        return
    update: dict[str, Any] = {
        "messages": [RemoveMessage(id=REMOVE_ALL_MESSAGES), *messages],
    }
    if extra_state:
        update.update(extra_state)
    await _aupdate_agent_state(agent, config, update)


async def _compress_checkpoint(
    agent: Any,
    stream_config: dict[str, Any] | None,
    checkpoint_values: dict[str, Any],
    checkpoint_messages: list[Any],
    *,
    thread_id: str | None,
    summary_role: str,
    recent_turns: int,
    summary_max_chars: int,
    reasons: list[str],
    owned_skills: list[str] | None,
) -> dict[str, Any]:
    """Archive old messages and replace active checkpoint with compressed history."""
    if not thread_id or not stream_config or not checkpoint_messages or not reasons:
        return checkpoint_values

    compression_count = int(checkpoint_values.get("compression_count") or 0) + 1
    created_at = datetime.now().astimezone().isoformat(timespec="seconds")
    archive_id = _archive_thread_id(thread_id, compression_count)
    summary = await _summarize_checkpoint_messages(
        agent,
        checkpoint_messages,
        thread_id=thread_id,
        config=stream_config,
        max_chars=summary_max_chars,
    )
    compressed_messages = [
        _compressed_summary_message(
            summary,
            role=summary_role,
            recent_turns_text=_recent_user_assistant_turns_text(
                checkpoint_messages,
                recent_turns,
            ),
            recent_turns=recent_turns,
        ),
    ]

    archive_config = build_thread_config(archive_id)
    await _replace_thread_messages(
        agent,
        archive_config,
        [
            _archive_metadata_message(
                source_thread_id=thread_id,
                archive_index=compression_count,
                reasons=reasons,
                created_at=created_at,
            ),
            *[m for m in checkpoint_messages if isinstance(m, BaseMessage)],
        ],
    )

    archives = list(checkpoint_values.get("compression_archives") or [])
    archives.append(
        {
            "thread_id": archive_id,
            "reasons": reasons,
            "created_at": created_at,
            "message_count": len(checkpoint_messages),
        }
    )
    await _replace_thread_messages(
        agent,
        stream_config,
        compressed_messages,
        extra_state={
            "compression_count": compression_count,
            "compression_archives": archives,
            "last_compression_at": created_at,
            "last_owned_skills_key": _owned_skills_key(owned_skills),
            "injected_selected_skills": [],
        },
    )
    return await _checkpoint_values(agent, stream_config)


class _ToolCallStreamSlot:
    """Per-index state while streaming model tool_call_chunks."""

    __slots__ = ("index", "name", "call_id", "open", "buffered_args", "args_accumulated")

    def __init__(self, index: int) -> None:
        self.index = index
        self.name: str | None = None
        self.call_id: str | None = None
        self.open = False
        self.buffered_args: list[str] = []
        self.args_accumulated = ""


class ToolCallChunkStreamer:
    """Emit incremental ``tool_call:{name}`` events from AIMessageChunk tool_call_chunks."""

    def __init__(self, log: StreamLog) -> None:
        self._log = log
        self._slots: dict[int, _ToolCallStreamSlot] = {}
        self._next_fallback_index = 0
        self.streamed_keys: set[str] = set()

    def feed(self, chunks: list[Any]) -> None:
        for chunk in chunks:
            if not isinstance(chunk, dict):
                continue
            index = chunk.get("index")
            if index is None:
                index = self._next_fallback_index
                self._next_fallback_index += 1
            slot = self._slots.setdefault(int(index), _ToolCallStreamSlot(int(index)))
            if chunk.get("id"):
                slot.call_id = str(chunk["id"])
            if chunk.get("name"):
                slot.name = str(chunk["name"])
            args_part = chunk.get("args")
            if args_part is None:
                continue
            args_text = args_part if isinstance(args_part, str) else str(args_part)
            if not args_text:
                continue
            slot.args_accumulated += args_text
            if slot.open:
                self._log.delta(args_text)
            else:
                slot.buffered_args.append(args_text)
            if slot.name and not slot.open:
                self._open_slot(slot)

    def finalize_all(self) -> None:
        for slot in list(self._slots.values()):
            self._finalize_slot(slot)
        self._slots.clear()

    def was_streamed(self, call: dict[str, Any]) -> bool:
        key = _tool_call_key(call)
        return key in self.streamed_keys

    def _open_slot(self, slot: _ToolCallStreamSlot) -> None:
        if slot.open or not slot.name:
            return
        self._log.begin(f"tool_call:{slot.name}")
        slot.open = True
        for part in slot.buffered_args:
            self._log.delta(part)
        slot.buffered_args.clear()

    def _finalize_slot(self, slot: _ToolCallStreamSlot) -> None:
        if not slot.open and slot.buffered_args and slot.name:
            self._open_slot(slot)
        if slot.open:
            self._log.end()
            slot.open = False
        self._register_streamed_slot(slot)

    def _register_streamed_slot(self, slot: _ToolCallStreamSlot) -> None:
        if slot.call_id:
            self.streamed_keys.add(str(slot.call_id))
        if not slot.name:
            return
        if slot.args_accumulated:
            self.streamed_keys.add(repr((slot.name, slot.args_accumulated)))
        parsed_args = _normalize_tool_args(slot.args_accumulated) if slot.args_accumulated else {}
        if isinstance(parsed_args, dict):
            self.streamed_keys.add(
                _tool_call_key(
                    {
                        "name": slot.name,
                        "args": parsed_args,
                        "id": slot.call_id,
                    }
                )
            )


def _execute_tool_result_tail(content: str) -> str:
    """Return trailing execute metadata not duplicated in stdout stream."""
    lines: list[str] = []
    for line in content.splitlines():
        stripped = line.strip()
        if (
            stripped.startswith("Exit code:")
            or stripped.startswith("Current time:")
            or stripped.startswith("当前时间：")
        ):
            lines.append(line)
    return "\n".join(lines).strip()


def _should_show_execute_tool_result(content: str, *, debug: bool) -> bool:
    if debug:
        return True
    if is_sandbox_unavailable_message(content):
        return True
    stripped = content.strip()
    if stripped.startswith("Execute output is too large and was saved to a file."):
        return True
    if stripped.startswith("Error:"):
        return True
    return "[Command failed" in content


def _tool_result_failed(message: ToolMessage, content: str) -> bool:
    """Return whether a tool result should count as a failed tool/skill call."""
    status = getattr(message, "status", None)
    if status == "error":
        return True
    artifact = getattr(message, "artifact", None)
    if isinstance(artifact, dict):
        exit_code = artifact.get("exit_code")
        if isinstance(exit_code, int) and exit_code != 0:
            return True
        if isinstance(exit_code, str) and exit_code.isdigit() and int(exit_code) != 0:
            return True
    stripped = content.strip()
    if not stripped:
        return False
    if is_sandbox_unavailable_message(stripped):
        return True
    if stripped.startswith("Error:"):
        return True
    if "[Command failed" in stripped:
        return True
    if re.search(r"command failed with exit code\s+[1-9]\d*", stripped, re.I):
        return True
    if "isError\":true" in stripped or '"isError":true' in stripped:
        return True
    if re.search(r"Exit code:\s*[1-9]\d*", stripped):
        return True
    if re.search(r"\bexit[_ ]code\b[\"']?\s*[:=]\s*[\"']?[1-9]\d*", stripped, re.I):
        return True
    return False


class ToolCallRunStats:
    """Track model/tool call rounds and consecutive tool failures for one request."""

    def __init__(self, max_consecutive_failures: int = MAX_CONSECUTIVE_TOOL_FAILURES) -> None:
        self.max_consecutive_failures = max_consecutive_failures
        self.model_call_rounds = 0
        self.tool_call_count = 0
        self.consecutive_failures = 0
        self.last_skill_md_path: str | None = None

    def record_tool_calls(self, count: int) -> None:
        if count <= 0:
            return
        self.model_call_rounds += 1
        self.tool_call_count += count

    def record_tool_call_context(self, name: str, args: dict[str, Any]) -> None:
        skill_md_path = _skill_md_path_from_tool_call(name, args)
        if skill_md_path is None or skill_md_path == self.last_skill_md_path:
            return
        self.last_skill_md_path = skill_md_path
        self.consecutive_failures = 0

    def record_tool_result(self, message: ToolMessage, content: str) -> str | None:
        name = message.name or "unknown"
        if _tool_result_failed(message, content):
            self.consecutive_failures += 1
            if self.consecutive_failures >= self.max_consecutive_failures:
                return (
                    f"工具调用连续失败 {self.consecutive_failures} 次"
                    f"（最近失败：{name}），已停止继续调用。"
                    "请检查参数、输入数据或技能实现后再重试。"
                )
            return None
        return None


def _skill_md_path_from_tool_call(name: str, args: dict[str, Any]) -> str | None:
    if name not in {"read_file", "read"}:
        return None
    path = args.get("file_path") or args.get("path")
    if not isinstance(path, str):
        return None
    normalized = path.replace("\\", "/").rstrip()
    if not normalized.endswith("/SKILL.md"):
        return None
    return normalized


def _format_metadata(metadata: Any) -> str:
    if metadata is None:
        return "{}"
    if isinstance(metadata, dict):
        return json.dumps(metadata, ensure_ascii=False, default=str)
    return str(metadata)


def _format_message_debug(message: BaseMessage) -> str:
    payload: dict[str, Any] = {
        "type": type(message).__name__,
        "id": getattr(message, "id", None),
    }
    if isinstance(message, ToolMessage):
        payload["name"] = message.name
        payload["tool_call_id"] = getattr(message, "tool_call_id", None)
        payload["status"] = getattr(message, "status", None)
    if isinstance(message, AIMessage):
        payload["tool_calls"] = message.tool_calls or []
    payload["content"] = message.content
    extra = getattr(message, "additional_kwargs", None)
    if extra:
        payload["additional_kwargs"] = extra
    return json.dumps(payload, ensure_ascii=False, indent=2, default=str)


def _emit_update_message(
    message: BaseMessage,
    log: StreamLog,
    *,
    seen_tool_calls: set[str],
    tool_call_streamer: ToolCallChunkStreamer | None,
    run_stats: ToolCallRunStats,
    live_execute_output: bool,
    debug: bool,
) -> str | None:
    """Emit one update message. Returns abort reason when the run should stop."""
    if isinstance(message, HumanMessage):
        if debug:
            log.debug_event("model_input", _format_message_debug(message))
        return None

    if isinstance(message, AIMessage):
        if debug:
            log.debug_event("model_output", _format_message_debug(message))
        calls = message.tool_calls or []
        if calls:
            run_stats.record_tool_calls(len(calls))
        for call in message.tool_calls or []:
            key = _tool_call_key(call)
            if key in seen_tool_calls:
                if debug:
                    log.debug_event("dedupe", f"skip tool_call key={key}")
                continue
            if tool_call_streamer is not None and tool_call_streamer.was_streamed(call):
                seen_tool_calls.add(key)
                if debug:
                    log.debug_event(
                        "dedupe",
                        f"skip tool_call already streamed key={key}",
                    )
                continue
            seen_tool_calls.add(key)
            name = call.get("name", "unknown")
            args = _normalize_tool_args(call.get("args", call.get("arguments", {})))
            if isinstance(args, dict):
                run_stats.record_tool_call_context(name, args)
            if debug:
                log.debug_event(
                    "tool_call",
                    json.dumps(
                        {
                            "id": call.get("id"),
                            "name": name,
                            "args": args,
                        },
                        ensure_ascii=False,
                        default=str,
                    ),
                )
            log.event(f"tool_call:{name}", format_tool_args(args))
        return None

    if isinstance(message, ToolMessage):
        name = message.name or "unknown"
        content = _extract_text(message.content)
        if debug:
            log.debug_event(
                "tool_result",
                json.dumps(
                    {
                        "name": name,
                        "tool_call_id": getattr(message, "tool_call_id", None),
                        "status": getattr(message, "status", None),
                        "content": content,
                    },
                    ensure_ascii=False,
                    default=str,
                ),
            )
        if is_sandbox_unavailable_message(content):
            log.event("error:sandbox_unavailable", content)
            return content
        abort_reason = run_stats.record_tool_result(message, content)
        if live_execute_output and name == "execute":
            if log.execute_output_was_streamed() and not _should_show_execute_tool_result(
                content, debug=debug
            ):
                tail = _execute_tool_result_tail(content)
                if tail:
                    log.event(f"tool_result:{name}", tail)
                if abort_reason:
                    log.event("error:tool_failures", abort_reason)
                return abort_reason
            log.end_execute_output()
        log.event(f"tool_result:{name}", content)
        if abort_reason:
            log.event("error:tool_failures", abort_reason)
            return abort_reason
    elif debug:
        log.debug_event("message", _format_message_debug(message))
    return None


def build_thread_config(
    thread_id: str | None,
    *,
    callbacks: list | None = None,
    selected_skills: list[str] | None = None,
    owned_skills: list[str] | None = None,
    private_skill_owners: dict[str, str] | None = None,
    user_id: str | None = None,
    selected_skill_prompt_append: str | None = None,
    agent_role_settings: str | None = None,
) -> dict[str, Any] | None:
    """Build LangGraph runnable config for checkpointed multi-turn runs."""
    limited_selected_skills = _limited_selected_skills(selected_skills)
    if (
        not thread_id
        and not callbacks
        and not limited_selected_skills
        and not owned_skills
        and not user_id
        and not selected_skill_prompt_append
        and not (agent_role_settings or "").strip()
    ):
        return None
    config: dict[str, Any] = {}
    configurable: dict[str, Any] = {}
    if thread_id:
        configurable["thread_id"] = thread_id
    if user_id:
        configurable["user_id"] = user_id
    if owned_skills:
        configurable["owned_skills"] = list(owned_skills)
    if private_skill_owners:
        configurable["private_skill_owners"] = dict(private_skill_owners)
    if limited_selected_skills:
        configurable["selected_skills"] = limited_selected_skills
    if selected_skill_prompt_append:
        configurable["selected_skill_prompt_append"] = selected_skill_prompt_append
        configurable["system_prompt_language"] = "zh-CN"
    role_settings = (agent_role_settings or "").strip()
    if role_settings:
        configurable["agent_role_settings"] = role_settings
    if configurable:
        config["configurable"] = configurable
    if callbacks:
        config["callbacks"] = callbacks
    return config or None


async def stream_agent(
    agent,
    prompt: str,
    *,
    image_urls: list[str] | None = None,
    log: StreamLog | None = None,
    live_execute_output: bool = True,
    max_output_chars: int = -1,
    sandbox: LocalCommandSandbox | None = None,
    probe_sandbox: bool = True,
    debug: bool | None = None,
    thread_id: str | None = None,
    user_id: str | None = None,
    selected_skills: list[str] | None = None,
    owned_skills: list[str] | None = None,
    private_skill_owners: dict[str, str] | None = None,
    selected_skill_context_role: str = "system",
    compression_context_window_tokens: int | None = None,
    compression_threshold_ratio: float = 0.95,
    compression_recent_turns: int = 5,
    compression_summary_max_chars: int = 300,
    max_consecutive_tool_failures: int = MAX_CONSECUTIVE_TOOL_FAILURES,
    truncate_to_debug_fork_branch: bool = False,
    model: str | None = None,
    agent_role_settings: str | None = None,
) -> int:
    """Stream agent execution with deduplicated, tagged events.

    Enable verbose debug logs with ``debug=True`` or ``AGENT_STREAM_DEBUG=1``.

    Debug mode emits ``[debug:llm_input#1]`` with the full initial LLM context.
    Later calls emit ``[debug:llm_input#N]`` incrementally (new messages and any
    system-prompt changes only).

    Raw HTTP JSON bodies (``debug:api_request#N``) require ``AGENT_LOG_API_REQUEST=1``
    (not enabled by UI debug alone). Optional JSONL: ``AGENT_API_REQUEST_LOG_PATH``.

    Returns:
        ``0`` on success, ``1`` when sandbox is unavailable and the run is aborted.
    """
    is_debug = debug_enabled(debug)
    stream_log = log or StreamLog(max_output_chars=max_output_chars, debug=is_debug)
    stream_log.max_output_chars = max_output_chars
    stream_log.debug = is_debug
    if is_debug:
        stream_log.debug_max_output_chars = -1

    seen_messages: set[str] = set()
    seen_tool_calls: set[str] = set()
    assistant_streaming = False
    assistant_thinking_streaming = False
    tool_call_streamer = ToolCallChunkStreamer(stream_log)
    sandbox_unavailable = False
    abort_reason: str | None = None
    event_index = 0
    limited_selected_skills = _limited_selected_skills(selected_skills)
    request_token_usage = empty_token_usage()
    seen_usage_messages: set[str] = set()
    run_stats = ToolCallRunStats(
        max_consecutive_failures=max_consecutive_tool_failures
    )

    if is_debug:
        stream_log.debug_event(
            "config",
            json.dumps(
                {
                    "max_output_chars": max_output_chars,
                    "live_execute_output": live_execute_output,
                    "probe_sandbox": probe_sandbox,
                    "sandbox_base_url": getattr(sandbox, "_base_url", None),
                },
                ensure_ascii=False,
            ),
        )

    if selected_skills and len(selected_skills) > MAX_SELECTED_SKILLS:
        logger.warning(
            "selected_skills truncated to %s for context injection: requested=%s used=%s",
            MAX_SELECTED_SKILLS,
            selected_skills,
            limited_selected_skills,
        )
        if is_debug:
            stream_log.debug_event(
                "skill_selection_truncated",
                json.dumps(
                    {
                        "max_selected_skills": MAX_SELECTED_SKILLS,
                        "requested_count": len(selected_skills),
                        "used": limited_selected_skills,
                    },
                    ensure_ascii=False,
                ),
            )
    if limited_selected_skills:
        logger.info(
            "skill selection requested for conversation append: selected_skills=%s",
            limited_selected_skills,
        )

    if sandbox is not None and probe_sandbox:
        probe_error = sandbox.probe()
        if probe_error is not None:
            if is_debug:
                stream_log.debug_event("sandbox_probe", probe_error)
            stream_log.event("error:sandbox_unavailable", probe_error)
            return 1, request_token_usage
        if is_debug:
            stream_log.debug_event("sandbox_probe", "ok")

    limited_image_urls = list(image_urls or [])
    user_content = build_user_message_content(prompt, limited_image_urls)
    user_sse_payload = format_user_sse_payload(prompt, limited_image_urls)

    stream_log.event("user", user_sse_payload)
    if is_debug:
        stream_log.debug_event("model_input", user_sse_payload)

    prompt_log_callbacks = build_prompt_log_callbacks(stream_log)
    stream_config = build_thread_config(
        thread_id,
        callbacks=prompt_log_callbacks or None,
        user_id=user_id,
        selected_skills=limited_selected_skills,
        owned_skills=owned_skills,
        private_skill_owners=private_skill_owners,
        agent_role_settings=agent_role_settings,
    )
    checkpoint_values = await _checkpoint_values(agent, stream_config)
    from agent.session_history import (
        is_debug_fork_session_id,
        prepare_debug_fork_checkpoint_for_chat,
        session_id_from_chat_thread_id,
    )

    checkpoint_values = await prepare_debug_fork_checkpoint_for_chat(
        agent,
        stream_config,
        checkpoint_values,
        truncate_to_branch=truncate_to_debug_fork_branch,
    )
    checkpoint_messages = list(checkpoint_values.get("messages", []) or [])
    previous_token_usage = normalize_token_usage(checkpoint_values.get("token_usage"))
    session_id = session_id_from_chat_thread_id(thread_id)
    skip_compression = is_debug_fork_session_id(session_id)
    compression_reasons = _compression_reasons(
        checkpoint_values,
        owned_skills=list(owned_skills or []),
        context_window_tokens=compression_context_window_tokens,
        threshold_ratio=compression_threshold_ratio,
    )
    if skip_compression:
        compression_reasons = []
    if compression_reasons and checkpoint_messages:
        logger.info(
            "conversation compression start thread_id=%s reasons=%s messages=%s",
            thread_id,
            compression_reasons,
            len(checkpoint_messages),
        )
        stream_log.event(
            "conversation_compression:start",
            json.dumps(
                {
                    "thread_id": thread_id,
                    "reasons": compression_reasons,
                    "message_count_before": len(checkpoint_messages),
                },
                ensure_ascii=False,
            ),
        )
        checkpoint_values = await _compress_checkpoint(
            agent,
            stream_config,
            checkpoint_values,
            checkpoint_messages,
            thread_id=thread_id,
            summary_role=selected_skill_context_role,
            recent_turns=compression_recent_turns,
            summary_max_chars=compression_summary_max_chars,
            reasons=compression_reasons,
            owned_skills=list(owned_skills or []),
        )
        checkpoint_messages = list(checkpoint_values.get("messages", []) or [])
        stream_log.event(
            "conversation_compression:done",
            json.dumps(
                {
                    "thread_id": thread_id,
                    "reasons": compression_reasons,
                    "message_count_after": len(checkpoint_messages),
                    "archives": checkpoint_values.get("compression_archives") or [],
                },
                ensure_ascii=False,
                default=str,
            ),
        )
        if is_debug:
            stream_log.debug_event(
                "conversation_compressed",
                json.dumps(
                    {
                        "thread_id": thread_id,
                        "reasons": compression_reasons,
                        "message_count": len(checkpoint_messages),
                        "archives": checkpoint_values.get("compression_archives") or [],
                    },
                    ensure_ascii=False,
                    default=str,
                ),
            )
    injected_skill_names = _state_injected_selected_skill_names(checkpoint_values)
    injected_skill_names.update(_injected_selected_skill_names(checkpoint_messages))
    new_selected_skills = [
        name for name in limited_selected_skills if name not in injected_skill_names
    ]
    selected_skill_prompt_append = _build_selected_skill_prompt_append(new_selected_skills)
    input_messages: list[BaseMessage] = []
    if selected_skill_prompt_append:
        if selected_skill_context_role == "ai":
            input_messages.append(AIMessage(content=selected_skill_prompt_append))
        else:
            input_messages.append(SystemMessage(content=selected_skill_prompt_append))
        logger.info(
            "skill selection appended to conversation: selected_skills=%s role=%s",
            new_selected_skills,
            selected_skill_context_role,
        )
    if is_debug and limited_selected_skills:
        stream_log.debug_event(
            "skill_selection",
            json.dumps(
                {
                    "source": "selected_skills",
                    "reason": "技能选择的结果",
                    "injected_as": "conversation_system_message",
                    "selected_skills": limited_selected_skills,
                    "already_injected": sorted(injected_skill_names),
                    "newly_injected": new_selected_skills,
                    "context_role": selected_skill_context_role,
                    "append_chars": len(selected_skill_prompt_append),
                },
                ensure_ascii=False,
            ),
        )

    log_api_requests = api_request_logging_enabled()

    if (
        user_id is not None
        or owned_skills is not None
        or selected_skills is not None
        or private_skill_owners
    ):
        request_ctx = agent_request_scope(
            user_id=user_id,
            owned_skills=list(owned_skills or []),
            selected_skills=limited_selected_skills,
            private_skill_owners=private_skill_owners,
            stream_log=stream_log,
        )
    else:
        request_ctx = nullcontext()

    prompt_ctx = system_prompt_scope(
        language="zh-CN",
        agent_role_settings=agent_role_settings,
    )

    with request_ctx:
        with prompt_ctx:
            with api_request_log_context(stream_log, enabled=log_api_requests):
                async for item in agent.astream(
                    {"messages": [*input_messages, HumanMessage(content=user_content)]},
                    stream_mode=["updates", "messages"],
                    config=stream_config,
                ):
                    if sandbox_unavailable or abort_reason:
                        break

                    event_index += 1
                    if not isinstance(item, tuple) or len(item) != 2:
                        if is_debug:
                            stream_log.debug_event(
                                "stream_raw",
                                f"#{event_index} non-tuple item={item!r}",
                            )
                        continue

                    mode, data = item
                    if is_debug and mode != "messages":
                        stream_log.debug_event(
                            "stream",
                            f"#{event_index} mode={mode} data_type={type(data).__name__}",
                        )

                    if mode == "messages":
                        token, metadata = data
                        if not isinstance(token, (AIMessageChunk, AIMessage)):
                            if is_debug:
                                stream_log.debug_event(
                                    "stream_skip",
                                    f"ignored token type={type(token).__name__}",
                                )
                            continue
                        reasoning_text = _extract_reasoning_from_chunk(token)
                        text = _extract_text(getattr(token, "content", ""))
                        tool_call_chunks = _collect_tool_call_chunks(token)
                        if reasoning_text:
                            if not assistant_thinking_streaming:
                                stream_log.begin("assistant_thinking")
                                assistant_thinking_streaming = True
                                if is_debug:
                                    stream_log.debug_event(
                                        "assistant_thinking_stream_begin",
                                        _format_metadata(metadata),
                                    )
                            stream_log.delta(reasoning_text)
                        if text:
                            if assistant_thinking_streaming:
                                stream_log.end()
                                assistant_thinking_streaming = False
                                if is_debug:
                                    stream_log.debug_event(
                                        "assistant_thinking_stream_end",
                                        "closed",
                                    )
                            if not assistant_streaming:
                                stream_log.begin("assistant")
                                assistant_streaming = True
                                if is_debug:
                                    stream_log.debug_event(
                                        "assistant_stream_begin",
                                        _format_metadata(metadata),
                                    )
                            stream_log.delta(text)
                        if tool_call_chunks:
                            if assistant_thinking_streaming:
                                stream_log.end()
                                assistant_thinking_streaming = False
                                if is_debug:
                                    stream_log.debug_event(
                                        "assistant_thinking_stream_end",
                                        "closed before tool call",
                                    )
                            if assistant_streaming:
                                stream_log.end()
                                assistant_streaming = False
                                if is_debug:
                                    stream_log.debug_event("assistant_stream_end", "closed")
                            tool_call_streamer.feed(tool_call_chunks)
                        if getattr(token, "chunk_position", None) == "last":
                            tool_call_streamer.finalize_all()
                        continue

                    if assistant_thinking_streaming:
                        stream_log.end()
                        assistant_thinking_streaming = False
                        if is_debug:
                            stream_log.debug_event(
                                "assistant_thinking_stream_end",
                                "closed",
                            )
                    if assistant_streaming:
                        stream_log.end()
                        assistant_streaming = False
                        if is_debug:
                            stream_log.debug_event("assistant_stream_end", "closed")
                    tool_call_streamer.finalize_all()

                    if mode != "updates" or not isinstance(data, dict):
                        if is_debug and mode != "messages":
                            stream_log.debug_event("stream_skip", f"mode={mode} not handled")
                        continue

                    for node_name, update in data.items():
                        if sandbox_unavailable or abort_reason:
                            break
                        if is_debug:
                            update_keys = list(update.keys()) if isinstance(update, dict) else []
                            stream_log.debug_event(
                                "graph_update",
                                json.dumps(
                                    {"node": node_name, "update_keys": update_keys},
                                    ensure_ascii=False,
                                ),
                            )
                        if not isinstance(update, dict):
                            continue

                        messages = update.get("messages", [])
                        if not isinstance(messages, list):
                            if is_debug:
                                stream_log.debug_event(
                                    "graph_update",
                                    f"node={node_name} messages field is not a list",
                                )
                            continue

                        for message in messages:
                            if isinstance(message, AIMessage):
                                usage = extract_token_usage(message)
                                if has_token_usage(usage):
                                    usage_key = token_usage_message_key(message)
                                    if usage_key not in seen_usage_messages:
                                        request_token_usage = add_token_usage(
                                            request_token_usage,
                                            usage,
                                        )
                                        seen_usage_messages.add(usage_key)
                            key = _message_key(message)
                            if key in seen_messages:
                                if is_debug:
                                    stream_log.debug_event(
                                        "dedupe",
                                        f"skip message key={key} type={type(message).__name__}",
                                    )
                                continue
                            seen_messages.add(key)
                            message_abort_reason = _emit_update_message(
                                message,
                                stream_log,
                                seen_tool_calls=seen_tool_calls,
                                tool_call_streamer=tool_call_streamer,
                                run_stats=run_stats,
                                live_execute_output=live_execute_output,
                                debug=is_debug,
                            )
                            if message_abort_reason:
                                abort_reason = message_abort_reason
                            if (
                                message_abort_reason
                                and is_sandbox_unavailable_message(message_abort_reason)
                            ):
                                sandbox_unavailable = True
                                break
                            if abort_reason:
                                break

                        other_keys = {
                            key: update[key]
                            for key in update
                            if key != "messages" and is_debug
                        }
                        if other_keys:
                            stream_log.debug_event(
                                "graph_state",
                                json.dumps(
                                    {"node": node_name, "fields": other_keys},
                                    ensure_ascii=False,
                                    default=str,
                                ),
                            )

    if assistant_thinking_streaming:
        stream_log.end()
    if assistant_streaming:
        stream_log.end()
    tool_call_streamer.finalize_all()

    stream_log.event(
        "tool_call_stats",
        json.dumps(
            {
                "model_tool_call_rounds": run_stats.model_call_rounds,
                "tool_call_count": run_stats.tool_call_count,
                "consecutive_failures": run_stats.consecutive_failures,
                "last_skill_md_path": run_stats.last_skill_md_path,
            },
            ensure_ascii=False,
        ),
    )

    if sandbox_unavailable:
        stream_log.event(
            "error:sandbox_unavailable",
            "Agent run aborted: sandbox service unavailable.",
        )
        return 1, request_token_usage
    if abort_reason:
        logger.warning("agent run aborted: %s", abort_reason)
        return 1

    latest_values = await _checkpoint_values(agent, stream_config)
    session_token_usage = normalize_token_usage(latest_values.get("token_usage"))
    if not has_token_usage(session_token_usage) and has_token_usage(request_token_usage):
        session_token_usage = add_token_usage(previous_token_usage, request_token_usage)
    final_request_usage = diff_token_usage(session_token_usage, previous_token_usage)
    if not has_token_usage(final_request_usage) and has_token_usage(request_token_usage):
        final_request_usage = request_token_usage
    token_usage_payload: dict[str, Any] = {
        "thread_id": thread_id,
        "request": final_request_usage,
        "session": session_token_usage,
    }
    if model:
        token_usage_payload["model"] = model
    stream_log.event(
        "token_usage",
        json.dumps(token_usage_payload, ensure_ascii=False),
    )
    if stream_config:
        try:
            await agent.aupdate_state(
                stream_config,
                {
                    "last_context_input_tokens": final_request_usage.get("input_tokens", 0),
                    "last_owned_skills_key": _owned_skills_key(list(owned_skills or [])),
                },
            )
        except Exception as exc:  # noqa: BLE001
            logger.debug("Could not persist compression state: %s", exc)

    if is_debug:
        stream_log.debug_event(
            "summary",
            json.dumps(
                {
                    "stream_events": event_index,
                    "messages_seen": len(seen_messages),
                    "tool_calls_seen": len(seen_tool_calls),
                    "model_tool_call_rounds": run_stats.model_call_rounds,
                    "tool_call_count": run_stats.tool_call_count,
                },
                ensure_ascii=False,
            ),
        )
    return 0, request_token_usage


# Backward-compatible alias
_stream_agent = stream_agent
