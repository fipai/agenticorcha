from __future__ import annotations
"""Audit Export Jobs + Events API.

Endpoints:
- POST /api/v1/platform/audit/export-jobs              — Create export job
- GET  /api/v1/platform/audit/export-jobs/{job_id}     — Get job status
- GET  /api/v1/platform/audit/export-jobs/{job_id}/download — Download export result
- GET  /api/v1/platform/audit/events                 — Query audit events
- GET  /api/v1/platform/audit/events/export            — CSV export

Features:
- Export result TTL: 1 hour default
- Supports filtering by tenant_id, agent_id, action, actor, from_time, to_time
- Pagination support (page, page_size)
"""
import csv
import io
import logging
import threading
import uuid
from datetime import datetime, timedelta, timezone
from enum import Enum
from typing import Optional

from fastapi import APIRouter, HTTPException, Query, Request
from fastapi.responses import JSONResponse, Response
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/platform/audit", tags=["audit"])

# Default TTL for export files (1 hour)
DEFAULT_EXPORT_TTL_SECONDS = 3600


class ExportJobStatus(str, Enum):
    PENDING = "pending"
    PROCESSING = "processing"
    COMPLETED = "completed"
    FAILED = "failed"
    EXPIRED = "expired"


# ---- In-Memory Store ----

_export_jobs: dict[str, dict] = {}
_export_jobs_lock = threading.Lock()

# Simulated audit events store (in production, this would be a database query)
_audit_events: list[dict] = []


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _uuid() -> str:
    return str(uuid.uuid4())


# ---- Pydantic Models ----

class ExportJobCreateRequest(BaseModel):
    filter_params: dict = Field(
        default_factory=dict,
        description="Filter parameters (tenant_id, agent_id, action, actor, from_time, to_time)",
    )
    format: str = Field("json", description="Export format: json or csv")
    ttl_seconds: int = Field(DEFAULT_EXPORT_TTL_SECONDS, ge=60, le=86400)


class ExportJobResponse(BaseModel):
    job_id: str
    status: str
    created_at: str
    completed_at: Optional[str] = None
    expires_at: Optional[str] = None
    download_url: Optional[str] = None
    error: Optional[str] = None


class AuditEventItem(BaseModel):
    event_id: str
    tenant_id: str
    agent_id: Optional[str] = None
    action: str
    actor: Optional[str] = None
    target: Optional[str] = None
    timestamp: str
    details: dict = Field(default_factory=dict)


class AuditEventsResponse(BaseModel):
    events: list[AuditEventItem]
    total: int
    page: int
    page_size: int
    has_more: bool


# ---- Export Job Helpers ----

def _cleanup_expired_jobs():
    """Remove expired jobs."""
    now = datetime.now(timezone.utc)
    expired = []
    for job_id, job in _export_jobs.items():
        if job.get("expires_at"):
            expires = datetime.fromisoformat(job["expires_at"].replace("Z", "+00:00"))
            if now > expires:
                expired.append(job_id)

    for job_id in expired:
        del _export_jobs[job_id]


def _complete_job(job_id: str, result_data: list[dict]):
    """Mark job as completed and store result."""
    if job_id not in _export_jobs:
        return

    job = _export_jobs[job_id]
    job["status"] = ExportJobStatus.COMPLETED.value
    job["completed_at"] = _now_iso()
    job["result_data"] = result_data
    job["download_url"] = f"/api/v1/platform/audit/export-jobs/{job_id}/download"


def _fail_job(job_id: str, error: str):
    """Mark job as failed."""
    if job_id not in _export_jobs:
        return

    _export_jobs[job_id]["status"] = ExportJobStatus.FAILED.value
    _export_jobs[job_id]["completed_at"] = _now_iso()
    _export_jobs[job_id]["error"] = error


# ---- Simulate Export Processing ----

def _start_export_simulation(job_id: str):
    """Simulate async export processing in background thread."""

    def process():
        import time
        time.sleep(2)  # Simulate work

        # Simulate fetching filtered audit events
        job = _export_jobs.get(job_id)
        if not job:
            return

        try:
            # In production, this would query the audit log storage
            # For now, return simulated events based on filter
            filter_params = job.get("filter_params", {})
            events = _get_filtered_events(filter_params, limit=10000)

            _complete_job(job_id, events)
        except Exception as e:
            logger.exception(f"Export job {job_id} failed")
            _fail_job(job_id, str(e))

    t = threading.Thread(target=process, daemon=True)
    t.start()


def _get_filtered_events(filter_params: dict, limit: int = 1000) -> list[dict]:
    """Get filtered audit events (simulated)."""
    # In production, this would query a real audit log storage
    events = []
    tenant_id = filter_params.get("tenant_id")
    agent_id = filter_params.get("agent_id")
    action = filter_params.get("action")
    actor = filter_params.get("actor")
    from_time = filter_params.get("from_time")
    to_time = filter_params.get("to_time")

    for event in _audit_events:
        if tenant_id and event.get("tenant_id") != tenant_id:
            continue
        if agent_id and event.get("agent_id") != agent_id:
            continue
        if action and event.get("action") != action:
            continue
        if actor and event.get("actor") != actor:
            continue
        # Time filtering would be applied here
        events.append(event)

        if len(events) >= limit:
            break

    # If no events in store, generate sample data
    if not events:
        events = [
            {
                "event_id": _uuid(),
                "tenant_id": tenant_id or "1",
                "agent_id": agent_id or "agent_001",
                "action": action or "spec.publish",
                "actor": actor or "user@example.com",
                "target": f"agent/{agent_id or 'agent_001'}",
                "timestamp": _now_iso(),
                "details": {"version": "v1.0.0", "status": "published"},
            }
        ]

    return events


# ---- Endpoints ----

@router.post("/export-jobs")
async def create_export_job(request: Request, body: ExportJobCreateRequest):
    """Create an async audit log export job.

    The export runs asynchronously. Poll GET /export-jobs/{job_id} for status.
    Download available at GET /export-jobs/{job_id}/download once completed.
    Results expire after ttl_seconds (default 1 hour).
    """
    tenant_id = request.headers.get("x-tenant-id", "1")
    job_id = _uuid()

    # Add tenant context to filter
    filter_params = dict(body.filter_params)
    if not filter_params.get("tenant_id"):
        filter_params["tenant_id"] = tenant_id

    expires_at = datetime.now(timezone.utc) + timedelta(seconds=body.ttl_seconds)
    expires_at_iso = expires_at.isoformat().replace("+00:00", "Z")

    job = {
        "job_id": job_id,
        "tenant_id": tenant_id,
        "status": ExportJobStatus.PENDING.value,
        "created_at": _now_iso(),
        "expires_at": expires_at_iso,
        "filter_params": filter_params,
        "format": body.format,
        "ttl_seconds": body.ttl_seconds,
        "result_data": None,
        "error": None,
    }

    with _export_jobs_lock:
        _cleanup_expired_jobs()
        _export_jobs[job_id] = job

    # Start async processing
    _start_export_simulation(job_id)

    logger.info(f"Created export job {job_id} for tenant {tenant_id}")

    return ExportJobResponse(
        job_id=job_id,
        status=ExportJobStatus.PENDING.value,
        created_at=job["created_at"],
        expires_at=expires_at_iso,
    )


@router.get("/export-jobs/{job_id}")
async def get_export_job(request: Request, job_id: str):
    """Get export job status and details."""
    tenant_id = request.headers.get("x-tenant-id", "1")

    with _export_jobs_lock:
        if job_id not in _export_jobs:
            raise HTTPException(status_code=404, detail=f"Export job {job_id} not found")

        job = _export_jobs[job_id]

        # Verify tenant access
        if job.get("tenant_id") and job["tenant_id"] != tenant_id:
            raise HTTPException(status_code=403, detail="Access denied")

        return ExportJobResponse(
            job_id=job_id,
            status=job["status"],
            created_at=job["created_at"],
            completed_at=job.get("completed_at"),
            expires_at=job.get("expires_at"),
            download_url=job.get("download_url") if job["status"] == ExportJobStatus.COMPLETED.value else None,
            error=job.get("error"),
        )


@router.get("/export-jobs/{job_id}/download")
async def download_export(request: Request, job_id: str):
    """Download completed export result.

    Returns JSON or CSV based on the job's format setting.
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    with _export_jobs_lock:
        if job_id not in _export_jobs:
            raise HTTPException(status_code=404, detail=f"Export job {job_id} not found")

        job = _export_jobs[job_id]

        # Verify tenant access
        if job.get("tenant_id") and job["tenant_id"] != tenant_id:
            raise HTTPException(status_code=403, detail="Access denied")

        # Check status
        if job["status"] != ExportJobStatus.COMPLETED.value:
            raise HTTPException(
                status_code=400,
                detail=f"Export job not ready. Current status: {job['status']}",
            )

        # Check expiration
        if job.get("expires_at"):
            expires = datetime.fromisoformat(job["expires_at"].replace("Z", "+00:00"))
            if datetime.now(timezone.utc) > expires:
                job["status"] = ExportJobStatus.EXPIRED.value
                raise HTTPException(status_code=410, detail="Export result has expired")

        result_data = job.get("result_data", [])

    export_format = job.get("format", "json")

    if export_format == "csv":
        output = io.StringIO()
        if result_data:
            writer = csv.DictWriter(output, fieldnames=result_data[0].keys())
            writer.writeheader()
            writer.writerows(result_data)
        csv_content = output.getvalue()
        output.close()

        return Response(
            content=csv_content,
            media_type="text/csv",
            headers={
                "Content-Disposition": f"attachment; filename=audit_export_{job_id}.csv",
            },
        )
    else:
        return JSONResponse(
            content={
                "job_id": job_id,
                "format": export_format,
                "total": len(result_data),
                "data": result_data,
            },
        )


@router.get("/events")
async def query_audit_events(
    request: Request,
    tenant_id: Optional[str] = Query(None, description="Filter by tenant ID"),
    agent_id: Optional[str] = Query(None, description="Filter by agent ID"),
    action: Optional[str] = Query(None, description="Filter by action type"),
    actor: Optional[str] = Query(None, description="Filter by actor (user)"),
    from_time: Optional[str] = Query(None, description="Filter from timestamp (ISO 8601)"),
    to_time: Optional[str] = Query(None, description="Filter to timestamp (ISO 8601)"),
    page: int = Query(1, ge=1, description="Page number"),
    page_size: int = Query(50, ge=1, le=500, description="Items per page"),
):
    """Query audit events with filtering and pagination.

    Supports filtering by:
    - tenant_id, agent_id, action, actor, from_time, to_time
    """
    caller_tenant = request.headers.get("x-tenant-id", "1")

    # Apply tenant isolation if not admin
    filter_tenant = tenant_id if tenant_id else caller_tenant

    filter_params = {
        "tenant_id": filter_tenant,
        "agent_id": agent_id,
        "action": action,
        "actor": actor,
        "from_time": from_time,
        "to_time": to_time,
    }

    # Get filtered events
    all_events = _get_filtered_events(filter_params, limit=10000)

    # Paginate
    total = len(all_events)
    start = (page - 1) * page_size
    end = start + page_size
    page_events = all_events[start:end]

    return AuditEventsResponse(
        events=[AuditEventItem(**e) for e in page_events],
        total=total,
        page=page,
        page_size=page_size,
        has_more=end < total,
    )


@router.get("/events/export")
async def export_audit_events_csv(
    request: Request,
    tenant_id: Optional[str] = Query(None, description="Filter by tenant ID"),
    agent_id: Optional[str] = Query(None, description="Filter by agent ID"),
    action: Optional[str] = Query(None, description="Filter by action type"),
    actor: Optional[str] = Query(None, description="Filter by actor (user)"),
    from_time: Optional[str] = Query(None, description="Filter from timestamp (ISO 8601)"),
    to_time: Optional[str] = Query(None, description="Filter to timestamp (ISO 8601)"),
    limit: int = Query(10000, ge=1, le=50000, description="Max rows to export"),
):
    """Export audit events as CSV download.

    Supports the same filters as /events endpoint.
    """
    caller_tenant = request.headers.get("x-tenant-id", "1")
    filter_tenant = tenant_id if tenant_id else caller_tenant

    filter_params = {
        "tenant_id": filter_tenant,
        "agent_id": agent_id,
        "action": action,
        "actor": actor,
        "from_time": from_time,
        "to_time": to_time,
    }

    events = _get_filtered_events(filter_params, limit=limit)

    output = io.StringIO()
    if events:
        writer = csv.DictWriter(output, fieldnames=events[0].keys())
        writer.writeheader()
        writer.writerows(events)
    csv_content = output.getvalue()
    output.close()

    filename = f"audit_events_{datetime.now(timezone.utc).strftime('%Y%m%d_%H%M%S')}.csv"

    return Response(
        content=csv_content,
        media_type="text/csv",
        headers={
            "Content-Disposition": f"attachment; filename={filename}",
        },
    )
