from __future__ import annotations

from fastapi.testclient import TestClient

from gateway.main import app
from gateway.settings import settings


class _DummyResp:
    def __init__(self, status_code=200, payload=None, headers=None):
        self.status_code = status_code
        self._payload = payload if payload is not None else {}
        self.headers = headers or {}
        self.content = b"{}" if payload is not None else b""
        self.text = "{}"

    def json(self):
        return self._payload


class _DummyClient:
    def __init__(self):
        self.verify_url = None
        self.last_request_headers = None
        self.last_request_url = None
        self.verify_status = 200
        self.verify_payload = {"valid": True, "user_id": "u-1", "tenant_id": "t-1", "roles": ["admin"]}

    async def post(self, url, headers=None, json=None):
        del json
        self.verify_url = url
        if self.verify_status != 200:
            return _DummyResp(status_code=self.verify_status, payload={"detail": "unauthorized"})
        return _DummyResp(status_code=200, payload=self.verify_payload)

    async def request(self, method, url, params=None, json=None, headers=None):
        self.last_request_headers = headers or {}
        self.last_request_url = url
        return _DummyResp(status_code=200, payload={"ok": True})


class _DummyGateway:
    def __init__(self, client):
        self.client = client
        self._agentbuilder_url = "http://agentbuilder:8030"

    async def _refresh_runtime_config(self):
        return None


def test_gateway_verifies_bearer_and_injects_identity(monkeypatch):
    dummy_client = _DummyClient()
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway(dummy_client))
    monkeypatch.setattr(settings, "infra_auth_enabled", True)
    monkeypatch.setattr(settings, "infra_base_url", "http://infrastructure:8020")
    monkeypatch.setattr(settings, "infra_auth_verify_path", "/internal/auth/verify")
    monkeypatch.setattr(settings, "agentbuilder_base_url", "http://agentbuilder:8030")

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/dashboard/stats/",
        headers={"Authorization": "Bearer user-t-1-u-1"},
    )

    assert resp.status_code == 200
    assert dummy_client.verify_url == "http://infrastructure:8020/internal/auth/verify"
    assert dummy_client.last_request_url in {
        "http://agentbuilder:8030/api/agentbuilder/agents/",
        "http://localhost:8011/runtime/runs",
    }
    assert dummy_client.last_request_headers["x-user-id"] == "u-1"
    assert dummy_client.last_request_headers["x-tenant-id"] == "t-1"


def test_gateway_returns_401_when_verify_failed(monkeypatch):
    dummy_client = _DummyClient()
    dummy_client.verify_status = 401
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway(dummy_client))
    monkeypatch.setattr(settings, "infra_auth_enabled", True)
    monkeypatch.setattr(settings, "infra_base_url", "http://infrastructure:8020")
    monkeypatch.setattr(settings, "infra_auth_verify_path", "/internal/auth/verify")

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/dashboard/stats/",
        headers={"Authorization": "Bearer bad-token"},
    )

    assert resp.status_code == 401


def test_whitelist_auth_path_remains_accessible_without_auth(monkeypatch):
    dummy_client = _DummyClient()
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway(dummy_client))
    monkeypatch.setattr(settings, "infra_auth_enabled", True)

    client = TestClient(app)
    resp = client.post("/api/v1/platform/auth/login/", json={"email": "demo@aocha.ai", "password": "demo"})

    assert resp.status_code == 200
    assert "success" in resp.json()
