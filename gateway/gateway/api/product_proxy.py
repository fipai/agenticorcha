"""
Gateway Product Proxy Routes
Proxies requests to respective product microservices
"""
import logging
from typing import Dict
import httpx
from fastapi import APIRouter, HTTPException, Request

from gateway.settings import settings

logger = logging.getLogger(__name__)

router = APIRouter(tags=["product-proxy"])

def _orcha_base_url() -> str:
    return settings.orcha_proxy_base_url.rstrip("/")


def _datacognis_base_url() -> str:
    return settings.datacognis_proxy_base_url.rstrip("/")


def _decisionops_base_url() -> str:
    return settings.decisionops_proxy_base_url.rstrip("/")


def _build_proxy_headers(request: Request) -> Dict[str, str]:
    """Build headers for upstream proxying with JWT auth"""
    headers = {}
    for key in (
        "authorization",
        "x-tenant-id",
        "x-user-id",
        "x-trace-id",
        "x-run-id",
        "x-parent-run-id",
        "content-type",
    ):
        value = request.headers.get(key)
        if value:
            headers[key] = value
    return headers


# ============================================================================
# AgenticOrcha Proxy Routes
# ============================================================================

@router.api_route("/api/v1/agenticorcha/{path:path}", methods=["GET", "POST", "PUT", "DELETE", "PATCH"])
async def proxy_agenticorcha(path: str, request: Request):
    """Proxy requests to AgenticOrcha services (agentbuilder, platform-runtime, etc.)"""
    async with httpx.AsyncClient(timeout=60.0) as client:
        url = f"{_orcha_base_url()}/api/v1/{path}"
        headers = _build_proxy_headers(request)
        query = dict(request.query_params)

        try:
            body = await request.body() if request.method in ("POST", "PUT", "PATCH") else None
            resp = await client.request(
                method=request.method,
                url=url,
                params=query if query else None,
                content=body,
                headers=headers,
            )
            return _proxy_response(resp)
        except httpx.RequestError as e:
            logger.error(f"AgenticOrcha proxy failed: {e}")
            raise HTTPException(status_code=502, detail=f"AgenticOrcha service error: {str(e)}")


# ============================================================================
# DataCognis Proxy Routes
# ============================================================================

@router.api_route("/api/v1/datacognis/{path:path}", methods=["GET", "POST", "PUT", "DELETE", "PATCH"])
async def proxy_datacognis(path: str, request: Request):
    """Proxy requests to DataCognis services"""
    async with httpx.AsyncClient(timeout=60.0) as client:
        url = f"{_datacognis_base_url()}/api/{path}"
        headers = _build_proxy_headers(request)
        query = dict(request.query_params)

        try:
            body = await request.body() if request.method in ("POST", "PUT", "PATCH") else None
            resp = await client.request(
                method=request.method,
                url=url,
                params=query if query else None,
                content=body,
                headers=headers,
            )
            return _proxy_response(resp)
        except httpx.RequestError as e:
            logger.error(f"DataCognis proxy failed: {e}")
            raise HTTPException(status_code=502, detail=f"DataCognis service error: {str(e)}")


# ============================================================================
# DecisionOps Proxy Routes
# ============================================================================

@router.api_route("/api/v1/decisionops/{path:path}", methods=["GET", "POST", "PUT", "DELETE", "PATCH"])
async def proxy_decisionops(path: str, request: Request):
    """Proxy requests to DecisionOps services"""
    async with httpx.AsyncClient(timeout=60.0) as client:
        url = f"{_decisionops_base_url()}/api/v1/{path}"
        headers = _build_proxy_headers(request)
        query = dict(request.query_params)

        try:
            body = await request.body() if request.method in ("POST", "PUT", "PATCH") else None
            resp = await client.request(
                method=request.method,
                url=url,
                params=query if query else None,
                content=body,
                headers=headers,
            )
            return _proxy_response(resp)
        except httpx.RequestError as e:
            logger.error(f"DecisionOps proxy failed: {e}")
            raise HTTPException(status_code=502, detail=f"DecisionOps service error: {str(e)}")


# ============================================================================
# Health Check Routes
# ============================================================================

@router.get("/api/v1/agenticorcha/health")
async def health_agenticorcha():
    """Health check for AgenticOrcha"""
    return {"service": "agenticorcha", "status": "ok"}


@router.get("/api/v1/datacognis/health")
async def health_datacognis():
    """Health check for DataCognis"""
    async with httpx.AsyncClient(timeout=5.0) as client:
        try:
            resp = await client.get(f"{_datacognis_base_url()}/health")
            return resp.json()
        except httpx.RequestError:
            return {"service": "datacognis", "status": "degraded"}


@router.get("/api/v1/decisionops/health")
async def health_decisionops():
    """Health check for DecisionOps"""
    async with httpx.AsyncClient(timeout=5.0) as client:
        try:
            resp = await client.get(f"{_decisionops_base_url()}/health")
            return resp.json()
        except httpx.RequestError:
            return {"service": "decisionops", "status": "degraded"}


def _proxy_response(resp: httpx.Response):
    """Convert httpx response to FastAPI response"""
    from fastapi.responses import JSONResponse
    try:
        return JSONResponse(content=resp.json(), status_code=resp.status_code)
    except Exception:
        return JSONResponse(content={"error": resp.text}, status_code=resp.status_code)
