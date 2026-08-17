from __future__ import annotations

from fastapi.testclient import TestClient

from gateway.auth_middleware import JWTAuthMiddleware
from gateway.main import app
from gateway.settings import settings


def test_health_is_public():
    client = TestClient(app)
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json().get("status") == "ok"


def test_openapi_exposes_api_v1_routes():
    client = TestClient(app)
    resp = client.get("/openapi.json")
    assert resp.status_code == 200

    paths = (resp.json() or {}).get("paths") or {}
    assert any(path.startswith("/api/v1/") for path in paths)


def test_invalid_auth_header_is_rejected(monkeypatch):
    original_jwt_enabled = settings.jwt_auth_middleware_enabled
    original_infra_enabled = settings.infra_auth_enabled
    settings.jwt_auth_middleware_enabled = True
    settings.infra_auth_enabled = False
    try:
        client = TestClient(app)
        resp = client.get("/api/v1/skills/", headers={"Authorization": "NotBearer some-token"})
        assert resp.status_code == 401
    finally:
        settings.jwt_auth_middleware_enabled = original_jwt_enabled
        settings.infra_auth_enabled = original_infra_enabled


def test_missing_product_scope_is_forbidden(monkeypatch):
    original_jwt_enabled = settings.jwt_auth_middleware_enabled
    original_infra_enabled = settings.infra_auth_enabled
    settings.jwt_auth_middleware_enabled = True
    settings.infra_auth_enabled = False

    async def _fake_verify_token(self, token: str):  # noqa: ARG001
        return {"user_id": "u1", "tenant_id": "t1", "product_scopes": []}

    monkeypatch.setattr(JWTAuthMiddleware, "_verify_token", _fake_verify_token)

    try:
        client = TestClient(app)
        resp = client.get("/api/v1/skills/", headers={"Authorization": "Bearer some-token"})
        assert resp.status_code == 403
    finally:
        settings.jwt_auth_middleware_enabled = original_jwt_enabled
        settings.infra_auth_enabled = original_infra_enabled
