from __future__ import annotations

from typing import Any, Dict

from fastapi import HTTPException, Request

from gateway.settings import settings


async def verify_request_identity(request: Request, client) -> Dict[str, Any]:
    """Verify bearer token with infrastructure auth service and return identity context."""
    if not settings.infra_auth_enabled:
        return {}

    auth = request.headers.get("authorization")
    if not auth:
        return {}

    headers = {"authorization": auth}
    if settings.infra_internal_token:
        headers["x-internal-token"] = settings.infra_internal_token
    for k in ("x-trace-id", "x-run-id", "x-parent-run-id"):
        v = request.headers.get(k)
        if v:
            headers[k] = v

    url = f"{settings.infra_base_url.rstrip('/')}{settings.infra_auth_verify_path}"
    try:
        resp = await client.post(url, headers=headers)
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Auth verify upstream error: {str(exc)}")

    if resp.status_code != 200:
        raise HTTPException(status_code=401, detail="Unauthorized")

    data = resp.json() if resp.content else {}
    if not isinstance(data, dict) or not data.get("valid"):
        raise HTTPException(status_code=401, detail="Unauthorized")

    return {
        "user_id": str(data.get("user_id") or "").strip(),
        "tenant_id": str(data.get("tenant_id") or "").strip(),
        "roles": data.get("roles") if isinstance(data.get("roles"), list) else [],
    }
