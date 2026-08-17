from __future__ import annotations
"""External Adapter Layer API.

Standardized interfaces for external system integrations:
- /api/v1/adapters/data/*  — Data Platform Adapter
- /api/v1/adapters/ops/*   — Ops Brain Adapter
- /api/v1/adapters/crm/*   — Business System Adapter (CRM)

Features:
- Tenant context propagation (X-Tenant-Id)
- Configurable timeout + retry
- Error classification (timeout / http_status / unknown)
"""
import logging
import random
from typing import Any, Optional

import httpx
from fastapi import APIRouter, HTTPException, Query, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from gateway.settings import settings

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/adapters", tags=["adapters"])

# Default adapter timeouts
DEFAULT_TIMEOUT_SECONDS = 30.0
DEFAULT_MAX_RETRIES = 2


# ---- Pydantic Models ----

class DataQueryRequest(BaseModel):
    query: str = Field(..., description="SQL or query string")
    params: Optional[dict] = Field(None, description="Query parameters")
    timeout: float = Field(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0)
    max_retries: int = Field(DEFAULT_MAX_RETRIES, ge=0, le=5)


class DataQueryResponse(BaseModel):
    success: bool
    data: Any = None
    row_count: Optional[int] = None
    error_type: Optional[str] = None
    error_message: Optional[str] = None


class OpsMetricsRequest(BaseModel):
    metric_names: list[str] = Field(..., description="List of metric names to fetch")
    time_range: Optional[str] = Field("1h", description="Time range (e.g., 1h, 24h, 7d)")
    timeout: float = Field(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0)


class OpsMetricsResponse(BaseModel):
    success: bool
    metrics: dict[str, Any] = Field(default_factory=dict)
    error_type: Optional[str] = None
    error_message: Optional[str] = None


class OpsInsightsRequest(BaseModel):
    insight: dict = Field(..., description="Insight payload")
    topic: Optional[str] = None
    timeout: float = Field(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0)


class OpsInsightsResponse(BaseModel):
    success: bool
    insight_id: Optional[str] = None
    error_type: Optional[str] = None
    error_message: Optional[str] = None


class CRMCustomer:
    name: str
    company: Optional[str] = None
    phone: Optional[str] = None
    email: Optional[str] = None
    source: Optional[str] = None


class CRMLeadCreateRequest(BaseModel):
    name: str = Field(..., description="Customer/Lead name")
    company: Optional[str] = None
    phone: Optional[str] = None
    email: Optional[str] = None
    source: Optional[str] = "api"
    custom_fields: Optional[dict] = None
    timeout: float = Field(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0)


class CRMLeadCreateResponse(BaseModel):
    success: bool
    lead_id: Optional[str] = None
    error_type: Optional[str] = None
    error_message: Optional[str] = None


class CRMLeadUpdateRequest(BaseModel):
    name: Optional[str] = None
    company: Optional[str] = None
    phone: Optional[str] = None
    email: Optional[str] = None
    custom_fields: Optional[dict] = None
    timeout: float = Field(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0)


class CRMLeadUpdateResponse(BaseModel):
    success: bool
    updated: bool = False
    error_type: Optional[str] = None
    error_message: Optional[str] = None


# ---- Adapter Base URLs (configurable via settings) ----

def _data_platform_url() -> str:
    return getattr(settings, "dataplatform_base_url", "http://localhost:8090").rstrip("/")


def _ops_brain_url() -> str:
    return getattr(settings, "opsbrain_base_url", "http://localhost:8070").rstrip("/")


def _crm_base_url() -> str:
    return getattr(settings, "crm_base_url", "http://localhost:8060").rstrip("/")


# ---- Error Classification ----

def _classify_error(exc: Exception) -> tuple[str, str]:
    """Classify error into type and return (error_type, message)."""
    if isinstance(exc, httpx.TimeoutException):
        return "timeout", f"Request timed out: {str(exc)}"
    if isinstance(exc, httpx.HTTPStatusError):
        return "http_status", f"HTTP {exc.response.status_code}: {str(exc)}"
    if isinstance(exc, httpx.ConnectError):
        return "connection_error", f"Connection failed: {str(exc)}"
    return "unknown", str(exc)


# ---- Data Platform Adapter ----

@router.post("/data/query")
async def data_query(request: Request, body: DataQueryRequest):
    """Query data platform for structured data.

    - Proxies to data platform service
    - Propagates tenant context (X-Tenant-Id)
    - Configurable timeout + retries
    - Returns error classification on failure
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
        "content-type": "application/json",
    }

    payload = {
        "query": body.query,
        "params": body.params or {},
    }

    async with httpx.AsyncClient(timeout=httpx.Timeout(body.timeout)) as client:
        for attempt in range(body.max_retries + 1):
            try:
                resp = await client.post(
                    f"{_data_platform_url()}/query",
                    json=payload,
                    headers=headers,
                )
                resp.raise_for_status()
                result = resp.json()

                return DataQueryResponse(
                    success=True,
                    data=result.get("data", result.get("rows", [])),
                    row_count=result.get("row_count", result.get("count")),
                )

            except httpx.TimeoutException as e:
                if attempt == body.max_retries:
                    error_type, error_message = _classify_error(e)
                    logger.warning(
                        f"Data query timeout after {body.max_retries + 1} attempts",
                        extra={"tenant_id": tenant_id, "query": body.query[:100]},
                    )
                    return DataQueryResponse(
                        success=False,
                        error_type=error_type,
                        error_message=error_message,
                    )
                await client.aclose()
                continue

            except httpx.HTTPStatusError as e:
                error_type, error_message = _classify_error(e)
                logger.warning(
                    f"Data query HTTP error",
                    extra={"tenant_id": tenant_id, "status": e.response.status_code},
                )
                return DataQueryResponse(
                    success=False,
                    error_type=error_type,
                    error_message=error_message,
                )

            except Exception as e:
                error_type, error_message = _classify_error(e)
                logger.exception(f"Data query error")
                return DataQueryResponse(
                    success=False,
                    error_type=error_type,
                    error_message=error_message,
                )


# ---- Ops Brain Adapter ----

@router.get("/ops/metrics")
async def ops_metrics(
    request: Request,
    metric_names: str = Query(..., description="Comma-separated metric names"),
    time_range: str = Query("1h", description="Time range (e.g., 1h, 24h, 7d)"),
    timeout: float = Query(DEFAULT_TIMEOUT_SECONDS, ge=1.0, le=120.0),
):
    """Fetch metrics from Ops Brain.

    - Proxies to ops_brain service
    - Propagates tenant context
    - Returns error classification on failure
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
    }

    params = {
        "metrics": metric_names,
        "time_range": time_range,
    }

    async with httpx.AsyncClient(timeout=httpx.Timeout(timeout)) as client:
        try:
            resp = await client.get(
                f"{_ops_brain_url()}/metrics",
                params=params,
                headers=headers,
            )
            resp.raise_for_status()
            result = resp.json()

            return OpsMetricsResponse(
                success=True,
                metrics=result.get("metrics", result),
            )

        except Exception as e:
            error_type, error_message = _classify_error(e)
            logger.warning(f"Ops metrics error: {error_message}")
            return OpsMetricsResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )


@router.post("/ops/insights")
async def ops_insights(request: Request, body: OpsInsightsRequest):
    """Publish an insight to Ops Brain.

    - Proxies to ops_brain service
    - Propagates tenant context
    - Returns insight_id on success
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
        "content-type": "application/json",
    }

    payload = {
        "insight": body.insight,
        "topic": body.topic,
    }

    async with httpx.AsyncClient(timeout=httpx.Timeout(body.timeout)) as client:
        try:
            resp = await client.post(
                f"{_ops_brain_url()}/insights",
                json=payload,
                headers=headers,
            )
            resp.raise_for_status()
            result = resp.json()

            return OpsInsightsResponse(
                success=True,
                insight_id=result.get("insight_id"),
            )

        except Exception as e:
            error_type, error_message = _classify_error(e)
            logger.warning(f"Ops insights error: {error_message}")
            return OpsInsightsResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )


# ---- Business System (CRM) Adapter ----

@router.post("/crm/lead")
async def crm_lead_create(request: Request, body: CRMLeadCreateRequest):
    """Create a CRM lead/customer record.

    - Proxies to CRM service
    - Propagates tenant context
    - Returns lead_id on success
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
        "content-type": "application/json",
    }

    payload = {
        "name": body.name,
        "company": body.company,
        "phone": body.phone,
        "email": body.email,
        "source": body.source,
        "custom_fields": body.custom_fields or {},
    }

    async with httpx.AsyncClient(timeout=httpx.Timeout(body.timeout)) as client:
        try:
            resp = await client.post(
                f"{_crm_base_url()}/leads",
                json=payload,
                headers=headers,
            )
            resp.raise_for_status()
            result = resp.json()

            return CRMLeadCreateResponse(
                success=True,
                lead_id=result.get("lead_id") or result.get("id"),
            )

        except httpx.HTTPStatusError as e:
            error_type, error_message = _classify_error(e)
            logger.warning(f"CRM lead create HTTP error: {e.response.status_code}")
            return CRMLeadCreateResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )

        except Exception as e:
            error_type, error_message = _classify_error(e)
            logger.warning(f"CRM lead create error: {error_message}")
            return CRMLeadCreateResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )


@router.put("/crm/lead/{lead_id}")
async def crm_lead_update(request: Request, lead_id: str, body: CRMLeadUpdateRequest):
    """Update an existing CRM lead/customer record.

    - Proxies to CRM service
    - Propagates tenant context
    - Returns updated status
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
        "content-type": "application/json",
    }

    payload = {}
    if body.name is not None:
        payload["name"] = body.name
    if body.company is not None:
        payload["company"] = body.company
    if body.phone is not None:
        payload["phone"] = body.phone
    if body.email is not None:
        payload["email"] = body.email
    if body.custom_fields is not None:
        payload["custom_fields"] = body.custom_fields

    if not payload:
        return CRMLeadUpdateResponse(success=True, updated=False, error_message="No fields to update")

    async with httpx.AsyncClient(timeout=httpx.Timeout(body.timeout)) as client:
        try:
            resp = await client.put(
                f"{_crm_base_url()}/leads/{lead_id}",
                json=payload,
                headers=headers,
            )
            resp.raise_for_status()

            return CRMLeadUpdateResponse(success=True, updated=True)

        except httpx.HTTPStatusError as e:
            if e.response.status_code == 404:
                return CRMLeadUpdateResponse(
                    success=False,
                    updated=False,
                    error_type="not_found",
                    error_message=f"Lead {lead_id} not found",
                )
            error_type, error_message = _classify_error(e)
            return CRMLeadUpdateResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )

        except Exception as e:
            error_type, error_message = _classify_error(e)
            logger.warning(f"CRM lead update error: {error_message}")
            return CRMLeadUpdateResponse(
                success=False,
                error_type=error_type,
                error_message=error_message,
            )


@router.get("/crm/lead/{lead_id}")
async def crm_lead_get(request: Request, lead_id: str):
    """Get a CRM lead/customer record by ID.

    - Proxies to CRM service
    - Propagates tenant context
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    headers = {
        "x-tenant-id": tenant_id,
    }

    async with httpx.AsyncClient(timeout=httpx.Timeout(DEFAULT_TIMEOUT_SECONDS)) as client:
        try:
            resp = await client.get(
                f"{_crm_base_url()}/leads/{lead_id}",
                headers=headers,
            )
            resp.raise_for_status()
            result = resp.json()

            return JSONResponse(content={"success": True, "lead": result})

        except httpx.HTTPStatusError as e:
            if e.response.status_code == 404:
                return JSONResponse(
                    content={"success": False, "error": f"Lead {lead_id} not found"},
                    status_code=404,
                )
            return JSONResponse(
                content={"success": False, "error": str(e)},
                status_code=e.response.status_code,
            )

        except Exception as e:
            error_type, error_message = _classify_error(e)
            return JSONResponse(
                content={"success": False, "error_type": error_type, "error": error_message},
                status_code=502,
            )
