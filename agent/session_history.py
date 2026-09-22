"""Read chat session history from LangGraph checkpoints."""

from __future__ import annotations

import json
import logging
import re
import time
from pathlib import Path
from typing import Any

from langchain_core.messages import AIMessage, BaseMessage, HumanMessage, SystemMessage, ToolMessage
from langgraph.checkpoint.base import BaseCheckpointSaver

from agent.agent_stream import (
    _aupdate_agent_state,
    _extract_reasoning_from_chunk,
    _replace_thread_messages,
    format_user_sse_payload,
)
from shared.checkpoint_pg_logging import log_pg_query_result, timed_pg_op
from agent.skill_selection import selection_key
from agent.history_system_prompt import build_history_llm_input_events
from agent.session_checkpointer import (
    PARTNER_THREAD_PREFIX,
    borrow_postgres_connection,
    duplicate_thread_checkpoints,
    is_postgres_checkpointer,
    resolve_checkpoint_db_path,
    thread_id_pattern_for_user,
)
ARCHIVE_MARKER = ":archive:"
COMPRESSION_SUMMARY_SUFFIX = ":compression-summary"
DEBUG_FORK_BRANCH_RE = re.compile(r"-branch-(?P<branch>\d+)$")
DEBUG_FORK_TS_RE = re.compile(r"-debug-checkpoint-(?P<ts>\d+)")
logger = logging.getLogger("checkpoint_pg")


class ForkTargetExistsError(Exception):
    """Raised when a debug fork target thread already exists."""


class ForkCheckpointWriteError(Exception):
    """Raised when a debug fork fails to copy source messages into the target thread."""


class InvalidBranchIndexError(Exception):
    """Raised when branch_at_message_index is out of range or not a user message."""


def parse_chat_thread_id(thread_id: str) -> tuple[str, str] | None:
    """Return ``(user_id, session_id)`` for a chat thread id."""
    if thread_id.startswith(PARTNER_THREAD_PREFIX):
        return None
    user_id, sep, session_id = thread_id.partition(":")
    if not sep or not user_id or not session_id:
        return None
    return user_id, session_id


def is_listable_chat_thread(thread_id: str) -> bool:
    """Return whether a checkpoint thread should appear in session history."""
    parsed = parse_chat_thread_id(thread_id)
    if parsed is None:
        return False
    _, session_id = parsed
    if ARCHIVE_MARKER in session_id:
        return False
    return not session_id.endswith(COMPRESSION_SUMMARY_SUFFIX)


def parse_owned_skills_key(raw: Any) -> tuple[list[str], list[str]]:
    """Decode ``last_owned_skills_key`` checkpoint field."""
    if not raw:
        return [], []
    if isinstance(raw, str):
        try:
            data = json.loads(raw)
        except json.JSONDecodeError:
            return [], []
    elif isinstance(raw, dict):
        data = raw
    else:
        return [], []
    owned = [str(name) for name in data.get("owned", [])]
    selected = [str(name) for name in data.get("selected", [])]
    return owned, selected


def parse_debug_fork_session_id(session_id: str) -> dict[str, Any] | None:
    """Parse debug fork metadata encoded in a session id suffix."""
    rest = session_id
    branch_at_message_index: int | None = None
    branch_match = DEBUG_FORK_BRANCH_RE.search(rest)
    if branch_match:
        branch_at_message_index = int(branch_match.group("branch"))
        rest = rest[: branch_match.start()]
    ts_match = DEBUG_FORK_TS_RE.search(rest)
    if not ts_match:
        return None
    source_session_id = rest[: ts_match.start()]
    if not source_session_id:
        return None
    result: dict[str, Any] = {
        "source_session_id": source_session_id,
        "forked_at_ms": int(ts_match.group("ts")),
    }
    if branch_at_message_index is not None:
        result["branch_at_message_index"] = branch_at_message_index
    return result


def build_debug_fork_session_id(
    source_session_id: str,
    *,
    branch_at_message_index: int,
    now_ms: int | None = None,
) -> tuple[str, int]:
    """Return ``(new_session_id, forked_at_ms)`` for a debug fork."""
    forked_at_ms = int(now_ms if now_ms is not None else time.time() * 1000)
    session_id = (
        f"{source_session_id}-debug-checkpoint-{forked_at_ms}"
        f"-branch-{branch_at_message_index}"
    )
    return session_id, forked_at_ms


def debug_fork_metadata_from_state(
    session_id: str,
    values: dict[str, Any],
) -> dict[str, Any] | None:
    """Return debug fork tracking metadata for one session."""
    parsed = parse_debug_fork_session_id(session_id)
    if parsed is None:
        return None
    meta = dict(parsed)
    branch_at = values.get("debug_fork_branch_at")
    if branch_at is not None:
        meta["branch_at_message_index"] = int(branch_at)
    full_count = values.get("debug_fork_full_message_count")
    if full_count is not None:
        meta["full_message_count"] = int(full_count)
    if "debug_fork_first_chat_done" in values:
        meta["first_chat_done"] = bool(values.get("debug_fork_first_chat_done"))
    return meta


def extract_message_text(message: BaseMessage | Any) -> str:
    """Return plain text from a LangChain message."""
    content = getattr(message, "content", "")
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


def extract_message_image_urls(message: BaseMessage | Any) -> list[str]:
    """Return image URLs from multimodal HumanMessage content blocks."""
    content = getattr(message, "content", "")
    if not isinstance(content, list):
        return []
    urls: list[str] = []
    for block in content:
        if not isinstance(block, dict) or block.get("type") != "image_url":
            continue
        image_url = block.get("image_url")
        if isinstance(image_url, dict):
            url = str(image_url.get("url", "")).strip()
            if url:
                urls.append(url)
    return urls


def serialize_user_message_payload(message: BaseMessage | Any) -> str:
    """Serialize a user message for SSE/history replay."""
    text = extract_message_text(message)
    image_urls = extract_message_image_urls(message)
    return format_user_sse_payload(text, image_urls)


def first_user_message_title(messages: list[BaseMessage], *, max_len: int = 80) -> str:
    """Use the first human message as the session list title."""
    for message in messages:
        if isinstance(message, HumanMessage):
            text = extract_message_text(message).strip()
            if text:
                if len(text) > max_len:
                    return text[: max_len - 1] + "..."
                return text
    return "(无用户消息)"


def _checkpoint_ts(checkpoint: dict[str, Any] | None) -> str | None:
    if not isinstance(checkpoint, dict):
        return None
    ts = checkpoint.get("ts")
    if ts is None:
        return None
    return str(ts)


def _session_times_from_timestamps(
    message_timestamps: list[str | None],
    *,
    updated_at: str | None = None,
) -> tuple[str | None, str | None]:
    """Derive session created/updated times from per-message write timestamps."""
    valid = [ts for ts in message_timestamps if ts]
    created_at = min(valid) if valid else None
    latest = updated_at or (max(valid) if valid else None)
    return created_at, latest


def _replay_event(
    *,
    event: str,
    payload: str,
    message_index: int,
    message_timestamps: list[str | None] | None,
) -> dict[str, Any]:
    entry: dict[str, Any] = {
        "event": event,
        "payload": payload,
        "message_index": message_index,
    }
    if message_timestamps is not None and 0 <= message_index < len(message_timestamps):
        at = message_timestamps[message_index]
        if at:
            entry["at"] = at
    return entry


def serialize_message_events(
    messages: list[BaseMessage],
    *,
    message_timestamps: list[str | None] | None = None,
) -> list[dict[str, Any]]:
    """Convert checkpoint messages to chat-log replay events."""
    events: list[dict[str, Any]] = []
    for message_index, message in enumerate(messages):
        if isinstance(message, HumanMessage):
            events.append(
                _replay_event(
                    event="user",
                    payload=serialize_user_message_payload(message),
                    message_index=message_index,
                    message_timestamps=message_timestamps,
                )
            )
            continue
        if isinstance(message, SystemMessage):
            events.append(
                _replay_event(
                    event="debug:system",
                    payload=extract_message_text(message),
                    message_index=message_index,
                    message_timestamps=message_timestamps,
                )
            )
            continue
        if isinstance(message, AIMessage):
            reasoning = _extract_reasoning_from_chunk(message)
            if reasoning:
                events.append(
                    _replay_event(
                        event="assistant_thinking",
                        payload=reasoning,
                        message_index=message_index,
                        message_timestamps=message_timestamps,
                    )
                )
            content = extract_message_text(message)
            if content:
                events.append(
                    _replay_event(
                        event="assistant",
                        payload=content,
                        message_index=message_index,
                        message_timestamps=message_timestamps,
                    )
                )
            for tool_call in message.tool_calls or []:
                name = str(tool_call.get("name") or "unknown")
                args = tool_call.get("args", {})
                payload = (
                    json.dumps(args, ensure_ascii=False)
                    if isinstance(args, dict)
                    else str(args)
                )
                events.append(
                    _replay_event(
                        event=f"tool_call:{name}",
                        payload=payload,
                        message_index=message_index,
                        message_timestamps=message_timestamps,
                    )
                )
            continue
        if isinstance(message, ToolMessage):
            name = str(getattr(message, "name", None) or "tool")
            events.append(
                _replay_event(
                    event=f"tool_result:{name}",
                    payload=extract_message_text(message),
                    message_index=message_index,
                    message_timestamps=message_timestamps,
                )
            )
    return events


def merge_history_llm_input_events(
    message_events: list[dict[str, Any]],
    llm_input_events: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    """Insert reconstructed debug llm_input events after each user turn."""
    if not llm_input_events:
        return message_events

    by_message_index: dict[int, list[dict[str, Any]]] = {}
    for entry in llm_input_events:
        message_index = int(entry.get("message_index", -1))
        by_message_index.setdefault(message_index, []).append(entry)

    merged: list[dict[str, Any]] = []
    current_message_index: int | None = None
    for event in message_events:
        message_index = event.get("message_index")
        if (
            message_index is not None
            and current_message_index is not None
            and message_index != current_message_index
        ):
            for extra in by_message_index.pop(current_message_index, []):
                merged.append(_copy_replay_event(extra))
        merged.append(event)
        if message_index is not None:
            current_message_index = message_index

    if current_message_index is not None:
        for extra in by_message_index.pop(current_message_index, []):
            merged.append(_copy_replay_event(extra))
    return merged


def _copy_replay_event(event: dict[str, Any]) -> dict[str, Any]:
    copied: dict[str, Any] = {
        "event": event["event"],
        "payload": event["payload"],
        "message_index": event["message_index"],
    }
    if event.get("at"):
        copied["at"] = event["at"]
    return copied


def build_replay_events(
    messages: list[BaseMessage],
    *,
    owned_skills: list[str] | None,
    message_timestamps: list[str | None] | None = None,
) -> list[dict[str, Any]]:
    """Serialize checkpoint messages and inject reconstructed llm_input debug events."""
    message_events = serialize_message_events(
        messages,
        message_timestamps=message_timestamps,
    )
    llm_input_events = build_history_llm_input_events(messages, owned_skills)
    return merge_history_llm_input_events(message_events, llm_input_events)


def build_branch_points(messages: list[BaseMessage]) -> list[dict[str, Any]]:
    """Return user-message branch points for history replay UI."""
    points: list[dict[str, Any]] = []
    turn = 0
    for message_index, message in enumerate(messages):
        if not isinstance(message, HumanMessage):
            continue
        turn += 1
        preview = extract_message_text(message).strip()
        if len(preview) > 80:
            preview = preview[:79] + "..."
        points.append(
            {
                "message_index": message_index,
                "label": f"第{turn}轮用户消息",
                "preview": preview or "(空消息)",
            }
        )
    return points


def session_detail_payload(
    *,
    session_id: str,
    thread_id: str,
    state: dict[str, Any],
    source_session_id: str | None = None,
    branch_at_message_index: int | None = None,
    forked_at_ms: int | None = None,
) -> dict[str, Any]:
    """Build a session detail / fork response payload."""
    messages = list(state["messages"])
    debug_fork = debug_fork_metadata_from_state(session_id, state)
    if debug_fork is None and source_session_id is not None and forked_at_ms is not None:
        debug_fork = {
            "source_session_id": source_session_id,
            "forked_at_ms": forked_at_ms,
        }
    if debug_fork is not None:
        if source_session_id is not None:
            debug_fork["source_session_id"] = source_session_id
        if forked_at_ms is not None:
            debug_fork["forked_at_ms"] = forked_at_ms
        if branch_at_message_index is not None:
            debug_fork["branch_at_message_index"] = branch_at_message_index
        if "debug_fork_first_chat_done" in state:
            debug_fork["first_chat_done"] = bool(state.get("debug_fork_first_chat_done"))
        if state.get("debug_fork_full_message_count") is not None:
            debug_fork["full_message_count"] = int(state["debug_fork_full_message_count"])
        if state.get("debug_fork_branch_at") is not None:
            debug_fork["branch_at_message_index"] = int(state["debug_fork_branch_at"])

    payload: dict[str, Any] = {
        "session_id": session_id,
        "thread_id": thread_id,
        "title": first_user_message_title(messages),
        "message_count": state["message_count"],
        "owned_skills": state["owned_skills"],
        "selected_skills": state["selected_skills"],
        "token_usage": state["token_usage"],
        "events": build_replay_events(
            messages,
            owned_skills=state["owned_skills"],
            message_timestamps=state.get("message_timestamps"),
        ),
        "branch_points": build_branch_points(messages),
        "debug_fork": debug_fork,
    }
    created_at = state.get("created_at")
    updated_at = state.get("updated_at")
    if created_at:
        payload["created_at"] = created_at
    if updated_at:
        payload["updated_at"] = updated_at
    if branch_at_message_index is not None:
        payload["branch_at_message_index"] = branch_at_message_index
    if source_session_id is not None:
        payload["source_session_id"] = source_session_id
    if forked_at_ms is not None:
        payload["forked_at_ms"] = forked_at_ms
    return payload


async def list_user_thread_ids(
    checkpointer: BaseCheckpointSaver,
    user_id: str,
    *,
    limit: int = 50,
) -> list[str]:
    """Return primary chat thread ids for one user, newest first."""
    if _checkpointer_is_memory(checkpointer):
        return await _list_user_thread_ids_memory(checkpointer, user_id, limit=limit)
    if is_postgres_checkpointer(checkpointer):
        return await _list_user_thread_ids_postgres(checkpointer, user_id, limit=limit)
    return await _list_user_thread_ids_sqlite(
        resolve_checkpoint_db_path(),
        user_id,
        limit=limit,
    )


def _collect_listable_thread_ids(
    rows: list[tuple[str, object]],
    *,
    limit: int,
) -> list[str]:
    thread_ids: list[str] = []
    for thread_id, _checkpoint_id in rows:
        if not is_listable_chat_thread(thread_id):
            continue
        if thread_id in thread_ids:
            continue
        thread_ids.append(thread_id)
        if len(thread_ids) >= limit:
            break
    return thread_ids


def _checkpointer_is_memory(checkpointer: BaseCheckpointSaver) -> bool:
    from langgraph.checkpoint.memory import MemorySaver

    return isinstance(checkpointer, MemorySaver)


async def _list_user_thread_ids_sqlite(
    db_path: Path,
    user_id: str,
    *,
    limit: int,
) -> list[str]:
    import aiosqlite

    pattern = thread_id_pattern_for_user(user_id)
    async with aiosqlite.connect(str(db_path)) as conn:
        async with conn.execute(
            """
            SELECT thread_id, MAX(checkpoint_id) AS latest_cp
            FROM checkpoints
            WHERE thread_id LIKE ?
            GROUP BY thread_id
            ORDER BY latest_cp DESC
            LIMIT ?
            """,
            (pattern, max(limit * 2, limit)),
        ) as cursor:
            rows = await cursor.fetchall()

    return _collect_listable_thread_ids(rows, limit=limit)


async def _list_user_thread_ids_postgres(
    checkpointer: BaseCheckpointSaver,
    user_id: str,
    *,
    limit: int,
) -> list[str]:
    pattern = thread_id_pattern_for_user(user_id, checkpointer)

    async with timed_pg_op(
        "list_user_thread_ids",
        extra={"user_id": user_id, "limit": limit, "pattern": pattern},
    ):
        async with borrow_postgres_connection(checkpointer) as db:
            async with db.cursor() as cur:
                await cur.execute(
                    """
                    SELECT thread_id, MAX(checkpoint_id) AS latest_cp
                    FROM checkpoints
                    WHERE thread_id LIKE %s
                    GROUP BY thread_id
                    ORDER BY latest_cp DESC
                    LIMIT %s
                    """,
                    (pattern, max(limit * 2, limit)),
                )
                rows = await cur.fetchall()
        log_pg_query_result(
            "list_user_thread_ids",
            extra={"user_id": user_id, "pattern": pattern},
            rows=rows,
        )

    if not rows:
        return []
    if isinstance(rows[0], dict):
        normalized = [(row["thread_id"], row["latest_cp"]) for row in rows]
    else:
        normalized = [(row[0], row[1]) for row in rows]
    return _collect_listable_thread_ids(normalized, limit=limit)


async def _list_user_thread_ids_memory(
    checkpointer: BaseCheckpointSaver,
    user_id: str,
    *,
    limit: int,
) -> list[str]:
    prefix = thread_id_pattern_for_user(user_id, checkpointer).rstrip("%")
    seen: set[str] = set()
    async for item in checkpointer.alist(None):
        thread_id = str(item.config.get("configurable", {}).get("thread_id", ""))
        if thread_id.startswith(prefix) and is_listable_chat_thread(thread_id):
            seen.add(thread_id)
    return sorted(seen, reverse=True)[:limit]


def _build_session_list_item(
    thread_id: str,
    *,
    title: str,
    message_count: int,
    owned_skills_key: Any = None,
    injected_selected_skills: Any = None,
) -> dict[str, Any] | None:
    """Build one ``/api/sessions`` list row."""
    parsed = parse_chat_thread_id(thread_id)
    if parsed is None:
        return None
    _, session_id = parsed
    if message_count <= 0:
        return None
    owned, selected = parse_owned_skills_key(owned_skills_key)
    if not owned:
        injected = injected_selected_skills or []
        selected = [str(name) for name in injected]
    return {
        "session_id": session_id,
        "thread_id": thread_id,
        "title": title,
        "message_count": message_count,
        "owned_skills": owned,
        "selected_skills": selected,
        "debug_fork": debug_fork_metadata_from_state(session_id, {}),
    }


def _title_from_first_write(
    serde: Any,
    first_write: tuple[str, bytes] | None,
) -> str:
    if first_write is None:
        return "(无用户消息)"
    title, _ = _title_and_count_from_message_writes(
        serde,
        first_write=first_write,
        message_writes=[first_write],
    )
    return title


def _message_count_from_writes(
    serde: Any,
    message_writes: list[tuple[str, bytes]],
) -> int:
    _, message_count = _title_and_count_from_message_writes(
        serde,
        first_write=message_writes[0] if message_writes else None,
        message_writes=message_writes,
    )
    return message_count


async def _postgres_message_writes_for_thread(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> list[tuple[str, bytes]]:
    async with timed_pg_op(
        "load_session_list_summary.message_writes",
        thread_id=thread_id,
    ):
        async with borrow_postgres_connection(checkpointer) as db:
            async with db.cursor() as cur:
                await cur.execute(
                    """
                    SELECT type, blob
                    FROM checkpoint_writes
                    WHERE thread_id = %s AND channel = 'messages'
                    ORDER BY checkpoint_id ASC, idx ASC
                    """,
                    (thread_id,),
                )
                rows = await cur.fetchall()
    log_pg_query_result(
        "load_session_list_summaries.message_writes",
        thread_id=thread_id,
        rows=rows,
    )
    return [(row["type"], row["blob"]) for row in rows]


async def _sqlite_message_writes_for_thread(
    db_path: Path,
    thread_id: str,
) -> list[tuple[str, bytes]]:
    import aiosqlite

    async with aiosqlite.connect(str(db_path)) as conn:
        async with conn.execute(
            """
            SELECT type, value
            FROM writes
            WHERE thread_id = ? AND channel = 'messages'
            ORDER BY checkpoint_id ASC, idx ASC
            """,
            (thread_id,),
        ) as cursor:
            rows = await cursor.fetchall()
    return [(row[0], row[1]) for row in rows]


def _title_and_count_from_message_writes(
    serde: Any,
    *,
    first_write: tuple[str, bytes] | None,
    message_writes: list[tuple[str, bytes]],
) -> tuple[str, int]:
    """Derive list title and message count from ``messages`` channel writes."""
    message_count = 0
    for write_type, write_blob in message_writes:
        chunk = serde.loads_typed((write_type, write_blob))
        if isinstance(chunk, list):
            message_count += len(chunk)
    title = "(无用户消息)"
    if first_write is not None:
        first_type, first_blob = first_write
        chunk = serde.loads_typed((first_type, first_blob))
        if isinstance(chunk, list):
            messages = [item for item in chunk if isinstance(item, BaseMessage)]
            title = first_user_message_title(messages)
    return title, message_count


def _reconstruct_messages_from_writes(
    serde: Any,
    message_writes: list[tuple[str, bytes]],
) -> list[BaseMessage]:
    """Rebuild the message list from ordered ``messages`` channel writes."""
    messages, _timestamps = _reconstruct_messages_from_writes_with_timestamps(
        serde,
        message_writes,
    )
    return messages


def _reconstruct_messages_from_writes_with_timestamps(
    serde: Any,
    message_writes: list[tuple[str, bytes] | tuple[str, bytes, str | None]],
) -> tuple[list[BaseMessage], list[str | None]]:
    """Rebuild messages and per-message write timestamps from checkpoint writes."""
    messages: list[BaseMessage] = []
    timestamps: list[str | None] = []
    for write in message_writes:
        if len(write) == 2:
            write_type, write_blob = write
            at = None
        else:
            write_type, write_blob, at = write
        chunk = serde.loads_typed((write_type, write_blob))
        if not isinstance(chunk, list):
            continue
        for item in chunk:
            if isinstance(item, BaseMessage):
                messages.append(item)
                timestamps.append(at)
    return messages, timestamps


def _session_state_from_channel_values(
    thread_id: str,
    channel_values: dict[str, Any],
    messages: list[BaseMessage],
    *,
    message_timestamps: list[str | None] | None = None,
    updated_at: str | None = None,
) -> dict[str, Any]:
    owned, selected = parse_owned_skills_key(channel_values.get("last_owned_skills_key"))
    if not owned:
        injected = channel_values.get("injected_selected_skills") or []
        selected = [str(name) for name in injected]
    token_usage = channel_values.get("token_usage") or {}
    timestamps = list(message_timestamps or [])
    if timestamps and len(timestamps) != len(messages):
        timestamps = timestamps[: len(messages)]
    created_at, resolved_updated_at = _session_times_from_timestamps(
        timestamps,
        updated_at=updated_at,
    )
    state: dict[str, Any] = {
        "thread_id": thread_id,
        "messages": messages,
        "owned_skills": owned,
        "selected_skills": selected,
        "token_usage": token_usage,
        "message_count": len(messages),
    }
    for key in (
        "debug_fork_branch_at",
        "debug_fork_full_message_count",
        "debug_fork_first_chat_done",
    ):
        if key in channel_values and channel_values[key] is not None:
            state[key] = channel_values[key]
    if timestamps:
        state["message_timestamps"] = timestamps
    if created_at:
        state["created_at"] = created_at
    if resolved_updated_at:
        state["updated_at"] = resolved_updated_at
    return state


def _owned_skills_key_from_checkpoint_blob(
    serde: Any,
    *,
    checkpoint_type: str | None,
    checkpoint_blob: bytes | memoryview | None,
) -> Any:
    if not checkpoint_blob:
        return None
    checkpoint = serde.loads_typed((checkpoint_type or "msgpack", bytes(checkpoint_blob)))
    if not isinstance(checkpoint, dict):
        return None
    channel_values = checkpoint.get("channel_values") or {}
    if not isinstance(channel_values, dict):
        return None
    return channel_values.get("last_owned_skills_key")


def _owned_skills_key_from_checkpoint_json(checkpoint: dict[str, Any]) -> Any:
    channel_values = checkpoint.get("channel_values") or {}
    if not isinstance(channel_values, dict):
        return None
    return channel_values.get("last_owned_skills_key")


async def list_user_session_summaries(
    checkpointer: BaseCheckpointSaver,
    user_id: str,
    *,
    limit: int = 50,
) -> list[dict[str, Any]]:
    """Return lightweight session rows for history listing."""
    thread_ids = await list_user_thread_ids(checkpointer, user_id, limit=limit)
    if not thread_ids:
        return []
    if _checkpointer_is_memory(checkpointer):
        return await _load_session_list_summaries_memory(checkpointer, thread_ids)
    if is_postgres_checkpointer(checkpointer):
        return await _load_session_list_summaries_postgres(checkpointer, thread_ids)
    return await _load_session_list_summaries_sqlite(
        resolve_checkpoint_db_path(),
        checkpointer,
        thread_ids,
    )


async def _load_session_list_summaries_memory(
    checkpointer: BaseCheckpointSaver,
    thread_ids: list[str],
) -> list[dict[str, Any]]:
    summaries: list[dict[str, Any]] = []
    for thread_id in thread_ids:
        config = {"configurable": {"thread_id": thread_id}}
        checkpoint_tuple = await checkpointer.aget_tuple(config)
        if checkpoint_tuple is None:
            continue
        channel_values = checkpoint_tuple.checkpoint.get("channel_values") or {}
        messages = [
            message
            for message in channel_values.get("messages", []) or []
            if isinstance(message, BaseMessage)
        ]
        if messages:
            title = first_user_message_title(messages)
            message_count = len(messages)
        else:
            write_chunks = _memory_message_write_chunks(checkpointer, thread_id)
            title, message_count = _title_and_count_from_message_writes(
                checkpointer.serde,
                first_write=write_chunks[0] if write_chunks else None,
                message_writes=write_chunks,
            )
        item = _build_session_list_item(
            thread_id,
            title=title,
            message_count=message_count,
            owned_skills_key=channel_values.get("last_owned_skills_key"),
            injected_selected_skills=channel_values.get("injected_selected_skills"),
        )
        if item is not None:
            summaries.append(item)
    return summaries


def _memory_message_write_chunks(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> list[tuple[str, bytes]]:
    writes = _memory_message_writes_with_timestamps(checkpointer, thread_id)
    return [(write_type, value) for _cp, write_type, value, _at in writes]


def _memory_checkpoint_ts_by_id(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> dict[str, str | None]:
    storage = getattr(checkpointer, "storage", None)
    if not isinstance(storage, dict):
        return {}
    ns_map = storage.get(thread_id)
    if not isinstance(ns_map, dict):
        return {}
    ts_by_id: dict[str, str | None] = {}
    for _checkpoint_ns, checkpoint_map in ns_map.items():
        if not isinstance(checkpoint_map, dict):
            continue
        for checkpoint_id, entry in checkpoint_map.items():
            if not isinstance(entry, (list, tuple)) or not entry:
                continue
            checkpoint = checkpointer.serde.loads_typed(entry[0])
            ts_by_id[str(checkpoint_id)] = _checkpoint_ts(checkpoint)
    return ts_by_id


def _memory_message_writes_with_timestamps(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> list[tuple[str, str, bytes, str | None]]:
    writes = getattr(checkpointer, "writes", None)
    if not isinstance(writes, dict):
        return []
    ts_by_id = _memory_checkpoint_ts_by_id(checkpointer, thread_id)
    chunks: list[tuple[str, int, int, str, bytes, str | None]] = []
    for key, entries in writes.items():
        if not isinstance(key, tuple) or len(key) < 3:
            continue
        entry_thread_id, _checkpoint_ns, checkpoint_id = key[:3]
        if entry_thread_id != thread_id:
            continue
        if not isinstance(entries, list):
            continue
        at = ts_by_id.get(str(checkpoint_id))
        for entry in entries:
            if not isinstance(entry, (list, tuple)) or len(entry) < 4:
                continue
            _task_id, channel, write_type, value = entry[:4]
            if channel != "messages":
                continue
            chunks.append((checkpoint_id, 0, 0, write_type, value, at))
    chunks.sort(key=lambda item: (item[0], item[1], item[2]))
    return [
        (checkpoint_id, write_type, value, at)
        for checkpoint_id, _idx, _ord, write_type, value, at in chunks
    ]


async def _postgres_latest_checkpoint_ts(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> str | None:
    async with borrow_postgres_connection(checkpointer) as db:
        async with db.cursor() as cur:
            await cur.execute(
                """
                SELECT checkpoint->>'ts' AS ts
                FROM checkpoints
                WHERE thread_id = %s
                ORDER BY checkpoint_id DESC
                LIMIT 1
                """,
                (thread_id,),
            )
            row = await cur.fetchone()
    if not row:
        return None
    if isinstance(row, dict):
        return row.get("ts")
    return row[0]


async def _postgres_message_writes_with_timestamps(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> list[tuple[str, bytes, str | None]]:
    async with timed_pg_op("load_session_state.message_writes", thread_id=thread_id):
        async with borrow_postgres_connection(checkpointer) as db:
            async with db.cursor() as cur:
                await cur.execute(
                    """
                    SELECT w.type, w.blob, c.checkpoint->>'ts' AS ts
                    FROM checkpoint_writes w
                    JOIN checkpoints c
                      ON c.thread_id = w.thread_id
                     AND c.checkpoint_id = w.checkpoint_id
                    WHERE w.thread_id = %s AND w.channel = 'messages'
                    ORDER BY w.checkpoint_id ASC, w.idx ASC
                    """,
                    (thread_id,),
                )
                rows = await cur.fetchall()
    log_pg_query_result(
        "load_session_state.message_writes",
        thread_id=thread_id,
        rows=rows,
    )
    result: list[tuple[str, bytes, str | None]] = []
    for row in rows:
        if isinstance(row, dict):
            result.append((row["type"], row["blob"], row.get("ts")))
        else:
            result.append((row[0], row[1], row[2]))
    return result


async def _sqlite_latest_checkpoint_ts(
    db_path: Path,
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> str | None:
    import aiosqlite

    async with aiosqlite.connect(str(db_path)) as conn:
        async with conn.execute(
            """
            SELECT type, checkpoint
            FROM checkpoints
            WHERE thread_id = ?
            ORDER BY checkpoint_id DESC
            LIMIT 1
            """,
            (thread_id,),
        ) as cursor:
            row = await cursor.fetchone()
    if row is None:
        return None
    checkpoint = checkpointer.serde.loads_typed((row[0], row[1]))
    return _checkpoint_ts(checkpoint)


async def _sqlite_message_writes_with_timestamps(
    db_path: Path,
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> list[tuple[str, bytes, str | None]]:
    import aiosqlite

    async with aiosqlite.connect(str(db_path)) as conn:
        async with conn.execute(
            """
            SELECT w.type, w.value, c.type, c.checkpoint
            FROM writes w
            JOIN checkpoints c
              ON c.thread_id = w.thread_id
             AND c.checkpoint_id = w.checkpoint_id
            WHERE w.thread_id = ? AND w.channel = 'messages'
            ORDER BY w.checkpoint_id ASC, w.idx ASC
            """,
            (thread_id,),
        ) as cursor:
            rows = await cursor.fetchall()

    result: list[tuple[str, bytes, str | None]] = []
    for write_type, write_blob, checkpoint_type, checkpoint_blob in rows:
        checkpoint = checkpointer.serde.loads_typed((checkpoint_type, checkpoint_blob))
        result.append((write_type, write_blob, _checkpoint_ts(checkpoint)))
    return result


async def _load_session_list_summaries_postgres(
    checkpointer: BaseCheckpointSaver,
    thread_ids: list[str],
) -> list[dict[str, Any]]:
    async with timed_pg_op(
        "load_session_list_summaries",
        extra={"thread_count": len(thread_ids)},
    ):
        async with borrow_postgres_connection(checkpointer) as db:
            async with db.cursor() as cur:
                await cur.execute(
                    """
                    SELECT DISTINCT ON (thread_id)
                        thread_id, type, checkpoint
                    FROM checkpoints
                    WHERE thread_id = ANY(%s)
                    ORDER BY thread_id, checkpoint_id DESC
                    """,
                    (thread_ids,),
                )
                latest_rows = await cur.fetchall()
                await cur.execute(
                    """
                    SELECT DISTINCT ON (thread_id)
                        thread_id, type, blob
                    FROM checkpoint_writes
                    WHERE thread_id = ANY(%s) AND channel = 'messages'
                    ORDER BY thread_id, checkpoint_id ASC, idx ASC
                    """,
                    (thread_ids,),
                )
                first_rows = await cur.fetchall()
        log_pg_query_result(
            "load_session_list_summaries.latest",
            extra={"thread_count": len(thread_ids)},
            rows=latest_rows,
        )

    message_count_by_thread = await _message_counts_for_threads_postgres(
        checkpointer,
        thread_ids,
    )

    return _session_list_items_from_write_rows(
        checkpointer.serde,
        thread_ids,
        latest_rows=latest_rows,
        first_rows=first_rows,
        message_count_by_thread=message_count_by_thread,
        resolve_owned_skills_key=lambda row: _owned_skills_key_from_checkpoint_json(
            row["checkpoint"],
        ),
        parse_write_row=_postgres_write_row,
    )


async def _message_counts_for_threads_postgres(
    checkpointer: BaseCheckpointSaver,
    thread_ids: list[str],
) -> dict[str, int]:
    counts: dict[str, int] = {}
    for thread_id in thread_ids:
        writes = await _postgres_message_writes_for_thread(checkpointer, thread_id)
        counts[thread_id] = _message_count_from_writes(checkpointer.serde, writes)
    return counts


async def _message_counts_for_threads_sqlite(
    db_path: Path,
    checkpointer: BaseCheckpointSaver,
    thread_ids: list[str],
) -> dict[str, int]:
    counts: dict[str, int] = {}
    for thread_id in thread_ids:
        writes = await _sqlite_message_writes_for_thread(db_path, thread_id)
        counts[thread_id] = _message_count_from_writes(checkpointer.serde, writes)
    return counts


async def _load_session_list_summaries_sqlite(
    db_path: Path,
    checkpointer: BaseCheckpointSaver,
    thread_ids: list[str],
) -> list[dict[str, Any]]:
    import aiosqlite

    placeholders = ",".join("?" for _ in thread_ids)
    latest_query = f"""
        SELECT c.thread_id, c.type, c.checkpoint
        FROM checkpoints AS c
        INNER JOIN (
            SELECT thread_id, MAX(checkpoint_id) AS checkpoint_id
            FROM checkpoints
            WHERE thread_id IN ({placeholders})
            GROUP BY thread_id
        ) AS latest
            ON c.thread_id = latest.thread_id
           AND c.checkpoint_id = latest.checkpoint_id
    """
    first_query = f"""
        SELECT w.thread_id, w.type, w.value
        FROM writes AS w
        INNER JOIN (
            SELECT thread_id, MIN(checkpoint_id) AS checkpoint_id
            FROM writes
            WHERE thread_id IN ({placeholders}) AND channel = 'messages'
            GROUP BY thread_id
        ) AS first_write
            ON w.thread_id = first_write.thread_id
           AND w.checkpoint_id = first_write.checkpoint_id
        WHERE w.channel = 'messages'
        ORDER BY w.thread_id, w.idx ASC
    """
    async with aiosqlite.connect(str(db_path)) as conn:
        async with conn.execute(latest_query, thread_ids) as cursor:
            latest_rows = await cursor.fetchall()
        async with conn.execute(first_query, thread_ids) as cursor:
            first_rows = await cursor.fetchall()

    message_count_by_thread = await _message_counts_for_threads_sqlite(
        db_path,
        checkpointer,
        thread_ids,
    )

    return _session_list_items_from_write_rows(
        checkpointer.serde,
        thread_ids,
        latest_rows=latest_rows,
        first_rows=first_rows,
        message_count_by_thread=message_count_by_thread,
        resolve_owned_skills_key=lambda row: _owned_skills_key_from_checkpoint_blob(
            checkpointer.serde,
            checkpoint_type=row[1],
            checkpoint_blob=row[2],
        ),
        parse_write_row=_sqlite_write_row,
    )


def _sqlite_write_row(row: tuple[Any, ...]) -> tuple[str, str, bytes]:
    thread_id, write_type, write_blob = row
    return thread_id, write_type, write_blob


def _postgres_write_row(row: dict[str, Any]) -> tuple[str, str, bytes]:
    return row["thread_id"], row["type"], row["blob"]


def _session_list_items_from_write_rows(
    serde: Any,
    thread_ids: list[str],
    *,
    latest_rows: list[Any],
    first_rows: list[Any],
    message_count_by_thread: dict[str, int],
    resolve_owned_skills_key: Any,
    parse_write_row: Any,
) -> list[dict[str, Any]]:
    latest_by_thread: dict[str, Any] = {}
    for row in latest_rows:
        if isinstance(row, dict):
            latest_by_thread[str(row["thread_id"])] = row
        else:
            latest_by_thread[str(row[0])] = row

    first_by_thread: dict[str, tuple[str, bytes]] = {}
    for row in first_rows:
        thread_id, write_type, write_blob = parse_write_row(row)
        first_by_thread.setdefault(thread_id, (write_type, write_blob))

    summaries: list[dict[str, Any]] = []
    for thread_id in thread_ids:
        latest_row = latest_by_thread.get(thread_id)
        if latest_row is None:
            continue
        owned_key = resolve_owned_skills_key(latest_row)
        title = _title_from_first_write(serde, first_by_thread.get(thread_id))
        message_count = message_count_by_thread.get(thread_id, 0)
        item = _build_session_list_item(
            thread_id,
            title=title,
            message_count=message_count,
            owned_skills_key=owned_key,
        )
        if item is not None:
            summaries.append(item)
    return summaries


async def load_session_state_from_checkpointer(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> dict[str, Any]:
    """Load session state for detail/replay without compiling an agent."""
    if _checkpointer_is_memory(checkpointer):
        return await _load_session_state_from_checkpointer_memory(checkpointer, thread_id)
    if is_postgres_checkpointer(checkpointer):
        return await _load_session_state_from_checkpointer_postgres(checkpointer, thread_id)
    return await _load_session_state_from_checkpointer_sqlite(
        resolve_checkpoint_db_path(),
        checkpointer,
        thread_id,
    )


async def _load_session_state_from_checkpointer_memory(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> dict[str, Any]:
    config = {"configurable": {"thread_id": thread_id}}
    checkpoint_tuple = await checkpointer.aget_tuple(config)
    if checkpoint_tuple is None:
        msg = "session not found or empty"
        raise ValueError(msg)
    channel_values = dict(checkpoint_tuple.checkpoint.get("channel_values") or {})
    updated_at = _checkpoint_ts(checkpoint_tuple.checkpoint)
    messages = [
        message
        for message in channel_values.get("messages", []) or []
        if isinstance(message, BaseMessage)
    ]
    message_timestamps: list[str | None] = []
    if not messages:
        write_chunks = _memory_message_writes_with_timestamps(checkpointer, thread_id)
        message_writes = [
            (write_type, value, at) for _cp, write_type, value, at in write_chunks
        ]
        messages, message_timestamps = _reconstruct_messages_from_writes_with_timestamps(
            checkpointer.serde,
            message_writes,
        )
    if not messages:
        msg = "session not found or empty"
        raise ValueError(msg)
    return _session_state_from_channel_values(
        thread_id,
        channel_values,
        messages,
        message_timestamps=message_timestamps,
        updated_at=updated_at,
    )


async def _load_session_state_from_checkpointer_postgres(
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> dict[str, Any]:
    config = {"configurable": {"thread_id": thread_id}}
    async with timed_pg_op("load_session_state.aget_tuple", thread_id=thread_id):
        checkpoint_tuple = await checkpointer.aget_tuple(config)
    if checkpoint_tuple is None:
        msg = "session not found or empty"
        raise ValueError(msg)

    message_writes = await _postgres_message_writes_with_timestamps(
        checkpointer,
        thread_id,
    )
    messages, message_timestamps = _reconstruct_messages_from_writes_with_timestamps(
        checkpointer.serde,
        message_writes,
    )
    logger.info(
        "postgres load_session_state reconstructed thread_id=%s "
        "write_rows=%s message_count=%s",
        thread_id,
        len(message_writes),
        len(messages),
    )
    if not messages:
        msg = "session not found or empty"
        raise ValueError(msg)
    updated_at = await _postgres_latest_checkpoint_ts(checkpointer, thread_id)
    channel_values = dict(checkpoint_tuple.checkpoint.get("channel_values") or {})
    return _session_state_from_channel_values(
        thread_id,
        channel_values,
        messages,
        message_timestamps=message_timestamps,
        updated_at=updated_at,
    )


async def _load_session_state_from_checkpointer_sqlite(
    db_path: Path,
    checkpointer: BaseCheckpointSaver,
    thread_id: str,
) -> dict[str, Any]:
    config = {"configurable": {"thread_id": thread_id}}
    checkpoint_tuple = await checkpointer.aget_tuple(config)
    if checkpoint_tuple is None:
        msg = "session not found or empty"
        raise ValueError(msg)

    message_writes = await _sqlite_message_writes_with_timestamps(
        db_path,
        checkpointer,
        thread_id,
    )
    messages, message_timestamps = _reconstruct_messages_from_writes_with_timestamps(
        checkpointer.serde,
        message_writes,
    )
    if not messages:
        msg = "session not found or empty"
        raise ValueError(msg)
    updated_at = await _sqlite_latest_checkpoint_ts(db_path, checkpointer, thread_id)
    channel_values = dict(checkpoint_tuple.checkpoint.get("channel_values") or {})
    return _session_state_from_channel_values(
        thread_id,
        channel_values,
        messages,
        message_timestamps=message_timestamps,
        updated_at=updated_at,
    )


async def load_session_state(agent: Any, thread_id: str) -> dict[str, Any]:
    """Load checkpoint conversation state for one chat thread."""
    config = {"configurable": {"thread_id": thread_id}}
    state = await agent.aget_state(config)
    values = dict(state.values or {})
    messages = [message for message in values.get("messages", []) if isinstance(message, BaseMessage)]
    owned, selected = parse_owned_skills_key(values.get("last_owned_skills_key"))
    if not owned:
        injected = values.get("injected_selected_skills") or []
        selected = [str(name) for name in injected]
    token_usage = values.get("token_usage") or {}
    result: dict[str, Any] = {
        "thread_id": thread_id,
        "messages": messages,
        "owned_skills": owned,
        "selected_skills": selected,
        "token_usage": token_usage,
        "message_count": len(messages),
    }
    for key in (
        "debug_fork_branch_at",
        "debug_fork_full_message_count",
        "debug_fork_first_chat_done",
    ):
        if key in values and values[key] is not None:
            result[key] = values[key]
    return result


def _fork_extra_state_from_source(
    source_values: dict[str, Any],
) -> dict[str, Any]:
    """Copy checkpoint fields that are safe to carry into a debug fork."""
    extra: dict[str, Any] = {}
    for key in (
        "last_owned_skills_key",
        "injected_selected_skills",
        "token_usage",
        "token_usage_message_ids",
        "last_context_input_tokens",
        "compression_count",
        "compression_archives",
        "last_compression_at",
    ):
        if key in source_values and source_values[key] is not None:
            extra[key] = source_values[key]
    return extra


def session_id_from_chat_thread_id(thread_id: str) -> str | None:
    """Return session id embedded in a chat checkpoint thread id."""
    parsed = parse_chat_thread_id(thread_id)
    if parsed is None:
        return None
    _, session_id = parsed
    return session_id


def is_debug_fork_session_id(session_id: str | None) -> bool:
    """Return whether a session id represents a debug fork thread."""
    if not session_id:
        return False
    return parse_debug_fork_session_id(session_id) is not None


def debug_fork_branch_index(
    thread_id: str | None,
    checkpoint_values: dict[str, Any] | None = None,
) -> int | None:
    """Return the branch message index for one debug fork thread."""
    session_id = session_id_from_chat_thread_id(thread_id or "")
    if not session_id:
        return None
    fork_meta = parse_debug_fork_session_id(session_id)
    if fork_meta is None:
        return None
    values = checkpoint_values or {}
    branch_at = values.get("debug_fork_branch_at")
    if branch_at is None:
        branch_at = fork_meta.get("branch_at_message_index")
    if branch_at is None:
        return None
    return int(branch_at)


async def prepare_debug_fork_checkpoint_for_chat(
    agent: Any,
    stream_config: dict[str, Any] | None,
    checkpoint_values: dict[str, Any],
    *,
    truncate_to_branch: bool = False,
) -> dict[str, Any]:
    """Truncate a debug-fork checkpoint before the first replacement chat.

    Debug-fork threads copy the full source transcript so the UI can gray out
    the selected user message and everything after it. The first chat must drop
    that user message (and later turns) so the new prompt *replaces* it; keeping
    ``messages[:branch_at + 1]`` would leave two consecutive HumanMessages.

    Later chats must not truncate again or newly appended turns would be wiped.
    Prefer checkpoint metadata written at fork/truncate time. For legacy forks
    without that metadata, honor ``truncate_to_branch`` from the client.
    """
    if not stream_config:
        return checkpoint_values

    thread_id = str(stream_config.get("configurable", {}).get("thread_id", ""))
    session_id = session_id_from_chat_thread_id(thread_id)
    if not is_debug_fork_session_id(session_id):
        return checkpoint_values

    if checkpoint_values.get("debug_fork_first_chat_done"):
        return checkpoint_values

    branch_at = debug_fork_branch_index(thread_id, checkpoint_values)
    if branch_at is None:
        return checkpoint_values

    messages = list(checkpoint_values.get("messages", []) or [])
    # Keep only turns strictly before the edited user message.
    if len(messages) <= branch_at:
        return checkpoint_values

    full_count = checkpoint_values.get("debug_fork_full_message_count")
    if full_count is not None:
        if len(messages) != int(full_count):
            # Already diverged from the duplicated source snapshot.
            return checkpoint_values
        should_truncate = True
    else:
        # Legacy forks: only truncate when the client still asks for it.
        should_truncate = bool(truncate_to_branch)
    if not should_truncate:
        return checkpoint_values

    truncated = messages[:branch_at]
    full_message_count = (
        int(full_count) if full_count is not None else len(messages)
    )
    await _replace_thread_messages(
        agent,
        stream_config,
        truncated,
        extra_state={
            "debug_fork_branch_at": branch_at,
            "debug_fork_full_message_count": full_message_count,
            "debug_fork_first_chat_done": True,
        },
    )
    state = await load_session_state(agent, thread_id)
    merged = dict(checkpoint_values)
    merged.update(state)
    merged["messages"] = truncated
    merged["debug_fork_branch_at"] = branch_at
    merged["debug_fork_full_message_count"] = full_message_count
    merged["debug_fork_first_chat_done"] = True
    return merged


async def _thread_exists(checkpointer: BaseCheckpointSaver, thread_id: str) -> bool:
    config = {"configurable": {"thread_id": thread_id}}
    existing = await checkpointer.aget_tuple(config)
    return existing is not None


def validate_branch_at_message_index(
    messages: list[BaseMessage],
    branch_at_message_index: int,
) -> None:
    """Ensure the branch index points at a user message."""
    if branch_at_message_index < 0 or branch_at_message_index >= len(messages):
        msg = (
            f"branch_at_message_index out of range: {branch_at_message_index} "
            f"(message_count={len(messages)})"
        )
        raise InvalidBranchIndexError(msg)
    if not isinstance(messages[branch_at_message_index], HumanMessage):
        msg = (
            "branch_at_message_index must reference a HumanMessage, "
            f"got {type(messages[branch_at_message_index]).__name__}"
        )
        raise InvalidBranchIndexError(msg)


async def fork_session_for_debug(
    agent: Any,
    checkpointer: BaseCheckpointSaver,
    *,
    user_id: str,
    source_session_id: str,
    branch_at_message_index: int,
    chat_thread_id_fn: Any,
) -> dict[str, Any]:
    """Fork one session at a user-message node into a new debug session."""
    source_thread_id = chat_thread_id_fn(user_id, source_session_id)
    source_config = {"configurable": {"thread_id": source_thread_id}}
    source_state = await load_session_state(agent, source_thread_id)
    if source_state["message_count"] == 0:
        msg = "source session not found or empty"
        raise ValueError(msg)
    validate_branch_at_message_index(source_state["messages"], branch_at_message_index)

    message_count = source_state["message_count"]
    new_session_id, forked_at_ms = build_debug_fork_session_id(
        source_session_id,
        branch_at_message_index=branch_at_message_index,
    )
    target_thread_id = chat_thread_id_fn(user_id, new_session_id)
    if await _thread_exists(checkpointer, target_thread_id):
        raise ForkTargetExistsError(target_thread_id)

    target_config = {"configurable": {"thread_id": target_thread_id}}
    await duplicate_thread_checkpoints(
        checkpointer,
        source_thread_id,
        target_thread_id,
    )

    # Record fork metadata on the duplicated checkpoint. Truncation itself is
    # deferred until the first chat so the UI can still show the full source
    # transcript with inactive (gray) messages past the branch point.
    await _aupdate_agent_state(
        agent,
        target_config,
        {
            "debug_fork_branch_at": branch_at_message_index,
            "debug_fork_full_message_count": message_count,
            "debug_fork_first_chat_done": False,
        },
    )

    target_state = await load_session_state(agent, target_thread_id)
    if target_state["message_count"] != message_count:
        msg = (
            "fork checkpoint write failed: "
            f"expected {message_count} messages, got {target_state['message_count']}"
        )
        raise ForkCheckpointWriteError(msg)
    return session_detail_payload(
        session_id=new_session_id,
        thread_id=target_thread_id,
        state=target_state,
        source_session_id=source_session_id,
        branch_at_message_index=branch_at_message_index,
        forked_at_ms=forked_at_ms,
    )


def owned_skills_key_from_lists(
    owned_skills: list[str],
    selected_skills: list[str] | None = None,
) -> str:
    """Build a checkpoint-style owned skills key."""
    return selection_key(list(owned_skills), list(selected_skills or []))
