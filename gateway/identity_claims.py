"""Validation for the FIP JWT principal identity shape."""

from __future__ import annotations

from typing import Any


def require_verified_jwt_payload(payload: dict[str, Any] | None) -> dict[str, Any]:
    """Make a failed JWT verification terminal for Bearer requests."""
    if not isinstance(payload, dict):
        raise ValueError("invalid or expired token")
    return payload


def validate_principal_claims(payload: dict[str, Any]) -> dict[str, Any]:
    """Validate mutually exclusive user and service principal claims.

    Signature, issuer, audience, expiry, and product scopes are validated by
    the gateway middleware. This function only enforces the identity shape
    shared by FIP products.
    """
    principal_type = payload.get("principal_type")
    service_name = payload.get("service_name")
    user_id = payload.get("user_id")
    roles = payload.get("roles")
    platform_roles = payload.get("platform_roles")

    if not isinstance(roles, list) or not isinstance(platform_roles, list):
        raise ValueError("roles and platform_roles must be arrays")

    if principal_type == "user":
        if not isinstance(user_id, (str, int)) or not str(user_id).strip():
            raise ValueError("user principal requires user_id")
        if service_name is not None:
            raise ValueError("user principal must not contain service_name")
    elif principal_type == "service":
        if not isinstance(service_name, str) or not service_name.strip():
            raise ValueError("service principal requires service_name")
        if user_id is not None:
            raise ValueError("service principal must not contain user_id")
        if roles or platform_roles:
            raise ValueError("service principal must not contain roles")
    else:
        raise ValueError("principal_type must be user or service")

    return {
        "principal_type": principal_type,
        "service_name": service_name,
        "user_id": user_id,
        "roles": roles,
        "platform_roles": platform_roles,
    }


def validate_tenant_context(payload: dict[str, Any], tenant_header: str | None) -> str:
    """Require the explicit tenant header to match the JWT tenant claim."""
    tenant_id = payload.get("tenant_id") or payload.get("tid")
    if tenant_id is None or not str(tenant_id).strip():
        raise ValueError("tenant_id is required")
    if tenant_header is None or not tenant_header.strip():
        raise ValueError("X-Tenant-Id header is required")
    if tenant_header != str(tenant_id):
        raise ValueError("X-Tenant-Id header does not match tenant_id")
    return str(tenant_id)
