from __future__ import annotations
"""Run Management API - Steps, Retry, and Cancel.

Endpoints:
- GET  /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps  — Get run steps
- POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry — Retry failed run
- POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel — Cancel running run
"""
import logging
import uuid
from datetime import datetime, timezone
from typing import Optional

from fastapi import APIRouter, HTTPException, Query, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/platform/agents", tags=["runs"])


# ---- Pydantic Models ----

class RunStepItem(BaseModel):
    """A single step in a run."""
    step_id: str
    step_type: str
    status: str
    started_at: Optional[str] = None
    finished_at: Optional[str] = None
    duration_ms: Optional[int] = None
    input: Optional[dict] = None
    output: Optional[dict] = None
    error: Optional[str] = None
    metadata: Optional[dict] = None


class RunStepsResponse(BaseModel):
    """Response for run steps query."""
    run_id: str
    agent_id: str
    total: int
    steps: list[RunStepItem]


class RunRetryResponse(BaseModel):
    """Response for run retry."""
    original_run_id: str
    new_run_id: str
    status: str
    created_at: str
    message: str


class RunCancelResponse(BaseModel):
    """Response for run cancel."""
    run_id: str
    status: str
    cancelled_at: str
    message: str


class RunDetailResponse(BaseModel):
    """Response for run detail."""
    run_id: str
    agent_id: str
    status: str
    created_at: str
    started_at: Optional[str] = None
    finished_at: Optional[str] = None
    duration_ms: Optional[int] = None
    input: Optional[dict] = None
    output: Optional[dict] = None
    error: Optional[str] = None
    metadata: Optional[dict] = None


# ---- In-Memory Run Store (for development; replace with platform-runtime persistence) ----

# runs_store: run_id -> run record
_runs_store: dict[str, dict] = {}
# agent_runs: agent_id -> list of run_ids
_agent_runs: dict[str, list[str]] = {}


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _generate_run_id() -> str:
    return f"run_{uuid.uuid4().hex[:12]}"


def _compute_duration(started_at: str, finished_at: str) -> int:
    """Compute duration in milliseconds between two ISO timestamps."""
    try:
        start = datetime.fromisoformat(started_at.replace("Z", "+00:00"))
        end = datetime.fromisoformat(finished_at.replace("Z", "+00:00"))
        return int((end - start).total_seconds() * 1000)
    except Exception:
        return 0


def _initialize_sample_runs(agent_id: str) -> None:
    """Initialize sample runs for development/testing."""
    if agent_id in _agent_runs:
        return  # Already initialized

    run_ids = []
    for i in range(5):
        run_id = f"run_{uuid.uuid4().hex[:12]}"
        run_ids.append(run_id)

        status = "completed" if i < 3 else ("failed" if i == 3 else "running")
        started_at = _now_iso()

        run_record = {
            "run_id": run_id,
            "agent_id": agent_id,
            "status": status,
            "created_at": started_at,
            "started_at": started_at,
            "finished_at": _now_iso() if status != "running" else None,
            "input": {"message": f"Test input {i}"},
            "output": {"content": f"Test output {i}"} if status == "completed" else None,
            "error": "Test error" if status == "failed" else None,
            "steps": [
                {
                    "step_id": f"step_{j}",
                    "step_type": "agent_execute" if j == 0 else "tool_call",
                    "status": "completed" if status == "completed" else ("failed" if status == "failed" and j == 1 else "running"),
                    "started_at": started_at,
                    "finished_at": _now_iso() if status in ("completed", "failed") else None,
                    "input": {"prompt": f"Step {j} input"},
                    "output": {"result": f"Step {j} output"} if status == "completed" else None,
                    "error": "Step failed" if status == "failed" and j == 1 else None,
                }
                for j in range(3)
            ],
            "metadata": {"retry_count": 0, "channel": "single_agent"},
        }

        if status != "running" and run_record["finished_at"]:
            run_record["duration_ms"] = _compute_duration(started_at, run_record["finished_at"])

        _runs_store[run_id] = run_record

    _agent_runs[agent_id] = run_ids


# ---- Endpoints ----

@router.get("/{agent_id}/runs/{run_id}/steps")
async def get_run_steps(
    agent_id: str,
    run_id: str,
    request: Request,
    page: int = Query(1, ge=1, description="Page number"),
    page_size: int = Query(20, ge=1, le=100, description="Items per page"),
    step_type: Optional[str] = Query(None, description="Filter by step type"),
):
    """
    Get detailed steps for a specific run.

    GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps

    Query Parameters:
    - page: Page number (default: 1)
    - page_size: Items per page (default: 20, max: 100)
    - step_type: Filter by step type (optional)
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    # Initialize sample data if needed (for development)
    _initialize_sample_runs(agent_id)

    if run_id not in _runs_store:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found")

    run = _runs_store[run_id]
    if run.get("agent_id") != agent_id:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found for agent {agent_id}")

    # Get all steps
    all_steps = run.get("steps", [])

    # Filter by step_type if provided
    if step_type:
        all_steps = [s for s in all_steps if s.get("step_type") == step_type]

    # Paginate
    total = len(all_steps)
    start_idx = (page - 1) * page_size
    end_idx = start_idx + page_size
    paginated_steps = all_steps[start_idx:end_idx]

    # Build response
    step_items = []
    for step in paginated_steps:
        duration_ms = None
        if step.get("started_at") and step.get("finished_at"):
            duration_ms = _compute_duration(step["started_at"], step["finished_at"])

        step_items.append(RunStepItem(
            step_id=step.get("step_id", ""),
            step_type=step.get("step_type", "unknown"),
            status=step.get("status", "unknown"),
            started_at=step.get("started_at"),
            finished_at=step.get("finished_at"),
            duration_ms=duration_ms,
            input=step.get("input"),
            output=step.get("output"),
            error=step.get("error"),
            metadata=step.get("metadata"),
        ))

    return RunStepsResponse(
        run_id=run_id,
        agent_id=agent_id,
        total=total,
        steps=step_items,
    )


@router.post("/{agent_id}/runs/{run_id}/retry")
async def retry_run(
    agent_id: str,
    run_id: str,
    request: Request,
):
    """
    Retry a failed run.

    POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry

    Prerequisites:
    - Run must have status='failed'
    - Creates a new run, linked to the original run
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    # Initialize sample data if needed
    _initialize_sample_runs(agent_id)

    if run_id not in _runs_store:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found")

    run = _runs_store[run_id]
    if run.get("agent_id") != agent_id:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found for agent {agent_id}")

    # Check if run is failed
    if run.get("status") != "failed":
        raise HTTPException(
            status_code=400,
            detail=f"Only failed runs can be retried. Current status: {run.get('status')}"
        )

    # Create new run
    new_run_id = _generate_run_id()
    original_input = run.get("input", {})

    new_run = {
        "run_id": new_run_id,
        "agent_id": agent_id,
        "status": "pending",
        "created_at": _now_iso(),
        "started_at": None,
        "finished_at": None,
        "input": original_input,
        "output": None,
        "error": None,
        "steps": [],
        "metadata": {
            "retry_count": run.get("metadata", {}).get("retry_count", 0) + 1,
            "original_run_id": run_id,
            "channel": run.get("metadata", {}).get("channel", "single_agent"),
        },
    }

    _runs_store[new_run_id] = new_run

    # Add to agent_runs
    if agent_id not in _agent_runs:
        _agent_runs[agent_id] = []
    _agent_runs[agent_id].insert(0, new_run_id)

    logger.info(f"Run retry: original_run_id={run_id}, new_run_id={new_run_id}, agent_id={agent_id}")

    return RunRetryResponse(
        original_run_id=run_id,
        new_run_id=new_run_id,
        status="pending",
        created_at=new_run["created_at"],
        message=f"Run {run_id} retry queued as {new_run_id}",
    )


@router.post("/{agent_id}/runs/{run_id}/cancel")
async def cancel_run(
    agent_id: str,
    run_id: str,
    request: Request,
):
    """
    Cancel a running run.

    POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel

    Prerequisites:
    - Run must have status='running'
    - Updates status to 'cancelled'
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    # Initialize sample data if needed
    _initialize_sample_runs(agent_id)

    if run_id not in _runs_store:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found")

    run = _runs_store[run_id]
    if run.get("agent_id") != agent_id:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found for agent {agent_id}")

    # Check if run is running
    if run.get("status") != "running":
        raise HTTPException(
            status_code=400,
            detail=f"Only running runs can be cancelled. Current status: {run.get('status')}"
        )

    # Update run status
    cancelled_at = _now_iso()
    run["status"] = "cancelled"
    run["finished_at"] = cancelled_at

    # Add cancellation step
    run["steps"].append({
        "step_id": f"step_{len(run['steps'])}",
        "step_type": "system_cancel",
        "status": "completed",
        "started_at": cancelled_at,
        "finished_at": cancelled_at,
        "input": {},
        "output": {"message": "Run cancelled by user"},
        "error": None,
    })

    logger.info(f"Run cancelled: run_id={run_id}, agent_id={agent_id}")

    return RunCancelResponse(
        run_id=run_id,
        status="cancelled",
        cancelled_at=cancelled_at,
        message=f"Run {run_id} has been cancelled",
    )


@router.get("/{agent_id}/runs/{run_id}")
async def get_run_detail(
    agent_id: str,
    run_id: str,
    request: Request,
):
    """
    Get detailed information about a specific run.

    GET /api/v1/platform/agents/{agent_id}/runs/{run_id}
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    # Initialize sample data if needed
    _initialize_sample_runs(agent_id)

    if run_id not in _runs_store:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found")

    run = _runs_store[run_id]
    if run.get("agent_id") != agent_id:
        raise HTTPException(status_code=404, detail=f"Run {run_id} not found for agent {agent_id}")

    return RunDetailResponse(
        run_id=run["run_id"],
        agent_id=run["agent_id"],
        status=run["status"],
        created_at=run["created_at"],
        started_at=run.get("started_at"),
        finished_at=run.get("finished_at"),
        duration_ms=run.get("duration_ms"),
        input=run.get("input"),
        output=run.get("output"),
        error=run.get("error"),
        metadata=run.get("metadata"),
    )
