from __future__ import annotations

import importlib
import sys
from pathlib import Path

from fastapi.testclient import TestClient

from gateway.main import app as gateway_app


class _DummyResp:
    def __init__(self, status_code: int = 200, payload: dict | None = None):
        self.status_code = status_code
        self._payload = payload or {}
        self.content = b"{}"
        self.headers = {}
        self.text = "{}"

    def json(self):
        return self._payload


class _DummyClient:
    async def post(self, url, json=None, headers=None):  # noqa: ANN001
        del url, json, headers
        return _DummyResp(status_code=200, payload={"token": "t", "user": {"id": "u1", "roles": ["admin"]}})

    async def request(self, method, url, params=None, json=None, headers=None):  # noqa: ANN001
        del method, url, params, json, headers
        return _DummyResp(status_code=200, payload={"ok": True})


class _DummyGateway:
    def __init__(self):
        self.client = _DummyClient()

    async def _refresh_runtime_config(self):
        return None


class _AccountForwardClient:
    async def __aenter__(self):
        return self

    async def __aexit__(self, exc_type, exc, tb):
        del exc_type, exc, tb
        return False

    async def request(self, method, url, json=None, headers=None):  # noqa: ANN001
        del method, url, json, headers
        return _DummyResp(status_code=200, payload={"ok": True})


def _load_infra_app():
    infra_root = Path(__file__).resolve().parents[2] / "infrastructure"
    if str(infra_root) not in sys.path:
        sys.path.insert(0, str(infra_root))
    infra_main = importlib.import_module("app.main")
    infra_main._init_auth_db()
    return infra_main.app


def test_contract_requires_api_auth_login_route(monkeypatch):
    """
    INTERFACES.md defines /api/auth/login/.
    Current gateway does not expose this route.
    """
    monkeypatch.setattr("gateway.api.auth_views.httpx.AsyncClient", lambda timeout=30.0: _AccountForwardClient())
    client = TestClient(gateway_app)
    resp = client.post("/api/auth/login/", json={"username": "13800000000", "password": "password123"})
    assert resp.status_code != 404


def test_contract_requires_api_auth_me_route(monkeypatch):
    """
    INTERFACES.md defines /api/auth/me/.
    Current gateway does not expose this route.
    """
    monkeypatch.setattr("gateway.api.auth_views.httpx.AsyncClient", lambda timeout=30.0: _AccountForwardClient())
    client = TestClient(gateway_app)
    resp = client.get("/api/auth/me/", headers={"Authorization": "Bearer fake"})
    assert resp.status_code != 404


def test_platform_login_should_not_require_existing_bearer(monkeypatch):
    """
    /api/v1/platform/auth/login/ should be public entry.
    It is currently blocked by JWT middleware and returns 401.
    """
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())
    client = TestClient(gateway_app)
    resp = client.post(
        "/api/v1/platform/auth/login/",
        json={"email": "demo@fipai.cn", "password": "demo"},
    )
    assert resp.status_code != 401


def test_internal_auth_verify_requires_service_auth():
    """
    Internal endpoint should require service-level auth guard.
    It currently accepts dev-user-token directly.
    """
    infra_app = _load_infra_app()
    client = TestClient(infra_app)
    resp = client.post("/internal/auth/verify", headers={"Authorization": "Bearer dev-user-token"})
    assert resp.status_code in (401, 403)


def test_internal_audit_log_requires_service_auth():
    """
    Internal audit write endpoint should not be writable without service auth.
    """
    infra_app = _load_infra_app()
    client = TestClient(infra_app)
    resp = client.post(
        "/internal/audit/log",
        json={
            "tenant_id": "1",
            "actor": "u1",
            "action": "test.action",
            "source": "test-suite",
            "details": {},
        },
    )
    assert resp.status_code in (401, 403)
