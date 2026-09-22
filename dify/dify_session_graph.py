"""LangGraph session graph: persist Dify multi-turn state (graph branch pattern).

Messages are stored with thread_id = dify_conversation_id so Chatflow can query
via sys.conversation_id. App-side conversation_id only keeps the ID mapping.
"""

from __future__ import annotations

import logging
import os
from typing import Annotated, Any

from langchain_core.messages import AIMessage, AnyMessage, HumanMessage
from langgraph.checkpoint.base import BaseCheckpointSaver
from langgraph.constants import END, START
from langgraph.graph import StateGraph, add_messages
from langgraph.graph.state import CompiledStateGraph
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)


class DifySessionState(BaseModel):
    """Per-thread session state stored in LangGraph checkpoint (LangGraphState-like)."""

    messages: Annotated[list[AnyMessage], add_messages] = Field(default_factory=list)
    dify_conversation_id: str = ""
    agenticorcha_conversation_id: str = ""
    last_query: str = ""


def _session_node(state: DifySessionState) -> dict[str, Any]:
    return {}


def build_dify_session_graph(
    checkpointer: BaseCheckpointSaver | None,
) -> CompiledStateGraph:
    """Compile a minimal graph whose checkpoint holds Dify session + messages."""
    graph = StateGraph(DifySessionState)
    graph.add_node("session", _session_node)
    graph.add_edge(START, "session")
    graph.add_edge("session", END)
    return graph.compile(checkpointer=checkpointer)


def thread_config(thread_id: str) -> dict[str, Any]:
    return {"configurable": {"thread_id": thread_id}}


async def load_dify_conversation_id(
    graph: CompiledStateGraph,
    conversation_id: str,
) -> str:
    """Read Dify conversation_id for an app-side thread from LangGraph checkpoint."""
    snapshot = await graph.aget_state(thread_config(conversation_id))
    if not snapshot or not snapshot.values:
        return ""
    values = snapshot.values
    if isinstance(values, DifySessionState):
        return (values.dify_conversation_id or "").strip()
    value = values.get("dify_conversation_id") if isinstance(values, dict) else None
    return str(value).strip() if value else ""


async def save_dify_mapping(
    graph: CompiledStateGraph,
    conversation_id: str,
    *,
    dify_conversation_id: str,
    query: str = "",
) -> None:
    """Persist app conversation_id → dify_conversation_id mapping."""
    dify_id = dify_conversation_id.strip()
    if not dify_id:
        return
    await graph.aupdate_state(
        thread_config(conversation_id),
        {
            "dify_conversation_id": dify_id,
            "agenticorcha_conversation_id": conversation_id,
            "last_query": query,
        },
        as_node="session",
    )


async def append_dify_turn(
    graph: CompiledStateGraph,
    *,
    dify_conversation_id: str,
    agenticorcha_conversation_id: str,
    query: str,
    answer: str,
) -> None:
    """Append one Human/AI turn under thread_id = dify_conversation_id."""
    dify_id = dify_conversation_id.strip()
    if not dify_id or not query.strip():
        return
    await graph.aupdate_state(
        thread_config(dify_id),
        {
            "dify_conversation_id": dify_id,
            "agenticorcha_conversation_id": agenticorcha_conversation_id,
            "last_query": query,
            "messages": [
                HumanMessage(content=query),
                AIMessage(content=answer or ""),
            ],
        },
        as_node="session",
    )


async def save_dify_session(
    graph: CompiledStateGraph,
    conversation_id: str,
    *,
    dify_conversation_id: str,
    query: str,
    answer: str | None = None,
) -> None:
    """Save mapping; when answer is provided, also append messages on dify thread."""
    await save_dify_mapping(
        graph,
        conversation_id,
        dify_conversation_id=dify_conversation_id,
        query=query,
    )
    if answer is not None:
        await append_dify_turn(
            graph,
            dify_conversation_id=dify_conversation_id,
            agenticorcha_conversation_id=conversation_id,
            query=query,
            answer=answer,
        )


def _message_content(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts: list[str] = []
        for item in content:
            if isinstance(item, str):
                parts.append(item)
            elif isinstance(item, dict) and item.get("type") == "text":
                parts.append(str(item.get("text") or ""))
            else:
                parts.append(str(item))
        return "".join(parts)
    return str(content) if content is not None else ""


def serialize_message(msg: Any) -> dict[str, Any]:
    """Serialize LangChain message (aligned with graph branch background.py)."""
    role = getattr(msg, "type", None) or msg.__class__.__name__
    result: dict[str, Any] = {
        "role": role,
        "content": _message_content(getattr(msg, "content", "")),
    }
    if isinstance(msg, AIMessage) and msg.tool_calls:
        result["tool_calls"] = [
            {
                "id": tc.get("id", ""),
                "name": tc.get("name", ""),
                "args": tc.get("args", {}),
            }
            for tc in msg.tool_calls
        ]
    if getattr(msg, "id", None):
        result["id"] = msg.id
    return result


def empty_conversation_payload(conversation_id: str) -> dict[str, Any]:
    return {
        "conversation_id": conversation_id,
        "agenticorcha_conversation_id": "",
        "dify_conversation_id": conversation_id,
        "messages": [],
        "history_text": "",
        "message_count": 0,
    }


async def load_conversation_messages(
    graph: CompiledStateGraph,
    conversation_id: str,
) -> dict[str, Any] | None:
    """Load messages by thread_id (prefer dify_conversation_id for Chatflow)."""
    snapshot = await graph.aget_state(thread_config(conversation_id))
    if not snapshot or not snapshot.values:
        return None

    values = snapshot.values
    if isinstance(values, DifySessionState):
        messages = list(values.messages or [])
        dify_id = values.dify_conversation_id or conversation_id
        agenticorcha_id = values.agenticorcha_conversation_id or ""
        last_query = values.last_query or ""
    else:
        messages = list(values.get("messages") or [])
        dify_id = str(values.get("dify_conversation_id") or conversation_id)
        agenticorcha_id = str(values.get("agenticorcha_conversation_id") or "")
        last_query = str(values.get("last_query") or "")

    # 映射线程只有 id、没有 messages 时仍返回映射信息，便于排查
    if not messages:
        if dify_id or agenticorcha_id or last_query:
            return {
                "conversation_id": dify_id or conversation_id,
                "agenticorcha_conversation_id": agenticorcha_id,
                "dify_conversation_id": dify_id or conversation_id,
                "messages": [],
                "history_text": "",
                "message_count": 0,
                "last_query": last_query,
                "has_messages": False,
            }
        return None

    serialized = [serialize_message(m) for m in messages]
    history_lines: list[str] = []
    for item in serialized:
        role = item.get("role") or ""
        content = (item.get("content") or "").strip()
        if not content:
            continue
        if role in {"human", "user"}:
            history_lines.append(f"用户：{content}")
        elif role in {"ai", "assistant"}:
            history_lines.append(f"助手：{content}")
        else:
            history_lines.append(f"{role}：{content}")

    return {
        "conversation_id": dify_id,
        "agenticorcha_conversation_id": agenticorcha_id,
        "dify_conversation_id": dify_id,
        "messages": serialized,
        "history_text": "\n\n".join(history_lines),
        "message_count": len(serialized),
        "last_query": last_query,
        "has_messages": bool(serialized),
    }


async def resolve_conversation_messages(
    graph: CompiledStateGraph,
    conversation_id: str,
) -> dict[str, Any]:
    """按 dify id 或agenticorcha id 解析历史；找不到则返回空结构。"""
    cid = conversation_id.strip()
    data = await load_conversation_messages(graph, cid)
    if data is not None and data.get("has_messages"):
        return data

    dify_id = await load_dify_conversation_id(graph, cid)
    if dify_id and dify_id != cid:
        mapped = await load_conversation_messages(graph, dify_id)
        if mapped is not None:
            mapped["agenticorcha_conversation_id"] = mapped.get("agenticorcha_conversation_id") or cid
            mapped["lookup"] = {"agenticorcha_conversation_id": cid, "dify_conversation_id": dify_id}
            return mapped

    if data is not None:
        return data
    return empty_conversation_payload(cid)


async def list_recent_conversation_threads(
    *,
    limit: int = 20,
) -> list[dict[str, Any]]:
    """列出最近 checkpoint thread_id。

    重要：绝不在 checkpointer.alist / 同一条连接上嵌套 aget_state，
    否则会占死连接池，拖垮整个服务。
    这里用独立短连接只查 thread_id，不读 messages 正文。
    """
    limit = max(1, min(int(limit), 100))
    uri = os.getenv("PG_CHECKPOINT_URI", "").strip()
    if not uri:
        # MemorySaver 无法安全枚举，避免 alist 卡死
        logger.warning("list_recent skipped: PG_CHECKPOINT_URI not configured")
        return []

    thread_ids: list[str] = []
    try:
        from psycopg import AsyncConnection

        async with await AsyncConnection.connect(
            uri,
            autocommit=True,
            connect_timeout=3,
        ) as conn:
            async with conn.cursor() as cur:
                await cur.execute(
                    """
                    SELECT thread_id
                    FROM checkpoints
                    GROUP BY thread_id
                    ORDER BY MAX(checkpoint_id) DESC
                    LIMIT %s
                    """,
                    (limit,),
                )
                db_rows = await cur.fetchall()
                thread_ids = [str(row[0]) for row in db_rows if row and row[0]]
    except Exception:
        logger.exception("list_recent SQL failed")
        return []

    # 连接已释放后再组装结果；不在此处调用 graph.aget_state
    return [
        {
            "thread_id": tid,
            "dify_conversation_id": "",
            "agenticorcha_conversation_id": "",
            "message_count": None,
            "last_query": "",
            "has_messages": None,
            "messages_path": f"/api/v1/dify/conversations/{tid}/messages",
            "by_agenticorcha_path": f"/api/v1/dify/sessions/by-agenticorcha/{tid}",
        }
        for tid in thread_ids
    ]


async def seed_conversation_messages(
    graph: CompiledStateGraph,
    *,
    dify_conversation_id: str,
    agenticorcha_conversation_id: str = "",
    turns: list[dict[str, str]],
) -> dict[str, Any]:
    """写入测试对话，方便画布 HTTP 节点不经网关也能联调。"""
    dify_id = dify_conversation_id.strip()
    if not dify_id:
        raise ValueError("dify_conversation_id is required")
    agenticorcha_id = (agenticorcha_conversation_id or dify_id).strip()
    for turn in turns:
        query = str(turn.get("query") or turn.get("user") or "").strip()
        answer = str(turn.get("answer") or turn.get("assistant") or "").strip()
        if not query:
            continue
        await append_dify_turn(
            graph,
            dify_conversation_id=dify_id,
            agenticorcha_conversation_id=agenticorcha_id,
            query=query,
            answer=answer,
        )
    if agenticorcha_id:
        await save_dify_mapping(
            graph,
            agenticorcha_id,
            dify_conversation_id=dify_id,
            query=str(turns[-1].get("query") or "") if turns else "",
        )
    return await resolve_conversation_messages(graph, dify_id)
