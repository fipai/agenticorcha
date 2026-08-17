from __future__ import annotations

import os
from typing import Any
from datetime import datetime, timezone
import csv
import io
import logging
from uuid import uuid4

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request, status
from fastapi.responses import PlainTextResponse
import httpx
from pydantic import BaseModel, Field

from app.storage import SQLiteControlStorage

CONTROL_API_TOKEN = os.getenv("CONTROL_API_TOKEN", "dev-control-token")
CONTROL_DB_PATH = os.getenv("CONTROL_DB_PATH", "/tmp/fipai-platform-control.db")
APP_ENV = os.getenv("APP_ENV", "dev").strip().lower()
INFRA_BASE_URL = os.getenv("INFRA_BASE_URL", "http://infrastructure:8020").rstrip("/")
INTERNAL_API_TOKEN = os.getenv("INTERNAL_API_TOKEN", "dev-internal-token").strip()


def _validate_runtime_security() -> None:
    if APP_ENV not in {"prod", "production"}:
        return
    if CONTROL_API_TOKEN == "dev-control-token":
        raise RuntimeError("CONTROL_API_TOKEN must be explicitly set in production mode")
    if INTERNAL_API_TOKEN == "dev-internal-token":
        raise RuntimeError("INTERNAL_API_TOKEN must be explicitly set in production mode")


_validate_runtime_security()

logger = logging.getLogger(__name__)


def require_bearer_auth(authorization: str = Header(default="")) -> None:
    expected = f"Bearer {CONTROL_API_TOKEN}"
    if authorization != expected:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Unauthorized",
        )


class ConfigSnapshot(BaseModel):
    tenant_id: str = Field(description="租户ID", examples=["tenant_demo"])
    agents: list[dict[str, Any]] = Field(
        default_factory=list,
        description="启用的智能体清单",
        examples=[[{"agent_id": "sales_agent", "enabled": True}]],
    )
    workflows: list[dict[str, Any]] = Field(
        default_factory=list,
        description="可用工作流清单",
        examples=[[{"workflow_id": "wf_daily_report", "version": "v1"}]],
    )
    runtime: dict[str, Any] = Field(
        default_factory=dict,
        description="运行时开关与路由策略",
        examples=[{"channel_hint": "auto", "max_concurrency": 8}],
    )


class AgentSpecPublishInfo(BaseModel):
    version: str = Field(description="发布版本号", examples=["v1"])
    published_at: str = Field(description="发布时间（ISO8601）")
    status: str = Field(description="发布状态", examples=["published"])
    rollback_target: str | None = Field(default=None, description="回滚目标版本")


class AgentSpecDetail(BaseModel):
    tenant_id: str
    agent_id: str
    lifecycle: str = Field(description="draft | validated | published")
    current_version: str
    draft: dict[str, Any] = Field(default_factory=dict)
    validated: bool = False
    validation_errors: list[str] = Field(default_factory=list)
    published: AgentSpecPublishInfo | None = None
    history: list[AgentSpecPublishInfo] = Field(default_factory=list)


class AgentSpecDraftRequest(BaseModel):
    payload: dict[str, Any] = Field(default_factory=dict)


class PublishRequest(BaseModel):
    target_version: str | None = None


class RollbackRequest(BaseModel):
    target_version: str


class ControlAuditEvent(BaseModel):
    event_id: str
    timestamp: str
    tenant_id: str
    agent_id: str | None = None
    action: str
    actor: str
    details: dict[str, Any] = Field(default_factory=dict)


app = FastAPI(
    title="FIPAI Platform Control",
    version="0.1.0",
    description="Control plane skeleton service for config/tenant/release management.",
)

_storage = SQLiteControlStorage(CONTROL_DB_PATH)


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _agent_key(tenant_id: str, agent_id: str) -> str:
    return f"{tenant_id}:{agent_id}"


def _append_audit_event(
    *,
    tenant_id: str,
    agent_id: str,
    action: str,
    actor: str,
    details: dict[str, Any] | None = None,
) -> None:
    now_iso = _now_iso()
    event_id = str(uuid4())
    local_payload = {
        "event_id": event_id,
        "timestamp": now_iso,
        "tenant_id": tenant_id,
        "agent_id": agent_id,
        "action": action,
        "actor": actor or "system",
        "details": details or {},
    }
    payload = {
        "tenant_id": tenant_id,
        "actor": actor or "system",
        "action": action,
        "source": "platform-control",
        "details": {
            "agent_id": agent_id,
            **(details or {}),
        },
    }
    try:
        with httpx.Client(timeout=5.0) as client:
            resp = client.post(
                f"{INFRA_BASE_URL}/internal/audit/log",
                json=payload,
                headers={"x-internal-token": INTERNAL_API_TOKEN},
            )
            resp.raise_for_status()
    except Exception as exc:
        logger.warning("Failed to write audit event to infrastructure: %s", exc)
        _storage.append_audit_event(**local_payload)
        return


def _trace_details_from_request(request: Request) -> dict[str, Any]:
    details: dict[str, Any] = {}
    trace_id = request.headers.get("x-trace-id")
    run_id = request.headers.get("x-run-id")
    parent_run_id = request.headers.get("x-parent-run-id")
    if trace_id:
        details["trace_id"] = trace_id
    if run_id:
        details["run_id"] = run_id
    if parent_run_id:
        details["parent_run_id"] = parent_run_id
    return details


def _merge_audit_details(request: Request, details: dict[str, Any] | None = None) -> dict[str, Any]:
    merged: dict[str, Any] = {}
    if isinstance(details, dict):
        merged.update(details)
    for key, value in _trace_details_from_request(request).items():
        merged.setdefault(key, value)
    return merged


def _get_or_init_spec(tenant_id: str, agent_id: str) -> AgentSpecDetail:
    stored = _storage.get_agent_spec(tenant_id, agent_id)
    if not stored:
        spec = AgentSpecDetail(
            tenant_id=tenant_id,
            agent_id=agent_id,
            lifecycle="draft",
            current_version="v0",
            draft={
                "identity": {"name": f"agent_{agent_id}"},
                "prompt": {"system_prompt": ""},
                "skill_bindings": [],
                "workflow_policy": {"workflows": []},
            },
            validated=False,
            validation_errors=[],
            published=None,
            history=[],
        )
        _storage.upsert_agent_spec(spec.model_dump(), _now_iso())
        return spec
    return AgentSpecDetail.model_validate(stored)


@app.get("/health")
async def health():
    return {"service": "platform-control", "status": "ok"}


@app.get("/control/config/snapshot", response_model=ConfigSnapshot)
async def control_config_snapshot(
    tenant_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):

    # Return non-empty baseline shape so control/runtime integration can verify
    # contract fields end-to-end during incremental rollout.
    return {
        "tenant_id": tenant_id,
        "agents": [{"agent_id": "default_agent", "enabled": True}],
        "workflows": [{"workflow_id": "default_workflow", "version": "v1"}],
        "runtime": {"channel_hint": "auto", "max_concurrency": 8},
    }


@app.get("/control/agents/spec", response_model=AgentSpecDetail)
async def control_get_agent_spec(
    tenant_id: str = Query(...),
    agent_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):
    return _get_or_init_spec(tenant_id, agent_id)


def _query_audit_events(
    *,
    tenant_id: str,
    agent_id: str | None,
    action: str | None,
    actor: str | None,
    from_time: str | None,
    to_time: str | None,
) -> list[ControlAuditEvent]:
    params: dict[str, Any] = {
        "tenant_id": tenant_id,
        "action": action or None,
        "actor": actor or None,
        "source": "platform-control",
        "from_time": from_time or None,
        "to_time": to_time or None,
        "page": 1,
        "page_size": 1000,
    }
    try:
        with httpx.Client(timeout=10.0) as client:
            resp = client.get(
                f"{INFRA_BASE_URL}/api/infra/audit/logs",
                params=params,
                headers={"x-internal-token": INTERNAL_API_TOKEN},
            )
            resp.raise_for_status()
            payload = resp.json() if resp.content else {}
    except Exception as exc:
        logger.warning("Failed to query audit events from infrastructure: %s", exc)
        fallback_rows = _storage.query_audit_events(
            tenant_id=tenant_id,
            agent_id=agent_id,
            action=action,
            actor=actor,
            from_time=from_time,
            to_time=to_time,
        )
        events: list[ControlAuditEvent] = []
        for item in fallback_rows:
            try:
                events.append(
                    ControlAuditEvent.model_validate(
                        {
                            "event_id": item.get("event_id"),
                            "timestamp": item.get("timestamp"),
                            "tenant_id": item.get("tenant_id"),
                            "agent_id": item.get("agent_id"),
                            "action": item.get("action"),
                            "actor": item.get("actor"),
                            "details": item.get("details") or {},
                        }
                    )
                )
            except Exception:
                continue
        return sorted(events, key=lambda item: item.timestamp, reverse=True)

    rows = payload.get("results", []) if isinstance(payload, dict) else []
    events: list[ControlAuditEvent] = []
    for item in rows:
        details = item.get("details") if isinstance(item, dict) and isinstance(item.get("details"), dict) else {}
        mapped = {
            "event_id": item.get("event_id"),
            "timestamp": item.get("timestamp"),
            "tenant_id": item.get("tenant_id"),
            "agent_id": details.get("agent_id"),
            "action": item.get("action"),
            "actor": item.get("actor"),
            "details": details,
        }
        try:
            events.append(ControlAuditEvent.model_validate(mapped))
        except Exception:
            continue

    if agent_id:
        events = [evt for evt in events if str(evt.agent_id or "") == str(agent_id)]
    return sorted(events, key=lambda item: item.timestamp, reverse=True)


def _render_audit_csv(events: list[ControlAuditEvent]) -> str:
    output = io.StringIO()
    writer = csv.writer(output)
    writer.writerow(["timestamp", "tenant_id", "agent_id", "action", "actor", "details"])
    for evt in events:
        writer.writerow(
            [
                evt.timestamp,
                evt.tenant_id,
                evt.agent_id,
                evt.action,
                evt.actor,
                evt.details,
            ]
        )
    content = output.getvalue()
    output.close()
    return content


def _build_export_file_name(tenant_id: str) -> str:
    return f"audit_events_{tenant_id}.csv"


@app.get("/control/audit/events")
async def control_audit_events(
    tenant_id: str = Query(...),
    agent_id: str | None = Query(default=None),
    action: str | None = Query(default=None),
    actor: str | None = Query(default=None),
    from_time: str | None = Query(default=None),
    to_time: str | None = Query(default=None),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=20, ge=1, le=500),
    _auth: None = Depends(require_bearer_auth),
):
    events = _query_audit_events(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action=action,
        actor=actor,
        from_time=from_time,
        to_time=to_time,
    )
    total = len(events)
    start = (page - 1) * page_size
    end = start + page_size
    page_items = events[start:end]
    return {
        "total": total,
        "page": page,
        "page_size": page_size,
        "count": len(page_items),
        "results": [evt.model_dump() for evt in page_items],
    }


@app.get("/control/audit/events/export")
async def control_audit_events_export(
    tenant_id: str = Query(...),
    agent_id: str | None = Query(default=None),
    action: str | None = Query(default=None),
    actor: str | None = Query(default=None),
    from_time: str | None = Query(default=None),
    to_time: str | None = Query(default=None),
    _auth: None = Depends(require_bearer_auth),
):
    events = _query_audit_events(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action=action,
        actor=actor,
        from_time=from_time,
        to_time=to_time,
    )

    content = _render_audit_csv(events)
    filename = _build_export_file_name(tenant_id)
    headers = {"Content-Disposition": f"attachment; filename={filename}"}
    return PlainTextResponse(content=content, media_type="text/csv", headers=headers)


@app.post("/control/audit/export-jobs")
async def control_audit_export_job_create(
    body: dict[str, Any],
    _auth: None = Depends(require_bearer_auth),
):
    with httpx.Client(timeout=10.0) as client:
        resp = client.post(f"{INFRA_BASE_URL}/api/infra/audit/export-jobs", json=body)
        if resp.status_code >= 400:
            raise HTTPException(status_code=resp.status_code, detail=resp.text)
        return resp.json() if resp.content else {}


@app.get("/control/audit/export-jobs/{job_id}")
async def control_audit_export_job_get(
    job_id: str,
    _auth: None = Depends(require_bearer_auth),
):
    with httpx.Client(timeout=10.0) as client:
        resp = client.get(f"{INFRA_BASE_URL}/api/infra/audit/export-jobs/{job_id}")
        if resp.status_code >= 400:
            raise HTTPException(status_code=resp.status_code, detail=resp.text)
        return resp.json() if resp.content else {}


@app.get("/control/audit/export-jobs/{job_id}/download")
async def control_audit_export_job_download(
    job_id: str,
    _auth: None = Depends(require_bearer_auth),
):
    with httpx.Client(timeout=10.0) as client:
        resp = client.get(f"{INFRA_BASE_URL}/api/infra/audit/export-jobs/{job_id}/download")
        if resp.status_code >= 400:
            raise HTTPException(status_code=resp.status_code, detail=resp.text)
        content = resp.text if resp.text is not None else ""
        disposition = resp.headers.get("content-disposition", f"attachment; filename=audit_events_{job_id}.csv")
    headers = {"Content-Disposition": disposition}
    return PlainTextResponse(content=content, media_type="text/csv", headers=headers)


@app.post("/control/agents/spec/draft", response_model=AgentSpecDetail)
async def control_save_agent_spec_draft(
    body: AgentSpecDraftRequest,
    request: Request,
    tenant_id: str = Query(...),
    agent_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):
    spec = _get_or_init_spec(tenant_id, agent_id)
    spec.draft = body.payload or {}
    spec.lifecycle = "draft"
    spec.validated = False
    spec.validation_errors = []
    _append_audit_event(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action="spec.draft.saved",
        actor=request.headers.get("x-operator-id", "system"),
        details=_merge_audit_details(request, {"fields": sorted(list((body.payload or {}).keys()))}),
    )
    _storage.upsert_agent_spec(spec.model_dump(), _now_iso())
    return spec


@app.post("/control/agents/spec/validate", response_model=AgentSpecDetail)
async def control_validate_agent_spec(
    request: Request,
    tenant_id: str = Query(...),
    agent_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):
    spec = _get_or_init_spec(tenant_id, agent_id)
    # Minimal lifecycle validation in control service; deep semantic checks
    # remain owned by runtime validators.
    validation_errors: list[str] = []
    if not isinstance(spec.draft, dict):
        validation_errors.append("draft must be object")
    if isinstance(spec.draft, dict) and "identity" not in spec.draft:
        validation_errors.append("identity is required")
    if isinstance(spec.draft, dict) and isinstance(spec.draft.get("identity"), dict):
        name = str(spec.draft.get("identity", {}).get("name") or "").strip()
        if not name:
            validation_errors.append("identity.name is required")
    valid = len(validation_errors) == 0
    spec.validated = bool(valid)
    spec.validation_errors = validation_errors
    spec.lifecycle = "validated" if valid else "draft"
    _append_audit_event(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action="spec.validated" if valid else "spec.validate_failed",
        actor=request.headers.get("x-operator-id", "system"),
        details=_merge_audit_details(request, {"valid": bool(valid)}),
    )
    _storage.upsert_agent_spec(spec.model_dump(), _now_iso())
    return spec


@app.post("/control/agents/spec/publish", response_model=AgentSpecDetail)
async def control_publish_agent_spec(
    body: PublishRequest,
    request: Request,
    tenant_id: str = Query(...),
    agent_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):
    spec = _get_or_init_spec(tenant_id, agent_id)
    if not spec.validated:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="spec must be validated before publish",
        )

    version = (body.target_version or "").strip()
    if not version:
        next_idx = len(spec.history) + 1
        version = f"v{next_idx}"

    publish_info = AgentSpecPublishInfo(
        version=version,
        published_at=_now_iso(),
        status="published",
        rollback_target=spec.current_version if spec.current_version != "v0" else None,
    )
    spec.published = publish_info
    spec.history.append(publish_info)
    spec.current_version = version
    spec.lifecycle = "published"
    _append_audit_event(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action="spec.published",
        actor=request.headers.get("x-operator-id", "system"),
        details=_merge_audit_details(
            request,
            {
                "version": version,
                "rollback_target": publish_info.rollback_target,
            },
        ),
    )
    _storage.upsert_agent_spec(spec.model_dump(), _now_iso())
    return spec


@app.post("/control/agents/spec/rollback", response_model=AgentSpecDetail)
async def control_rollback_agent_spec(
    body: RollbackRequest,
    request: Request,
    tenant_id: str = Query(...),
    agent_id: str = Query(...),
    _auth: None = Depends(require_bearer_auth),
):
    spec = _get_or_init_spec(tenant_id, agent_id)
    target = body.target_version.strip()
    if not target:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="target_version is required")

    known_versions = {item.version for item in spec.history}
    if target not in known_versions:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="target version not found")

    rollback_info = AgentSpecPublishInfo(
        version=target,
        published_at=_now_iso(),
        status="published",
        rollback_target=spec.current_version if spec.current_version != target else None,
    )
    spec.published = rollback_info
    spec.history.append(rollback_info)
    spec.current_version = target
    spec.lifecycle = "published"
    spec.validated = True
    _append_audit_event(
        tenant_id=tenant_id,
        agent_id=agent_id,
        action="spec.rolled_back",
        actor=request.headers.get("x-operator-id", "system"),
        details=_merge_audit_details(
            request,
            {
                "target_version": target,
                "rollback_from": rollback_info.rollback_target,
            },
        ),
    )
    _storage.upsert_agent_spec(spec.model_dump(), _now_iso())
    return spec
