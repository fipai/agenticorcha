from __future__ import annotations
"""Runtime Metrics API - Runtime运行指标.

Endpoints:
- GET /api/v1/platform/metrics/runtime — Runtime运行指标
"""
import logging
from datetime import datetime, timezone
from typing import Optional

from fastapi import APIRouter, Query, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/platform/metrics", tags=["metrics"])


# ---- Pydantic Models ----

class RuntimeMetricsResponse(BaseModel):
    """Runtime metrics response."""
    total_runs: int
    success_rate: float = Field(description="Success rate as percentage (0-100)")
    avg_duration_ms: int = Field(description="Average run duration in milliseconds")
    pending_count: int
    failed_count: int
    completed_count: int
    running_count: int
    period_start: str
    period_end: str
    by_agent: Optional[dict] = Field(
        default=None,
        description="Metrics broken down by agent_id"
    )
    by_status: Optional[dict] = Field(
        default=None,
        description="Metrics broken down by status"
    )


class ServiceHealthDetail(BaseModel):
    """Detailed health info for a service."""
    status: str
    response_time_ms: Optional[int] = None
    error: Optional[str] = None


class DetailedHealthResponse(BaseModel):
    """Detailed health check response."""
    gateway: str
    status: str  # healthy / degraded / unhealthy
    services: dict[str, ServiceHealthDetail]
    timestamp: str


# ---- In-Memory Metrics Store (for development; replace with platform-runtime persistence) ----

# metrics_store: aggregated metrics by time period
_metrics_store: dict[str, dict] = {}
# run_metrics: individual run metrics for aggregation
_run_metrics: list[dict] = []


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _initialize_sample_metrics() -> None:
    """Initialize sample metrics for development/testing."""
    if _run_metrics:
        return  # Already initialized

    import random
    now = datetime.now(timezone.utc)

    # Generate sample run metrics for the last 24 hours
    for i in range(100):
        hour_offset = i % 24
        timestamp = now.replace(hour=hour_offset, minute=0, second=0, microsecond=0)

        status = random.choices(
            ["completed", "failed", "running", "pending"],
            weights=[80, 10, 5, 5]
        )[0]

        duration_ms = random.randint(100, 30000) if status == "completed" else None

        agent_id = f"agent_{random.randint(1, 5)}"

        _run_metrics.append({
            "run_id": f"run_{i:04d}",
            "agent_id": agent_id,
            "status": status,
            "timestamp": timestamp.isoformat(),
            "duration_ms": duration_ms,
        })


def _aggregate_metrics(
    agent_id: Optional[str] = None,
    time_range: str = "24h",
) -> dict:
    """
    Aggregate metrics from run metrics.

    Args:
        agent_id: Filter by agent ID (optional)
        time_range: Time range to aggregate (e.g., 1h, 24h, 7d)

    Returns:
        Aggregated metrics dictionary
    """
    _initialize_sample_metrics()

    # Filter by agent_id if provided
    filtered = _run_metrics
    if agent_id:
        filtered = [m for m in filtered if m.get("agent_id") == agent_id]

    # Calculate time range filter
    # For simplicity, we use all data in development
    now = datetime.now(timezone.utc)

    # Aggregate
    total = len(filtered)
    completed = sum(1 for m in filtered if m.get("status") == "completed")
    failed = sum(1 for m in filtered if m.get("status") == "failed")
    running = sum(1 for m in filtered if m.get("status") == "running")
    pending = sum(1 for m in filtered if m.get("status") == "pending")

    # Calculate success rate
    success_rate = (completed / total * 100) if total > 0 else 0.0

    # Calculate average duration
    durations = [m.get("duration_ms") for m in filtered if m.get("duration_ms")]
    avg_duration = int(sum(durations) / len(durations)) if durations else 0

    # By agent breakdown
    by_agent = {}
    agent_ids = set(m.get("agent_id") for m in filtered if m.get("agent_id"))
    for aid in agent_ids:
        agent_metrics = [m for m in filtered if m.get("agent_id") == aid]
        agent_total = len(agent_metrics)
        agent_completed = sum(1 for m in agent_metrics if m.get("status") == "completed")
        agent_durations = [m.get("duration_ms") for m in agent_metrics if m.get("duration_ms")]

        by_agent[aid] = {
            "total_runs": agent_total,
            "success_rate": (agent_completed / agent_total * 100) if agent_total > 0 else 0.0,
            "avg_duration_ms": int(sum(agent_durations) / len(agent_durations)) if agent_durations else 0,
            "completed": agent_completed,
            "failed": sum(1 for m in agent_metrics if m.get("status") == "failed"),
        }

    # By status breakdown
    by_status = {
        "completed": completed,
        "failed": failed,
        "running": running,
        "pending": pending,
    }

    return {
        "total_runs": total,
        "success_rate": round(success_rate, 2),
        "avg_duration_ms": avg_duration,
        "pending_count": pending,
        "failed_count": failed,
        "completed_count": completed,
        "running_count": running,
        "period_start": _run_metrics[0]["timestamp"] if _run_metrics else _now_iso(),
        "period_end": _run_metrics[-1]["timestamp"] if _run_metrics else _now_iso(),
        "by_agent": by_agent,
        "by_status": by_status,
    }


# ---- Endpoints ----

@router.get("/runtime", response_model=RuntimeMetricsResponse)
async def get_runtime_metrics(
    request: Request,
    agent_id: Optional[str] = Query(None, description="Filter by agent_id"),
    time_range: str = Query("24h", description="Time range (1h, 24h, 7d, 30d)"),
):
    """
    Get runtime metrics.

    GET /api/v1/platform/metrics/runtime

    Query Parameters:
    - agent_id: Filter by agent ID (optional)
    - time_range: Time range to aggregate (default: 24h)

    Returns:
    - total_runs: Total number of runs
    - success_rate: Success rate as percentage (0-100)
    - avg_duration_ms: Average run duration in milliseconds
    - pending_count: Number of pending runs
    - by_agent: Metrics broken down by agent_id
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    metrics = _aggregate_metrics(agent_id=agent_id, time_range=time_range)

    return RuntimeMetricsResponse(**metrics)


@router.get("/health/detailed", response_model=DetailedHealthResponse)
async def get_detailed_health(
    request: Request,
):
    """
    Get detailed health check with service status and response times.

    GET /api/v1/platform/metrics/health/detailed

    Returns:
    - gateway: Gateway service status
    - status: Overall status (healthy/degraded/unhealthy)
    - services: Detailed status of each downstream service
    - timestamp: Health check timestamp
    """
    import httpx
    from gateway.router import get_router

    gw = get_router()
    services: dict[str, ServiceHealthDetail] = {}
    overall_status = "healthy"

    # Check platform-runtime
    try:
        import time
        start = time.time()
        resp = await gw.client.get(
            f"{gw._runtime_url}/runtime/health",
            timeout=5.0
        )
        response_time_ms = int((time.time() - start) * 1000)

        if resp.status_code == 200:
            services["platform_runtime"] = ServiceHealthDetail(
                status="ok",
                response_time_ms=response_time_ms
            )
        else:
            services["platform_runtime"] = ServiceHealthDetail(
                status="degraded",
                response_time_ms=response_time_ms,
                error=f"HTTP {resp.status_code}"
            )
            overall_status = "degraded"
    except httpx.TimeoutException:
        services["platform_runtime"] = ServiceHealthDetail(
            status="unhealthy",
            error="Timeout"
        )
        overall_status = "unhealthy"
    except Exception as e:
        services["platform_runtime"] = ServiceHealthDetail(
            status="unhealthy",
            error=str(e)
        )
        overall_status = "unhealthy"

    # Check platform-control
    try:
        import time
        start = time.time()
        from gateway.settings import settings
        resp = await gw.client.get(
            f"{settings.control_base_url.rstrip('/')}/health",
            timeout=5.0
        )
        response_time_ms = int((time.time() - start) * 1000)

        if resp.status_code == 200:
            services["platform_control"] = ServiceHealthDetail(
                status="ok",
                response_time_ms=response_time_ms
            )
        else:
            services["platform_control"] = ServiceHealthDetail(
                status="degraded",
                response_time_ms=response_time_ms,
                error=f"HTTP {resp.status_code}"
            )
            if overall_status == "healthy":
                overall_status = "degraded"
    except httpx.TimeoutException:
        services["platform_control"] = ServiceHealthDetail(
            status="unhealthy",
            error="Timeout"
        )
        if overall_status == "healthy":
            overall_status = "degraded"
    except Exception as e:
        services["platform_control"] = ServiceHealthDetail(
            status="unhealthy",
            error=str(e)
        )
        if overall_status == "healthy":
            overall_status = "degraded"

    # Check agentbuilder
    try:
        import time
        start = time.time()
        from gateway.settings import settings
        resp = await gw.client.get(
            f"{settings.agentbuilder_base_url.rstrip('/')}/health",
            timeout=5.0
        )
        response_time_ms = int((time.time() - start) * 1000)

        if resp.status_code == 200:
            services["agentbuilder"] = ServiceHealthDetail(
                status="ok",
                response_time_ms=response_time_ms
            )
        else:
            services["agentbuilder"] = ServiceHealthDetail(
                status="degraded",
                response_time_ms=response_time_ms,
                error=f"HTTP {resp.status_code}"
            )
            if overall_status == "healthy":
                overall_status = "degraded"
    except httpx.TimeoutException:
        services["agentbuilder"] = ServiceHealthDetail(
            status="unhealthy",
            error="Timeout"
        )
        if overall_status == "healthy":
            overall_status = "degraded"
    except Exception as e:
        services["agentbuilder"] = ServiceHealthDetail(
            status="unhealthy",
            error=str(e)
        )
        if overall_status == "healthy":
            overall_status = "degraded"

    # Check infrastructure
    try:
        import time
        start = time.time()
        from gateway.settings import settings
        resp = await gw.client.get(
            f"{settings.infra_base_url.rstrip('/')}/health",
            timeout=5.0
        )
        response_time_ms = int((time.time() - start) * 1000)

        if resp.status_code == 200:
            services["infrastructure"] = ServiceHealthDetail(
                status="ok",
                response_time_ms=response_time_ms
            )
        else:
            services["infrastructure"] = ServiceHealthDetail(
                status="degraded",
                response_time_ms=response_time_ms,
                error=f"HTTP {resp.status_code}"
            )
            if overall_status == "healthy":
                overall_status = "degraded"
    except httpx.TimeoutException:
        services["infrastructure"] = ServiceHealthDetail(
            status="unhealthy",
            error="Timeout"
        )
        if overall_status == "healthy":
            overall_status = "degraded"
    except Exception as e:
        services["infrastructure"] = ServiceHealthDetail(
            status="unhealthy",
            error=str(e)
        )
        if overall_status == "healthy":
            overall_status = "degraded"

    return DetailedHealthResponse(
        gateway="ok",
        status=overall_status,
        services=services,
        timestamp=_now_iso(),
    )
