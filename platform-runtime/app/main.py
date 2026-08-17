from __future__ import annotations

import os
from contextlib import asynccontextmanager
from functools import partial
from typing import Any, Optional

from fastapi import FastAPI, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field
import httpx
import anyio

from app.execution_engine import get_local_execution_engine
from app.runs_store import get_runs_store
from app.telemetry import extract_trace_context, get_runtime_telemetry

RUNTIME_HTTP_FALLBACK_ENV_DEFAULT = os.environ.get("RUNTIME_HTTP_FALLBACK_ENABLED", "false")
RUNTIME_HTTP_FALLBACK_ENABLED = False
RUNTIME_HTTP_FALLBACK_SOURCE = "env_default"
INFRA_BASE_URL = os.environ.get("INFRA_BASE_URL", "http://127.0.0.1:8020").rstrip("/")


def _parse_bool(value: Any, default: bool) -> bool:
    if isinstance(value, bool):
        return value
    if isinstance(value, int):
        return value != 0
    if isinstance(value, str):
        text = value.strip().lower()
        if text in {"1", "true", "yes", "on"}:
            return True
        if text in {"0", "false", "no", "off"}:
            return False
    return default


def _apply_runtime_flags(value: Any, source: str) -> bool:
    global RUNTIME_HTTP_FALLBACK_ENABLED, RUNTIME_HTTP_FALLBACK_SOURCE
    default = _parse_bool(RUNTIME_HTTP_FALLBACK_ENV_DEFAULT, True)
    RUNTIME_HTTP_FALLBACK_ENABLED = _parse_bool(value, default)
    RUNTIME_HTTP_FALLBACK_SOURCE = source
    return RUNTIME_HTTP_FALLBACK_ENABLED


async def _reload_runtime_flags() -> bool:
    default = _parse_bool(RUNTIME_HTTP_FALLBACK_ENV_DEFAULT, False)
    return _apply_runtime_flags(default, "env_default")


def _http_fallback_enabled() -> bool:
    return False


def _extract_lineage_context(request: Request) -> dict[str, str]:
    lineage: dict[str, str] = {}
    trace_id = request.headers.get("x-trace-id")
    run_id = request.headers.get("x-run-id")
    parent_run_id = request.headers.get("x-parent-run-id")
    if trace_id:
        lineage["trace_id"] = trace_id
    if run_id:
        lineage["run_id"] = run_id
    if parent_run_id:
        lineage["parent_run_id"] = parent_run_id
    return lineage


def _non_empty_trace_context(request: Request) -> dict[str, str]:
    return {k: v for k, v in _extract_lineage_context(request).items() if v}


def _resolve_agent_id(req: ExecuteRequest, context: dict[str, Any]) -> Optional[str]:
    if req.agent_id:
        return str(req.agent_id)
    value = context.get("agent_id")
    if value is None:
        return None
    text = str(value).strip()
    return text or None


class ExecuteRequest(BaseModel):
    tenant_id: str
    message: str
    user_id: Optional[str] = None
    session_id: Optional[str] = None
    agent_id: Optional[str] = None
    channel_hint: Optional[str] = Field(default="auto")
    context: dict[str, Any] = Field(default_factory=dict)


class ExecuteResponse(BaseModel):
    content: str = ""
    channel: str = ""
    metadata: dict[str, Any] = Field(default_factory=dict)
    error: Optional[str] = None


class DispatchTriggerRequest(BaseModel):
    tenant_id: str
    agent_id: Optional[str] = None
    trigger_id: Optional[str] = None
    event_type: Optional[str] = None
    message: Optional[str] = None
    channel: Optional[str] = "single_agent"


@asynccontextmanager
async def _app_lifespan(_: FastAPI):
    await _reload_runtime_flags()
    yield


app = FastAPI(
    title="FIPAI Platform Runtime",
    version="0.1.0",
    description="Runtime plane skeleton service for single/multi agent execution.",
    lifespan=_app_lifespan,
)


@app.get("/runtime/health")
async def runtime_health():
    infra = "ok"
    try:
        async with httpx.AsyncClient(timeout=5.0) as client:
            resp = await client.get(f"{INFRA_BASE_URL}/health")
            if resp.status_code >= 400:
                infra = "error"
    except Exception:
        infra = "error"
    engine = get_local_execution_engine()
    return {
        "service": "platform-runtime",
        "status": "ok",
        "infrastructure": infra,
        "upstream_adapter": "disabled",
        "local_engine": "ok" if engine.ready else "error",
        "local_engine_error": engine.error,
        "http_fallback_enabled": _http_fallback_enabled(),
        "http_fallback_source": RUNTIME_HTTP_FALLBACK_SOURCE,
    }


@app.post("/runtime/execute", response_model=ExecuteResponse)
async def runtime_execute(req: ExecuteRequest, request: Request):
    telemetry = get_runtime_telemetry()
    telemetry.record("execute")
    runtime_context = dict(req.context or {})
    for key, value in _extract_lineage_context(request).items():
        runtime_context.setdefault(key, value)
    agent_id = _resolve_agent_id(req, runtime_context)
    if agent_id:
        runtime_context.setdefault("agent_id", agent_id)
    runs = get_runs_store()
    run = runs.create_run(
        tenant_id=req.tenant_id,
        run_type="chat",
        agent_id=agent_id,
        input_payload={"message": req.message, "channel_hint": req.channel_hint},
        metadata={"source": "runtime_execute", "agent_id": agent_id},
        trace_id=runtime_context.get("trace_id"),
        parent_run_id=runtime_context.get("parent_run_id"),
    )
    runs.add_step(run_id=run["run_id"], step_type="route", status="running", detail={"channel_hint": req.channel_hint})

    # Prefer local execution to decouple from any old HTTP adapter hop.
    try:
        engine = get_local_execution_engine()
        if engine.ready:
            data = await anyio.to_thread.run_sync(
                partial(
                    engine.execute,
                    tenant_id=req.tenant_id,
                    message=req.message,
                    user_id=req.user_id,
                    session_id=req.session_id,
                    channel_hint=req.channel_hint,
                    context=runtime_context,
                )
            )
            has_error = bool(data.get("error"))
            runs.add_step(
                run_id=run["run_id"],
                step_type="local_engine",
                status="failed" if has_error else "success",
                detail={"channel": data.get("channel"), "error": data.get("error")},
            )
            runs.complete_run(
                run_id=run["run_id"],
                status="failed" if has_error else "success",
                output_payload={"content": data.get("content", ""), "error": data.get("error")},
            )
            return ExecuteResponse(
                content=data.get("content", ""),
                channel=data.get("channel", req.channel_hint or "runtime"),
                metadata={
                    **(data.get("metadata", {}) or {}),
                    "phase": "B",
                    "local_engine": True,
                    "run_id": run["run_id"],
                    "agent_id": agent_id,
                    **_non_empty_trace_context(request),
                },
                error=data.get("error"),
            )
    except Exception:
        # Local engine unavailable path handled below.
        pass

    runs.complete_run(
        run_id=run["run_id"],
        status="failed",
        output_payload={"error": "local execution unavailable"},
    )
    runs.add_step(
        run_id=run["run_id"],
        step_type="fallback",
        status="failed",
        detail={"reason": "local_engine_unavailable"},
    )
    return ExecuteResponse(
        content="",
        channel=req.channel_hint or "runtime",
        metadata={"phase": "B", "local_engine": False, "fallback": "disabled", "run_id": run["run_id"], "agent_id": agent_id},
        error="local execution unavailable",
    )


@app.post("/runtime/dispatch-trigger")
async def runtime_dispatch_trigger(req: DispatchTriggerRequest, request: Request):
    telemetry = get_runtime_telemetry()
    telemetry.record("trigger")
    runs = get_runs_store()
    run = runs.create_run(
        tenant_id=req.tenant_id,
        run_type="trigger",
        agent_id=req.agent_id,
        input_payload={"trigger_id": req.trigger_id, "event_type": req.event_type, "channel": req.channel, "agent_id": req.agent_id},
        metadata={"source": "runtime_dispatch_trigger", "agent_id": req.agent_id},
        trace_id=request.headers.get("x-trace-id"),
        parent_run_id=request.headers.get("x-parent-run-id"),
    )
    try:
        engine = get_local_execution_engine()
        if engine.ready:
            dispatch_with_agent = partial(
                engine.dispatch_trigger,
                tenant_id=req.tenant_id,
                trigger_id=req.trigger_id,
                event_type=req.event_type,
                message=req.message,
                channel=req.channel,
                agent_id=req.agent_id,
            )
            try:
                data = await anyio.to_thread.run_sync(dispatch_with_agent)
            except TypeError:
                data = await anyio.to_thread.run_sync(
                    partial(
                        engine.dispatch_trigger,
                        tenant_id=req.tenant_id,
                        trigger_id=req.trigger_id,
                        event_type=req.event_type,
                        message=req.message,
                        channel=req.channel,
                    )
                )
            runs.add_step(run_id=run["run_id"], step_type="dispatch", status="success", detail={"mode": "local_engine"})
            runs.complete_run(run_id=run["run_id"], status="success", output_payload=data)
            data["runtime_mode"] = "local_engine"
            data["run_id"] = run["run_id"]
            data["agent_id"] = req.agent_id
            return data
    except Exception:
        pass

    runs.add_step(run_id=run["run_id"], step_type="dispatch", status="failed", detail={"reason": "local_engine_unavailable"})
    runs.complete_run(run_id=run["run_id"], status="failed", output_payload={"error": "local dispatch unavailable"})
    return {
        "count": 0,
        "results": [],
        "runtime_mode": "local_engine",
        "error": "local dispatch unavailable",
        "run_id": run["run_id"],
    }


@app.get("/runtime/tasks")
async def runtime_tasks_list(
    request: Request,
    tenant_id: str,
    ordering: Optional[str] = None,
    status: Optional[str] = None,
    task_type: Optional[str] = None,
):
    try:
        engine = get_local_execution_engine()
        if engine.ready:
            data = await anyio.to_thread.run_sync(
                partial(
                    engine.list_tasks,
                    tenant_id=tenant_id,
                    ordering=ordering,
                    status=status,
                    task_type=task_type,
                )
            )
            data["runtime_mode"] = "local_engine"
            return data
    except Exception:
        pass

    return {
        "count": 0,
        "results": [],
        "runtime_mode": "local_engine",
        "error": "local task query unavailable",
    }


@app.get("/runtime/tasks/{task_id}")
async def runtime_task_detail(task_id: str, tenant_id: str, request: Request):
    try:
        engine = get_local_execution_engine()
        if engine.ready:
            data = await anyio.to_thread.run_sync(
                partial(engine.get_task_detail, tenant_id=tenant_id, task_id=task_id)
            )
            data["runtime_mode"] = "local_engine"
            return data
    except LookupError:
        return {"error": "task not found"}
    except Exception:
        pass

    return {"error": "local task detail unavailable", "runtime_mode": "local_engine"}


@app.post("/runtime/tasks/{task_id}/execute")
async def runtime_task_execute(task_id: str, tenant_id: str, request: Request):
    try:
        engine = get_local_execution_engine()
        if engine.ready:
            data = await anyio.to_thread.run_sync(
                partial(engine.execute_task, tenant_id=tenant_id, task_id=task_id)
            )
            data["runtime_mode"] = "local_engine"
            return data
    except LookupError:
        return {"error": "task not found"}
    except Exception:
        pass

    return {"error": "local task execute unavailable", "runtime_mode": "local_engine"}


@app.post("/runtime/reload-config")
async def runtime_reload_config():
    enabled = await _reload_runtime_flags()
    return {
        "status": "ok",
        "message": "runtime config reload acknowledged",
        "http_fallback_enabled": enabled,
        "http_fallback_source": RUNTIME_HTTP_FALLBACK_SOURCE,
    }


@app.get("/metrics", response_class=PlainTextResponse)
async def runtime_metrics():
    return get_runtime_telemetry().render_prometheus()


@app.get("/runtime/runs")
async def runtime_runs_list(
    tenant_id: str,
    run_type: Optional[str] = None,
    agent_id: Optional[str] = None,
    page: int = 1,
    page_size: int = 20,
    limit: Optional[int] = None,
):
    return get_runs_store().list_runs(
        tenant_id=tenant_id,
        run_type=run_type,
        agent_id=agent_id,
        page=page,
        page_size=page_size,
        limit=limit,
    )


@app.get("/runtime/runs/{run_id}")
async def runtime_run_detail(run_id: str, tenant_id: str):
    try:
        return get_runs_store().get_run_detail(tenant_id=tenant_id, run_id=run_id)
    except LookupError:
        return {"error": "run not found", "run_steps": []}
