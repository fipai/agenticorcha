from __future__ import annotations
"""
Gateway API Views - 统一入口

架构调整后：
- Gateway 只做入口分流
- 简单消息本地处理（通道一）
- 复杂消息代理到 RuntimeEngine（通道二三）
"""
import logging
import json
from typing import Optional

import httpx
from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import JSONResponse, Response, StreamingResponse
from pydantic import BaseModel, Field

from gateway.router import get_router
from gateway.channels.channel_base import ChatContext
from gateway.config_client import get_config_client
from gateway.auth import verify_request_identity
from gateway.settings import settings

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1", tags=["gateway"])


def _build_forward_headers(request: Request) -> dict:
    """Build headers for upstream proxying."""
    headers = {}
    for key in (
        "authorization",
        "x-tenant-id",
        "cookie",
        "x-trace-id",
        "x-run-id",
        "x-parent-run-id",
    ):
        value = request.headers.get(key)
        if value:
            headers[key] = value
    return headers


def _lineage_headers(request: Request) -> dict[str, str]:
    headers: dict[str, str] = {}
    for key in ("x-trace-id", "x-run-id", "x-parent-run-id"):
        value = request.headers.get(key)
        if value:
            headers[key] = value
    return headers


def _requires_tenant_scope(request: Request) -> bool:
    path = request.url.path
    if not path.startswith("/api/v1/platform/"):
        return False
    return not path.startswith("/api/v1/platform/auth/")


async def _inject_verified_identity(request: Request, headers: dict, gw) -> dict:
    identity = await verify_request_identity(request, gw.client)
    if identity.get("user_id") and not headers.get("x-user-id"):
        headers["x-user-id"] = identity["user_id"]
    if identity.get("tenant_id") and not headers.get("x-tenant-id"):
        headers["x-tenant-id"] = identity["tenant_id"]
    return headers


async def _proxy_json(
    request: Request,
    method: str,
    path: str,
    body: dict | None = None,
):
    del request, method, path, body
    return JSONResponse(
        content={"error": "deprecated adapter proxy removed"},
        status_code=410,
    )


def _runtime_base_url() -> str:
    cfg_value = get_config_client().get_config("gateway", "runtime_base_url")
    if isinstance(cfg_value, str) and cfg_value.strip():
        return cfg_value.strip().rstrip("/")
    return settings.runtime_base_url.rstrip("/")


def _control_base_url() -> str:
    cfg_value = get_config_client().get_config("gateway", "control_base_url")
    if isinstance(cfg_value, str) and cfg_value.strip():
        return cfg_value.strip().rstrip("/")
    return settings.control_base_url.rstrip("/")


def _agentbuilder_base_url() -> str:
    cfg_value = get_config_client().get_config("gateway", "agentbuilder_base_url")
    if isinstance(cfg_value, str) and cfg_value.strip():
        return cfg_value.strip().rstrip("/")
    return settings.agentbuilder_base_url.rstrip("/")


async def _proxy_agentbuilder_json(
    request: Request,
    method: str,
    path: str,
    body: dict | None = None,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    headers = _build_forward_headers(request)
    headers = await _inject_verified_identity(request, headers, gw)
    if not headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)

    query = dict(request.query_params)
    if "tenant_id" not in query:
        query["tenant_id"] = headers["x-tenant-id"]

    url = f"{_agentbuilder_base_url()}{path}"
    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            json=body,
            headers=headers if headers else None,
        )
    except Exception as e:
        logger.exception("AgentBuilder proxy failed")
        raise HTTPException(status_code=502, detail=f"AgentBuilder upstream error: {str(e)}")

    if resp.status_code == 204 or not resp.content:
        payload = {"success": True}
    else:
        try:
            payload = resp.json()
        except Exception:
            payload = {"error": "Invalid agentbuilder response", "raw": resp.text}
    return JSONResponse(content=payload, status_code=resp.status_code)


async def _proxy_runtime_json(
    request: Request,
    method: str,
    path: str,
    body: dict | None = None,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()

    forward_headers = {}
    auth = request.headers.get("authorization")
    if auth:
        forward_headers["authorization"] = auth
    tenant_header = request.headers.get("x-tenant-id")
    if tenant_header:
        forward_headers["x-tenant-id"] = tenant_header
    forward_headers.update(_lineage_headers(request))
    forward_headers = await _inject_verified_identity(request, forward_headers, gw)
    if _requires_tenant_scope(request) and not forward_headers.get("x-tenant-id"):
        return JSONResponse(
            content={"error": "X-Tenant-Id header is required"},
            status_code=400,
        )

    query = dict(request.query_params)
    tenant_id = forward_headers.get("x-tenant-id")
    if tenant_id and "tenant_id" not in query:
        query["tenant_id"] = tenant_id
    runtime_body = body
    if method.upper() in ("POST", "PUT", "PATCH") and isinstance(body, dict) and tenant_id:
        runtime_body = dict(body)
        if not runtime_body.get("tenant_id"):
            runtime_body["tenant_id"] = tenant_id

    url = f"{_runtime_base_url()}{path}"
    if method.upper() in ("POST", "PUT", "PATCH") and isinstance(runtime_body, dict):
        lineage = _lineage_headers(request)
        if lineage:
            runtime_body = dict(runtime_body)
            if path == "/runtime/execute":
                context_payload = runtime_body.get("context")
                if not isinstance(context_payload, dict):
                    context_payload = {}
                if lineage.get("x-trace-id") and not context_payload.get("trace_id"):
                    context_payload["trace_id"] = lineage["x-trace-id"]
                if lineage.get("x-run-id") and not context_payload.get("run_id"):
                    context_payload["run_id"] = lineage["x-run-id"]
                if lineage.get("x-parent-run-id") and not context_payload.get("parent_run_id"):
                    context_payload["parent_run_id"] = lineage["x-parent-run-id"]
                runtime_body["context"] = context_payload

    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            json=runtime_body,
            headers=forward_headers if forward_headers else None,
        )
    except Exception as e:
        logger.exception("Runtime proxy failed")
        raise HTTPException(status_code=502, detail=f"Runtime upstream error: {str(e)}")

    if resp.status_code == 204 or not resp.content:
        payload = {"success": True}
    else:
        try:
            payload = resp.json()
        except Exception:
            payload = {"error": "Invalid runtime response", "raw": resp.text}

    return JSONResponse(content=payload, status_code=resp.status_code)


async def _proxy_control_json(
    request: Request,
    method: str,
    path: str,
    body: dict | None = None,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()

    headers = {"authorization": f"Bearer {settings.control_api_token}"}
    tenant_header = request.headers.get("x-tenant-id")
    if tenant_header:
        headers["x-tenant-id"] = tenant_header
    headers.update(_lineage_headers(request))
    headers = await _inject_verified_identity(request, headers, gw)
    if _requires_tenant_scope(request) and not headers.get("x-tenant-id"):
        return JSONResponse(
            content={"error": "X-Tenant-Id header is required"},
            status_code=400,
        )

    query = dict(request.query_params)
    tenant_id = headers.get("x-tenant-id")
    if tenant_id and "tenant_id" not in query:
        query["tenant_id"] = tenant_id

    control_body = body
    if method.upper() in ("POST", "PUT", "PATCH") and isinstance(body, dict) and tenant_id:
        control_body = dict(body)
        if not control_body.get("tenant_id"):
            control_body["tenant_id"] = tenant_id

    url = f"{_control_base_url()}{path}"
    operator_id = await _resolve_operator_id(request)
    if operator_id:
        headers["x-operator-id"] = operator_id

    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            json=control_body,
            headers=headers,
        )
    except Exception as e:
        logger.exception("Control proxy failed")
        raise HTTPException(status_code=502, detail=f"Control upstream error: {str(e)}")

    if resp.status_code == 204 or not resp.content:
        payload = {"success": True}
    else:
        try:
            payload = resp.json()
        except Exception:
            payload = {"error": "Invalid control response", "raw": resp.text}
    return JSONResponse(content=payload, status_code=resp.status_code)


async def _proxy_control_raw(
    request: Request,
    method: str,
    path: str,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()

    headers = {"authorization": f"Bearer {settings.control_api_token}"}
    tenant_header = request.headers.get("x-tenant-id")
    if tenant_header:
        headers["x-tenant-id"] = tenant_header
    headers.update(_lineage_headers(request))
    headers = await _inject_verified_identity(request, headers, gw)
    if _requires_tenant_scope(request) and not headers.get("x-tenant-id"):
        return JSONResponse(
            content={"error": "X-Tenant-Id header is required"},
            status_code=400,
        )

    query = dict(request.query_params)
    tenant_id = headers.get("x-tenant-id")
    if tenant_id and "tenant_id" not in query:
        query["tenant_id"] = tenant_id

    operator_id = await _resolve_operator_id(request)
    if operator_id:
        headers["x-operator-id"] = operator_id

    url = f"{_control_base_url()}{path}"
    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            headers=headers,
        )
    except Exception as e:
        logger.exception("Control raw proxy failed")
        raise HTTPException(status_code=502, detail=f"Control upstream error: {str(e)}")

    content_type = resp.headers.get("content-type", "application/octet-stream")
    disposition = resp.headers.get("content-disposition")
    out_headers = {}
    if disposition:
        out_headers["Content-Disposition"] = disposition
    return Response(
        content=resp.content,
        status_code=resp.status_code,
        media_type=content_type.split(";")[0],
        headers=out_headers if out_headers else None,
    )


async def _proxy_runtime_raw(
    request: Request,
    method: str,
    path: str,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()

    headers = _lineage_headers(request)
    tenant_header = request.headers.get("x-tenant-id")
    if tenant_header:
        headers["x-tenant-id"] = tenant_header
    headers = await _inject_verified_identity(request, headers, gw)
    if _requires_tenant_scope(request) and not headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)

    query = dict(request.query_params)
    tenant_id = headers.get("x-tenant-id")
    if tenant_id and "tenant_id" not in query:
        query["tenant_id"] = tenant_id

    url = f"{_runtime_base_url()}{path}"
    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            headers=headers if headers else None,
        )
    except Exception as e:
        logger.exception("Runtime raw proxy failed")
        raise HTTPException(status_code=502, detail=f"Runtime upstream error: {str(e)}")

    content_type = resp.headers.get("content-type", "text/plain")
    return Response(
        content=resp.content,
        status_code=resp.status_code,
        media_type=content_type.split(";")[0],
    )


async def _proxy_infra_raw(
    request: Request,
    method: str,
    path: str,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()

    headers = _lineage_headers(request)
    tenant_header = request.headers.get("x-tenant-id")
    if tenant_header:
        headers["x-tenant-id"] = tenant_header
    headers = await _inject_verified_identity(request, headers, gw)

    url = f"{settings.infra_base_url.rstrip('/')}{path}"
    query = dict(request.query_params)
    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            headers=headers if headers else None,
        )
    except Exception as e:
        logger.exception("Infrastructure raw proxy failed")
        raise HTTPException(status_code=502, detail=f"Infrastructure upstream error: {str(e)}")

    content_type = resp.headers.get("content-type", "text/plain")
    return Response(
        content=resp.content,
        status_code=resp.status_code,
        media_type=content_type.split(";")[0],
    )


async def _proxy_infra_json(
    request: Request,
    method: str,
    path: str,
):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    headers = _lineage_headers(request)
    headers = await _inject_verified_identity(request, headers, gw)
    url = f"{settings.infra_base_url.rstrip('/')}{path}"
    query = dict(request.query_params)
    try:
        resp = await gw.client.request(
            method=method,
            url=url,
            params=query if query else None,
            headers=headers if headers else None,
        )
    except Exception as e:
        logger.exception("Infrastructure json proxy failed")
        raise HTTPException(status_code=502, detail=f"Infrastructure upstream error: {str(e)}")
    payload = resp.json() if resp.content else {"success": True}
    return JSONResponse(content=payload, status_code=resp.status_code)


async def _proxy_agentbuilder_json_health(request: Request):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    url = f"{_agentbuilder_base_url()}/health"
    try:
        resp = await gw.client.get(url)
    except Exception as e:
        logger.exception("AgentBuilder health proxy failed")
        raise HTTPException(status_code=502, detail=f"AgentBuilder upstream error: {str(e)}")
    payload = resp.json() if resp.content else {"success": True}
    return JSONResponse(content=payload, status_code=resp.status_code)


async def _proxy_control_health_json(request: Request):
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    url = f"{_control_base_url()}/health"
    headers = {"authorization": f"Bearer {settings.control_api_token}"}
    headers.update(_lineage_headers(request))
    try:
        resp = await gw.client.get(url, headers=headers)
    except Exception as e:
        logger.exception("Control health proxy failed")
        raise HTTPException(status_code=502, detail=f"Control upstream error: {str(e)}")
    payload = resp.json() if resp.content else {"success": True}
    return JSONResponse(content=payload, status_code=resp.status_code)


async def _resolve_operator_id(request: Request) -> str | None:
    """
    Resolve operator id from request context.

    Priority:
    1. explicit x-operator-id
    2. x-user-id
    3. infrastructure auth userinfo (from Authorization bearer)
    """
    explicit = request.headers.get("x-operator-id") or request.headers.get("x-user-id")
    if explicit:
        return explicit

    auth = request.headers.get("authorization")
    if not auth:
        return None

    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    headers = {"authorization": auth}
    tenant_id = request.headers.get("x-tenant-id")
    if tenant_id:
        headers["x-tenant-id"] = tenant_id

    try:
        resp = await gw.client.get(f"{settings.infra_base_url.rstrip('/')}/api/infra/auth/userinfo", headers=headers)
        if resp.status_code >= 400:
            return None
        payload = resp.json() if resp.content else {}
        user = payload.get("user") if isinstance(payload, dict) else None
        if not isinstance(user, dict):
            return None
        for key in ("id", "email", "username"):
            value = user.get(key)
            if value is not None and str(value).strip():
                return str(value).strip()
    except Exception:
        return None
    return None


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1)
    agent_id: Optional[str] = Field(None, description="Target agent ID for agent-specific chat")
    session_id: Optional[str] = None
    user_id: Optional[str] = None
    tenant_id: Optional[str] = None
    model: Optional[str] = None
    temperature: float = Field(0.7, ge=0, le=2)
    stream: bool = Field(False)
    channel_hint: Optional[str] = Field(None, description="auto / direct_llm / single_agent / multi_agent")
    context: Optional[dict] = Field(None, description="Custom context from client")

    model_config = {
        "json_schema_extra": {
            "examples": [{"message": "什么是光合作用？", "session_id": "sess_123"}]
        }
    }


class ChatV2Request(BaseModel):
    """AI Chat V2 - 完整AI服务接口"""
    message: str = Field(..., min_length=1)
    agent_id: Optional[str] = Field(None, description="Target agent ID for agent-specific chat")
    session_id: Optional[str] = None
    user_id: Optional[str] = None
    tenant_id: Optional[str] = None
    model: Optional[str] = None
    temperature: float = Field(0.7, ge=0, le=2)
    stream: bool = Field(False)
    channel_hint: Optional[str] = Field(None, description="强制通道: direct_llm / single_agent / multi_agent / auto")
    context: Optional[dict] = Field(None, description="客户定制context: system_prompt, tools, history等")

    model_config = {
        "json_schema_extra": {
            "examples": [{
                "message": "帮我分析今年的AI发展趋势",
                "session_id": "sess_abc123",
                "channel_hint": "auto",
                "context": {
                    "system_prompt": "你是一个专业的AI分析师",
                    "tools": ["web_search", "calculator"],
                    "max_tokens": 2000
                }
            }]
        }
    }


class ChatResponse(BaseModel):
    content: str
    channel: str
    metadata: dict = Field(default_factory=dict)
    error: Optional[str] = None


class RuntimeModeSwitchRequest(BaseModel):
    mode: str = Field(..., description="drill | prod")


def get_router_instance():
    return get_router()


@router.post("/chat/")
async def chat(request: ChatRequest):
    """
    统一聊天入口

    - channel_hint=direct_llm：强制走本地 LLM（简单问答）
    - channel_hint=single_agent/multi_agent：强制走对应通道
    - channel_hint=auto/空：自动路由
    """
    gw = get_router_instance()

    force_channel = request.channel_hint if request.channel_hint and request.channel_hint != "auto" else None
    extra = {}
    if request.agent_id:
        extra["agent_id"] = request.agent_id
    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        model=request.model,
        temperature=request.temperature,
        stream=request.stream,
        force_channel=force_channel,
        extra=extra if extra else None,
    )

    try:
        result = await gw.route(request.message, context)
        return ChatResponse(
            content=result.content or "",
            channel=result.channel,
            metadata=result.metadata or {},
            error=result.error,
        )
    except Exception as e:
        logger.exception("Gateway route error")
        raise HTTPException(status_code=500, detail=str(e))


@router.post("/chat/stream")
async def chat_stream(request: ChatRequest):
    """流式聊天入口"""
    gw = get_router_instance()

    force_channel = request.channel_hint if request.channel_hint and request.channel_hint != "auto" else None
    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        stream=True,
        force_channel=force_channel,
    )

    async def event_generator():
        try:
            async for chunk in gw.route_stream(request.message, context):
                yield chunk
        except Exception as e:
            yield f"event: error\ndata: {str(e)}\n\n"
        yield "event: done\ndata: \n\n"

    return StreamingResponse(
        event_generator(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache",
            "X-Accel-Buffering": "no",
        },
    )


@router.get("/chat/history/")
async def chat_history(
    request: Request,
    session_id: str,
    limit: int = 50,
    offset: int = 0,
):
    """
    获取对话历史记录

    - session_id: 会话 ID
    - limit: 返回消息数量上限（默认 50）
    - offset: 消息偏移量（默认 0）
    """
    gw = get_router_instance()
    tenant_id = request.headers.get("x-tenant-id", "1")

    # Proxy to runtime for chat history
    try:
        resp = await gw.client.get(
            f"{_runtime_base_url()}/runtime/chat/history",
            params={
                "session_id": session_id,
                "limit": limit,
                "offset": offset,
            },
            headers={
                "x-tenant-id": tenant_id,
                "authorization": request.headers.get("authorization", ""),
            },
            timeout=10.0,
        )
        if resp.status_code >= 400:
            return JSONResponse(
                content={"error": "Failed to fetch chat history", "detail": resp.text},
                status_code=resp.status_code,
            )
        return JSONResponse(content=resp.json() if resp.content else {"messages": []}, status_code=resp.status_code)
    except httpx.TimeoutException:
        return JSONResponse(content={"error": "Chat history request timeout"}, status_code=504)
    except Exception as e:
        logger.exception("Chat history proxy failed")
        return JSONResponse(content={"error": f"Chat history unavailable: {str(e)}"}, status_code=502)


@router.get("/health/")
async def health_check():
    """健康检查"""
    gw = get_router_instance()
    health = await gw.health_check()
    return health


@router.get("/route/explain/")
async def explain_route(
    message: str,
    session_id: Optional[str] = None,
    user_id: Optional[str] = None,
    tenant_id: Optional[str] = None,
    channel_hint: Optional[str] = None,
):
    """路由解释"""
    gw = get_router_instance()
    force_channel = channel_hint if channel_hint and channel_hint != "auto" else None
    context = ChatContext(
        session_id=session_id,
        user_id=user_id,
        tenant_id=tenant_id,
        force_channel=force_channel,
    )
    return gw.explain_route(message, context)


@router.post("/ai/chat-v2/")
async def chat_v2(request: ChatV2Request):
    """
    AI Chat V2 - 完整AI服务接口

    支持：
    - channel_hint: 强制指定通道 (direct_llm / single_agent / multi_agent / auto)
    - session_id: 对话历史
    - context: 客户定制context (system_prompt, tools, history等)

    三种通道：
    - direct_llm: 简单问答，本地LLM
    - single_agent: 单智能体+技能
    - multi_agent: 多智能体协同
    """
    gw = get_router_instance()

    # 处理 force_channel
    force_channel = None
    if request.channel_hint and request.channel_hint != "auto":
        force_channel = request.channel_hint

    # 构建 context.extra 传递客户定制参数
    extra = {}
    if request.agent_id:
        extra["agent_id"] = request.agent_id
    if request.context:
        if request.context.get("system_prompt"):
            extra["system_prompt"] = request.context["system_prompt"]
        if request.context.get("tools"):
            extra["tools"] = request.context["tools"]
        if request.context.get("max_tokens"):
            extra["max_tokens"] = request.context["max_tokens"]
        if request.context.get("history"):
            extra["history"] = request.context["history"]

    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        model=request.model,
        temperature=request.temperature,
        stream=request.stream,
        force_channel=force_channel,
        extra=extra,
    )

    try:
        result = await gw.route(request.message, context)
        return ChatResponse(
            content=result.content or "",
            channel=result.channel,
            metadata={
                **(result.metadata or {}),
                "session_id": request.session_id,
                "channel_hint": request.channel_hint,
                "custom_context": request.context,
            },
            error=result.error,
        )
    except Exception as e:
        logger.exception("Gateway chat-v2 error")
        raise HTTPException(status_code=500, detail=str(e))


# ============== 通道直连（调试）==============

class ChannelDirectRequest(BaseModel):
    message: str = Field(..., min_length=1)
    session_id: Optional[str] = None
    user_id: Optional[str] = None
    tenant_id: Optional[str] = None
    model: Optional[str] = None
    temperature: float = Field(0.7, ge=0, le=2)


@router.post("/channels/direct_llm/")
async def channel_direct_llm(request: ChannelDirectRequest):
    """通道一：直接 LLM（本地）"""
    gw = get_router_instance()
    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        model=request.model,
        temperature=request.temperature,
        force_channel="direct_llm",
    )
    result = await gw.route(request.message, context)
    return ChatResponse(
        content=result.content or "",
        channel=result.channel,
        metadata=result.metadata or {},
        error=result.error,
    )


@router.post("/channels/single_agent/")
async def channel_single_agent(request: ChannelDirectRequest):
    """通道二：单 Agent + 技能 → 代理到 RuntimeEngine"""
    gw = get_router_instance()
    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        force_channel="single_agent",
    )
    result = await gw.route(request.message, context)
    return ChatResponse(
        content=result.content or "",
        channel=result.channel,
        metadata=result.metadata or {},
        error=result.error,
    )


@router.post("/channels/multi_agent/")
async def channel_multi_agent(request: ChannelDirectRequest):
    """通道三：多 Agent → 代理到 RuntimeEngine"""
    gw = get_router_instance()
    context = ChatContext(
        session_id=request.session_id,
        user_id=request.user_id,
        tenant_id=request.tenant_id,
        force_channel="multi_agent",
    )
    result = await gw.route(request.message, context)
    return ChatResponse(
        content=result.content or "",
        channel=result.channel,
        metadata=result.metadata or {},
        error=result.error,
    )


# ============== 技能和 Workflow（经 Gateway 代理到 AgentBuilder）==============

@router.get("/skills/")
async def list_skills(request: Request):
    """技能列表 -> AgentBuilder"""
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/skills/")


class SkillInvokeRequest(BaseModel):
    skill_name: str = Field(..., min_length=1)
    input: dict = Field(default_factory=dict)


@router.post("/skills/invoke/")
async def invoke_skill(request: SkillInvokeRequest):
    """技能执行入口保留，后续迁到 Runtime skill sandbox."""
    return {
        "success": False,
        "error": "skill invoke is not enabled in gateway; use runtime skill sandbox APIs",
        "output": None,
        "skill_name": request.skill_name,
    }


@router.get("/workflows/")
async def list_workflows(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/workflows/")


@router.get("/channels/")
async def list_channels():
    """列出可用通道"""
    gw = get_router_instance()
    health = await gw.health_check()
    exec_location = "platform-runtime"
    exec_health = health.get("platform_runtime") == "ok"
    return {
        "channels": [
            {"name": "direct_llm", "location": "gateway", "health": health.get("direct_llm") == "ok", "description": "直接调用大模型，简单问答"},
            {"name": "single_agent", "location": exec_location, "health": exec_health, "description": "单智能体+技能"},
            {"name": "multi_agent", "location": exec_location, "health": exec_health, "description": "多智能体协同"},
        ],
    }


class ConfigReloadRequest(BaseModel):
    """配置重载请求（由上游控制面触发）"""
    pass


@router.post("/config/reload/")
async def reload_config(request: ConfigReloadRequest = None):
    """接收上游通知，刷新本地配置缓存"""
    from gateway.config_client import reload_config_client
    reload_config_client()
    gw = get_router_instance()
    if hasattr(gw, "_refresh_runtime_config"):
        await gw._refresh_runtime_config()
    runtime_reload = {"notified": False}
    try:
        resp = await gw.client.post(f"{gw._runtime_url}/runtime/reload-config")
        if resp.status_code < 400:
            payload = resp.json() if resp.content else {}
            runtime_reload = {"notified": True, "status_code": resp.status_code, "payload": payload}
        else:
            runtime_reload = {"notified": False, "status_code": resp.status_code}
    except Exception as exc:
        runtime_reload = {"notified": False, "error": str(exc)}
    logger.info("Config cache reloaded by upstream request")
    return {"status": "ok", "message": "Config cache cleared", "runtime_reload": runtime_reload}


# ============== Platform BFF (Gateway -> Runtime/Control/AgentBuilder/Infra) ==============

@router.get("/platform/channels/")
async def platform_channels_list(request: Request):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
    return await list_channels()


@router.get("/platform/route/explain/")
async def platform_route_explain(
    request: Request,
    message: str,
    session_id: Optional[str] = None,
    user_id: Optional[str] = None,
    tenant_id: Optional[str] = None,
    channel_hint: Optional[str] = None,
):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)

    gw = get_router_instance()
    force_channel = channel_hint if channel_hint and channel_hint != "auto" else None
    context = ChatContext(
        session_id=session_id,
        user_id=user_id,
        tenant_id=tenant_id,
        force_channel=force_channel,
    )
    return gw.explain_route(message, context)


@router.get("/platform/skills/")
async def platform_skills_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/skills/")


@router.post("/platform/skills/invoke/")
async def platform_skills_invoke(request: Request):
    body = await request.json()
    return {
        "success": False,
        "error": "skill invoke is not enabled in gateway; use runtime skill sandbox APIs",
        "output": None,
        "payload": body,
    }


@router.get("/platform/health/")
async def platform_health_check(request: Request):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
    return await health_check()


@router.post("/platform/chat/")
async def platform_chat_entry(chat_request: ChatRequest, request: Request):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
    return await chat(chat_request)


@router.post("/platform/ai/chat-v2/")
async def platform_chat_v2(chat_request: ChatV2Request, request: Request):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
    return await chat_v2(chat_request)


@router.get("/platform/chat/history/")
async def platform_chat_history(
    request: Request,
    session_id: str,
    limit: int = 50,
    offset: int = 0,
):
    """获取对话历史记录（平台端）"""
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
    return await chat_history(request, session_id, limit, offset)


@router.get("/platform/dashboard/stats/")
async def platform_dashboard_stats(request: Request):
    agentbuilder = await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/agents/")
    runtime_runs = await _proxy_runtime_json(request, "GET", "/runtime/runs")
    agents_count = 0
    runs_count = 0
    if isinstance(agentbuilder, JSONResponse):
        data = agentbuilder.body
        try:
            payload = json.loads(data)
            agents_count = int(payload.get("count") or 0)
        except Exception:
            agents_count = 0
    if isinstance(runtime_runs, JSONResponse):
        data = runtime_runs.body
        try:
            payload = json.loads(data)
            runs_count = int(payload.get("count") or 0)
        except Exception:
            runs_count = 0
    return {
        "total_agents": agents_count,
        "total_sessions": runs_count,
        "active_users": 0,
    }


@router.get("/platform/agents/")
async def platform_agents_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/agents/")


@router.post("/platform/agents/")
async def platform_agents_create(request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "POST", "/api/agentbuilder/agents/", body)


@router.get("/platform/agents/{agent_id}/")
async def platform_agents_detail(agent_id: int, request: Request):
    return await _proxy_agentbuilder_json(request, "GET", f"/api/agentbuilder/agents/{agent_id}/")


@router.put("/platform/agents/{agent_id}/")
async def platform_agents_update(agent_id: int, request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "PUT", f"/api/agentbuilder/agents/{agent_id}/", body)


@router.delete("/platform/agents/{agent_id}/")
async def platform_agents_delete(agent_id: int, request: Request):
    return await _proxy_agentbuilder_json(request, "DELETE", f"/api/agentbuilder/agents/{agent_id}/")


@router.get("/platform/agents/{agent_id}/runs/")
async def platform_agent_runs_list(agent_id: int, request: Request):
    """获取指定 Agent 的运行记录"""
    return await _proxy_runtime_json(request, "GET", f"/runtime/agents/{agent_id}/runs")


@router.get("/platform/agents/{agent_id}/runs/{run_id}/")
async def platform_agent_run_detail(agent_id: int, run_id: str, request: Request):
    """获取指定 Agent 运行的详情"""
    return await _proxy_runtime_json(request, "GET", f"/runtime/agents/{agent_id}/runs/{run_id}")


@router.get("/platform/workflows/")
async def platform_workflows_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/workflows/")


@router.post("/platform/workflows/")
async def platform_workflows_create(request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "POST", "/api/agentbuilder/workflows/", body)


@router.put("/platform/workflows/{workflow_id}/")
async def platform_workflows_update(workflow_id: int, request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "PUT", f"/api/agentbuilder/workflows/{workflow_id}/", body)


@router.delete("/platform/workflows/{workflow_id}/")
async def platform_workflows_delete(workflow_id: int, request: Request):
    return await _proxy_agentbuilder_json(request, "DELETE", f"/api/agentbuilder/workflows/{workflow_id}/")


@router.get("/platform/contact/")
async def platform_contact_list(request: Request):
    del request
    return {"results": [], "count": 0}


@router.post("/platform/contact/")
async def platform_contact_create(request: Request):
    body = await request.json()
    return {"success": True, "payload": body}


@router.post("/platform/auth/login/")
async def platform_auth_login(request: Request):
    body = await request.json()
    gw = get_router_instance()
    resp = await gw.client.post(f"{settings.infra_base_url.rstrip('/')}/api/infra/auth/login", json=body)
    raw = resp.json() if resp.content else {}
    user_raw = raw.get("user") if isinstance(raw, dict) and isinstance(raw.get("user"), dict) else {}
    payload = {
        "success": resp.status_code < 400,
        "token": raw.get("token") if isinstance(raw, dict) else None,
        "user": {
            "id": user_raw.get("id"),
            "username": user_raw.get("name") or user_raw.get("email") or user_raw.get("id"),
            "email": user_raw.get("email", ""),
            "first_name": user_raw.get("name", ""),
            "is_staff": "admin" in (user_raw.get("roles") or []),
        },
        "error": raw.get("detail") if isinstance(raw, dict) else None,
    }
    return JSONResponse(content=payload, status_code=resp.status_code)


@router.post("/platform/auth/logout/")
async def platform_auth_logout(request: Request):
    gw = get_router_instance()
    headers = _build_forward_headers(request)
    resp = await gw.client.post(f"{settings.infra_base_url.rstrip('/')}/api/infra/auth/logout", headers=headers)
    payload = resp.json() if resp.content else {"success": True}
    return JSONResponse(content=payload, status_code=resp.status_code)


@router.post("/platform/auth/register/")
async def platform_auth_register(request: Request):
    body = await request.json()
    gw = get_router_instance()
    resp = await gw.client.post(f"{settings.infra_base_url.rstrip('/')}/api/infra/auth/register", json=body)
    raw = resp.json() if resp.content else {}
    payload = raw if isinstance(raw, dict) else {}
    payload.setdefault("success", resp.status_code < 400)
    return JSONResponse(content=payload, status_code=resp.status_code)


@router.get("/platform/auth/userinfo/")
async def platform_auth_userinfo(request: Request):
    gw = get_router_instance()
    headers = _build_forward_headers(request)
    resp = await gw.client.get(f"{settings.infra_base_url.rstrip('/')}/api/infra/auth/userinfo", headers=headers)
    raw = resp.json() if resp.content else {}
    user_raw = raw.get("user") if isinstance(raw, dict) and isinstance(raw.get("user"), dict) else {}
    payload = {
        "success": resp.status_code < 400,
        "user": {
            "id": user_raw.get("id"),
            "username": user_raw.get("username") or user_raw.get("name") or user_raw.get("email") or user_raw.get("id"),
            "email": user_raw.get("email", ""),
            "first_name": user_raw.get("name", ""),
            "is_staff": "admin" in (user_raw.get("roles") or []),
            "is_active": True,
        },
    }
    return JSONResponse(content=payload, status_code=resp.status_code)


@router.get("/platform/config/gateway/")
async def platform_config_gateway_get(request: Request):
    del request
    return {"gateway_config": get_config_client().get_gateway_config()}


@router.put("/platform/config/gateway/")
async def platform_config_gateway_put(request: Request):
    body = await request.json()
    cfg = get_config_client().update_gateway_config(body if isinstance(body, dict) else {})
    return {"gateway_config": cfg}


@router.get("/platform/config/channel/")
async def platform_config_channel_get(request: Request):
    del request
    return get_config_client().get_channel_config()


@router.put("/platform/config/channel/")
async def platform_config_channel_put(request: Request):
    body = await request.json()
    return get_config_client().update_channel_config(body if isinstance(body, dict) else {})


@router.get("/platform/config/system/")
async def platform_config_system_get(request: Request):
    del request
    return {"configs": []}


@router.post("/platform/config/system/")
async def platform_config_system_post(request: Request):
    del request
    return {"success": True}


@router.get("/platform/prompts/config/")
async def platform_prompts_config_get(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/prompts/config/")


@router.post("/platform/prompts/config/")
async def platform_prompts_config_post(request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "POST", "/api/agentbuilder/prompts/config/", body)


@router.get("/platform/triggers/")
async def platform_triggers_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/triggers/")


@router.post("/platform/triggers/")
async def platform_triggers_create(request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "POST", "/api/agentbuilder/triggers/", body)


@router.put("/platform/triggers/{trigger_id}/")
async def platform_triggers_update(trigger_id: str, request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "PUT", f"/api/agentbuilder/triggers/{trigger_id}/", body)


@router.delete("/platform/triggers/{trigger_id}/")
async def platform_triggers_delete(trigger_id: str, request: Request):
    return await _proxy_agentbuilder_json(request, "DELETE", f"/api/agentbuilder/triggers/{trigger_id}/")


@router.post("/platform/triggers/dispatch/")
async def platform_triggers_dispatch(request: Request):
    body = await request.json()
    return await _proxy_runtime_json(request, "POST", "/runtime/dispatch-trigger", body)


@router.get("/platform/tasks/")
async def platform_tasks_list(request: Request):
    return await _proxy_runtime_json(request, "GET", "/runtime/tasks")


@router.get("/platform/tasks/{task_id}/")
async def platform_tasks_detail(task_id: str, request: Request):
    return await _proxy_runtime_json(request, "GET", f"/runtime/tasks/{task_id}")


@router.post("/platform/tasks/{task_id}/execute/")
async def platform_tasks_execute(task_id: str, request: Request):
    return await _proxy_runtime_json(request, "POST", f"/runtime/tasks/{task_id}/execute")


@router.get("/platform/runtime/health/")
async def platform_runtime_health(request: Request):
    return await _proxy_runtime_json(request, "GET", "/runtime/health")


@router.get("/platform/control/health/")
async def platform_control_health(request: Request):
    return await _proxy_control_health_json(request)


@router.get("/platform/agentbuilder/health/")
async def platform_agentbuilder_health(request: Request):
    return await _proxy_agentbuilder_json_health(request)


@router.get("/platform/infra/health/")
async def platform_infra_health(request: Request):
    return await _proxy_infra_json(request, "GET", "/health")


@router.get("/platform/runtime/metrics/")
async def platform_runtime_metrics(request: Request):
    return await _proxy_runtime_raw(request, "GET", "/metrics")


@router.get("/platform/infra/metrics/")
async def platform_infra_metrics(request: Request):
    return await _proxy_infra_raw(request, "GET", "/metrics")


@router.get("/platform/audit/events/")
async def platform_audit_events(request: Request):
    return await _proxy_infra_json(request, "GET", "/api/infra/audit/logs")


@router.get("/platform/audit/events/export/")
async def platform_audit_events_export(request: Request):
    return await _proxy_infra_raw(request, "GET", "/api/infra/audit/logs/export")


@router.post("/platform/runtime/execute/")
async def platform_runtime_execute(request: Request):
    body = await request.json()
    return await _proxy_runtime_json(request, "POST", "/runtime/execute", body)


@router.post("/platform/runtime/dispatch-trigger/")
async def platform_runtime_dispatch_trigger(request: Request):
    body = await request.json()
    return await _proxy_runtime_json(request, "POST", "/runtime/dispatch-trigger", body)


@router.get("/platform/runtime/runs/")
async def platform_runtime_runs_list(request: Request):
    return await _proxy_runtime_json(request, "GET", "/runtime/runs")


@router.get("/platform/runtime/runs/{run_id}/")
async def platform_runtime_run_detail(run_id: str, request: Request):
    return await _proxy_runtime_json(request, "GET", f"/runtime/runs/{run_id}")


@router.post("/platform/runtime/mode/")
async def platform_runtime_mode_switch(payload: RuntimeModeSwitchRequest, request: Request):
    if _requires_tenant_scope(request) and not request.headers.get("x-tenant-id"):
        return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)

    mode = (payload.mode or "").strip().lower()
    if mode not in ("drill", "prod"):
        return JSONResponse(content={"error": "mode must be drill or prod"}, status_code=400)

    desired_config = (
        {"runtime_http_fallback_enabled": False}
        if mode == "drill"
        else {"runtime_http_fallback_enabled": False}
    )

    config_payload = get_config_client().update_gateway_config(desired_config)

    runtime_payload: dict = {}
    gw = get_router_instance()
    try:
        runtime_resp = await gw.client.get(f"{_runtime_base_url()}/runtime/health")
        if runtime_resp.status_code < 400:
            runtime_payload = runtime_resp.json() if runtime_resp.content else {}
    except Exception:
        runtime_payload = {}

    return {
        "status": "ok",
        "mode": mode,
        "desired": desired_config,
        "gateway_config": {
            "runtime_http_fallback_enabled": config_payload.get("runtime_http_fallback_enabled"),
            "runtime_base_url": config_payload.get("runtime_base_url"),
        },
        "runtime_health": {
            "status": runtime_payload.get("status"),
            "local_engine": runtime_payload.get("local_engine"),
            "upstream_adapter": runtime_payload.get("upstream_adapter"),
            "http_fallback_enabled": runtime_payload.get("http_fallback_enabled"),
            "http_fallback_source": runtime_payload.get("http_fallback_source"),
        },
    }


@router.get("/platform/runtime/{module_name}/")
async def platform_runtime_config_get(module_name: str, request: Request):
    return await _proxy_agentbuilder_json(request, "GET", f"/api/agentbuilder/runtime/{module_name}/")


@router.put("/platform/runtime/{module_name}/")
async def platform_runtime_config_put(module_name: str, request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "PUT", f"/api/agentbuilder/runtime/{module_name}/", body)


@router.get("/agentbuilder/agents/")
async def agentbuilder_agents_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/agents/")


@router.post("/agentbuilder/agents/")
async def agentbuilder_agents_create(request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "POST", "/api/agentbuilder/agents/", body)


@router.get("/agentbuilder/agents/{agent_id}/")
async def agentbuilder_agent_detail(agent_id: str, request: Request):
    return await _proxy_agentbuilder_json(request, "GET", f"/api/agentbuilder/agents/{agent_id}/")


@router.put("/agentbuilder/agents/{agent_id}/")
async def agentbuilder_agent_update(agent_id: str, request: Request):
    body = await request.json()
    return await _proxy_agentbuilder_json(request, "PUT", f"/api/agentbuilder/agents/{agent_id}/", body)


@router.delete("/agentbuilder/agents/{agent_id}/")
async def agentbuilder_agent_delete(agent_id: str, request: Request):
    return await _proxy_agentbuilder_json(request, "DELETE", f"/api/agentbuilder/agents/{agent_id}/")


@router.get("/agentbuilder/skills/")
async def agentbuilder_skills_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/skills/")


@router.get("/agentbuilder/resources/")
async def agentbuilder_resources_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/resources/")


@router.get("/agentbuilder/workflows/")
async def agentbuilder_workflows_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/workflows/")


@router.get("/agentbuilder/triggers/")
async def agentbuilder_triggers_list(request: Request):
    return await _proxy_agentbuilder_json(request, "GET", "/api/agentbuilder/triggers/")


@router.get("/platform/control/agents/spec/")
async def platform_control_agent_spec_get(request: Request):
    return await _proxy_control_json(request, "GET", "/control/agents/spec")


@router.post("/platform/control/agents/spec/draft/")
async def platform_control_agent_spec_draft(request: Request):
    body = await request.json()
    return await _proxy_control_json(request, "POST", "/control/agents/spec/draft", body)


@router.post("/platform/control/agents/spec/validate/")
async def platform_control_agent_spec_validate(request: Request):
    body = await request.json()
    return await _proxy_control_json(request, "POST", "/control/agents/spec/validate", body)


@router.post("/platform/control/agents/spec/publish/")
async def platform_control_agent_spec_publish(request: Request):
    body = await request.json()
    return await _proxy_control_json(request, "POST", "/control/agents/spec/publish", body)


@router.post("/platform/control/agents/spec/rollback/")
async def platform_control_agent_spec_rollback(request: Request):
    body = await request.json()
    return await _proxy_control_json(request, "POST", "/control/agents/spec/rollback", body)


@router.get("/platform/control/audit/events/")
async def platform_control_audit_events(request: Request):
    return await _proxy_infra_json(request, "GET", "/api/infra/audit/logs")


@router.get("/platform/control/audit/events/export/")
async def platform_control_audit_events_export(request: Request):
    return await _proxy_infra_raw(request, "GET", "/api/infra/audit/logs/export")


@router.post("/platform/control/audit/export-jobs/")
async def platform_control_audit_export_job_create(request: Request):
    gw = get_router_instance()
    body = await request.json()
    headers = _lineage_headers(request)
    headers = await _inject_verified_identity(request, headers, gw)
    url = f"{settings.infra_base_url.rstrip('/')}/api/infra/audit/export-jobs"
    try:
        resp = await gw.client.post(url, json=body, headers=headers if headers else None)
    except Exception as e:
        logger.exception("Infrastructure export-jobs proxy failed")
        raise HTTPException(status_code=502, detail=f"Infrastructure upstream error: {str(e)}")
    payload = resp.json() if resp.content else {"success": True}
    return JSONResponse(content=payload, status_code=resp.status_code)


@router.get("/platform/control/audit/export-jobs/{job_id}/")
async def platform_control_audit_export_job_get(job_id: str, request: Request):
    return await _proxy_infra_json(request, "GET", f"/api/infra/audit/export-jobs/{job_id}")


@router.get("/platform/control/audit/export-jobs/{job_id}/download/")
async def platform_control_audit_export_job_download(job_id: str, request: Request):
    return await _proxy_infra_raw(request, "GET", f"/api/infra/audit/export-jobs/{job_id}/download")
