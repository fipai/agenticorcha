"""Dify conversation history API（联调友好：反查 / 最近列表 / seed）。"""

from __future__ import annotations

import logging
from typing import Any

from fastapi import APIRouter, HTTPException, Query, Request
from langgraph.graph.state import CompiledStateGraph
from pydantic import BaseModel, Field

from dify.dify_session_graph import (
    list_recent_conversation_threads,
    resolve_conversation_messages,
    seed_conversation_messages,
)

logger = logging.getLogger(__name__)

dify_conversation_router = APIRouter(prefix="/api/v1/dify", tags=["dify-conversation"])


def _session_graph(request: Request) -> CompiledStateGraph:
    graph = getattr(request.app.state, "dify_session_graph", None)
    if graph is None:
        raise HTTPException(status_code=503, detail="Dify session graph is not ready")
    return graph


class SeedTurn(BaseModel):
    query: str = Field(..., description="用户问题")
    answer: str = Field("", description="助手回复")


class SeedRequest(BaseModel):
    agenticorcha_conversation_id: str = Field("", description="可选，爱思侧会话 ID")
    turns: list[SeedTurn] = Field(
        default_factory=lambda: [
            SeedTurn(query="你好", answer="你好！今天有什么可以帮你的吗？"),
        ],
        description="要写入的多轮对话",
    )


@dify_conversation_router.get("/conversations/recent")
async def list_recent_conversations(
    request: Request,
    limit: int = Query(default=20, ge=1, le=100),
) -> dict[str, Any]:
    """列出最近会话 thread_id（独立短连接查库，不占用 checkpointer）。"""
    import asyncio

    _session_graph(request)  # 仅确认服务已就绪
    try:
        items = await asyncio.wait_for(
            list_recent_conversation_threads(limit=limit),
            timeout=8,
        )
    except asyncio.TimeoutError:
        logger.error("list recent conversations timeout")
        raise HTTPException(status_code=504, detail="list recent timeout") from None
    except Exception as exc:
        logger.exception("list recent conversations failed")
        raise HTTPException(status_code=500, detail=f"list recent failed: {exc}") from exc
    return {
        "count": len(items),
        "items": items,
        "hint": "用 messages_path 或 by_agenticorcha_path 查看详情；本接口只返回 thread_id 列表",
    }


@dify_conversation_router.get("/sessions/by-agenticorcha/{agenticorcha_conversation_id}")
async def get_by_agenticorcha_conversation_id(
    agenticorcha_conversation_id: str,
    request: Request,
) -> dict[str, Any]:
    """用爱思请求里的 conversation_id 反查 dify id + 历史。

    网关联调：你请求体里写了什么 conversation_id，这里就填什么。
    """
    graph = _session_graph(request)
    cid = agenticorcha_conversation_id.strip()
    if not cid:
        raise HTTPException(status_code=400, detail="agenticorcha_conversation_id is required")
    data = await resolve_conversation_messages(graph, cid)
    data["messages_path"] = (
        f"/api/v1/dify/conversations/{data.get('dify_conversation_id') or cid}/messages"
    )
    return data


@dify_conversation_router.get("/conversations/{conversation_id}/messages")
async def get_conversation_messages(conversation_id: str, request: Request) -> dict:
    """按 Dify conversation_id（Chatflow sys.conversation_id）查询；也兼容爱思 id。"""
    graph = _session_graph(request)
    cid = conversation_id.strip()
    if not cid:
        raise HTTPException(status_code=400, detail="conversation_id is required")
    try:
        return await resolve_conversation_messages(graph, cid)
    except Exception as exc:
        logger.exception("load conversation messages failed")
        raise HTTPException(status_code=500, detail=f"load conversation failed: {exc}") from exc


@dify_conversation_router.post("/conversations/{conversation_id}/seed")
async def seed_conversation(
    conversation_id: str,
    body: SeedRequest,
    request: Request,
) -> dict[str, Any]:
    """写入测试历史，方便只在 Dify 画布里测 HTTP 节点。

    conversation_id 填画布里的 sys.conversation_id，或任意测试 UUID。
    """
    graph = _session_graph(request)
    cid = conversation_id.strip()
    if not cid:
        raise HTTPException(status_code=400, detail="conversation_id is required")
    try:
        turns = [{"query": t.query, "answer": t.answer} for t in body.turns]
        if not turns:
            raise HTTPException(status_code=400, detail="turns must not be empty")
        data = await seed_conversation_messages(
            graph,
            dify_conversation_id=cid,
            agenticorcha_conversation_id=body.agenticorcha_conversation_id or cid,
            turns=turns,
        )
        data["messages_path"] = f"/api/v1/dify/conversations/{cid}/messages"
        return data
    except HTTPException:
        raise
    except Exception as exc:
        logger.exception("seed conversation failed")
        raise HTTPException(status_code=500, detail=f"seed failed: {exc}") from exc
