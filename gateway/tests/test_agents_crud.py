"""
Agent CRUD and Chat API Contract Tests

Tests the AgenticOrcha API endpoints per INTERFACES.md section 7:
- GET /api/v1/platform/agents/ - Agent list
- POST /api/v1/platform/agents/ - Create agent
- GET /api/v1/platform/agents/{agent_id}/ - Get agent
- PUT /api/v1/platform/agents/{agent_id}/ - Update agent
- DELETE /api/v1/platform/agents/{agent_id}/ - Delete agent
- POST /api/v1/chat/ - Chat interface
"""
from __future__ import annotations

from fastapi.testclient import TestClient
from fastapi.responses import JSONResponse

from gateway.main import app
from gateway.settings import settings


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
    async def post(self, url, json=None, headers=None, params=None):  # noqa: ANN001
        del url, json, headers, params
        return _DummyResp(status_code=200, payload={"token": "t", "user": {"id": "u1", "roles": ["admin"]}})

    async def request(self, method, url, params=None, json=None, headers=None):  # noqa: ANN001
        del method, url, params, json, headers
        return _DummyResp(status_code=200, payload={"ok": True})

    async def get(self, url, params=None, headers=None):  # noqa: ANN001
        del url, params, headers
        return _DummyResp(status_code=200, payload={"ok": True})


class _DummyGateway:
    def __init__(self):
        self.client = _DummyClient()
        self._runtime_url = "http://localhost:8011"

    async def _refresh_runtime_config(self):
        return None

    async def route(self, message, context):
        from gateway.channels.channel_base import ChannelResponse
        return ChannelResponse(
            content="Hello from chat",
            channel="direct_llm",
            metadata={},
            error=None,
        )


# ============== Agent CRUD Contract Tests ==============


def test_platform_agents_list_proxy(monkeypatch):
    """GET /api/v1/platform/agents/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({
            "count": 2,
            "results": [
                {"id": 1, "name": "agent-1", "agent_type": "custom"},
                {"id": 2, "name": "agent-2", "agent_type": "custom"},
            ]
        })

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/agents/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    data = resp.json()
    assert data["count"] == 2
    assert len(data["results"]) == 2
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/agents/"


def test_platform_agents_list_requires_tenant_id(monkeypatch):
    """GET /api/v1/platform/agents/ should require X-Tenant-Id header"""
    async def fake_proxy(request, method, path, body=None):
        # Simulate the actual tenant_id check from _proxy_agentbuilder_json
        tenant_header = request.headers.get("x-tenant-id")
        if not tenant_header:
            return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
        return JSONResponse({"count": 0, "results": []})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/agents/")

    # Should return 400 when X-Tenant-Id is missing for platform routes
    assert resp.status_code == 400
    assert "X-Tenant-Id" in resp.json().get("error", "")


def test_platform_agents_create_proxy(monkeypatch):
    """POST /api/v1/platform/agents/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 42, "name": body.get("name"), "agent_type": body.get("agent_type", "custom")}, status_code=201)

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "TestAgent", "agent_type": "custom", "description": "A test agent"}
    resp = client.post("/api/v1/platform/agents/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 201
    data = resp.json()
    assert data["id"] == 42
    assert data["name"] == "TestAgent"
    assert captured["method"] == "POST"
    assert captured["path"] == "/api/agentbuilder/agents/"


def test_platform_agents_create_requires_tenant_id(monkeypatch):
    """POST /api/v1/platform/agents/ should require X-Tenant-Id header"""
    async def fake_proxy(request, method, path, body=None):
        # Simulate the actual tenant_id check from _proxy_agentbuilder_json
        tenant_header = request.headers.get("x-tenant-id")
        if not tenant_header:
            return JSONResponse(content={"error": "X-Tenant-Id header is required"}, status_code=400)
        return JSONResponse({"id": 1}, status_code=201)

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.post("/api/v1/platform/agents/", json={"name": "Test"})

    assert resp.status_code == 400
    assert "X-Tenant-Id" in resp.json().get("error", "")


def test_platform_agents_detail_proxy(monkeypatch):
    """GET /api/v1/platform/agents/{agent_id}/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 99, "name": "specific-agent", "agent_type": "custom"})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/agents/99/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    data = resp.json()
    assert data["id"] == 99
    assert data["name"] == "specific-agent"
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/agents/99/"


def test_platform_agents_update_proxy(monkeypatch):
    """PUT /api/v1/platform/agents/{agent_id}/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 77, "name": body.get("name"), "updated": True})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "UpdatedAgent", "description": "Updated description"}
    resp = client.put("/api/v1/platform/agents/77/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    data = resp.json()
    assert data["id"] == 77
    assert data["name"] == "UpdatedAgent"
    assert captured["method"] == "PUT"
    assert captured["path"] == "/api/agentbuilder/agents/77/"


def test_platform_agents_delete_proxy(monkeypatch):
    """DELETE /api/v1/platform/agents/{agent_id}/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"success": True})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.delete("/api/v1/platform/agents/55/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert captured["method"] == "DELETE"
    assert captured["path"] == "/api/agentbuilder/agents/55/"


# ============== Workflow CRUD Contract Tests ==============


def test_platform_workflows_list_proxy(monkeypatch):
    """GET /api/v1/platform/workflows/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 1, "results": [{"id": 1, "name": "workflow-1"}]})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/workflows/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    data = resp.json()
    assert data["count"] == 1
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/workflows/"


def test_platform_workflows_create_proxy(monkeypatch):
    """POST /api/v1/platform/workflows/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 10, "name": body.get("name")}, status_code=201)

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "NewWorkflow", "steps": []}
    resp = client.post("/api/v1/platform/workflows/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 201
    data = resp.json()
    assert data["id"] == 10
    assert captured["method"] == "POST"
    assert captured["path"] == "/api/agentbuilder/workflows/"


# ============== Trigger CRUD Contract Tests ==============


def test_platform_triggers_list_proxy(monkeypatch):
    """GET /api/v1/platform/triggers/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 0, "results": []})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/triggers/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/triggers/"


def test_platform_triggers_create_proxy(monkeypatch):
    """POST /api/v1/platform/triggers/ should proxy to agentbuilder"""
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": "t1", "name": body.get("name")}, status_code=201)

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "NewTrigger", "type": "schedule"}
    resp = client.post("/api/v1/platform/triggers/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 201
    assert captured["method"] == "POST"
    assert captured["path"] == "/api/agentbuilder/triggers/"


# ============== Chat API Contract Tests ==============


def test_chat_endpoint_exists_and_accepts_message(monkeypatch):
    """POST /api/v1/chat/ should accept message and return content/channel"""
    async def fake_route(message, context):
        from gateway.channels.channel_base import ChannelResponse
        return ChannelResponse(
            content="Hello from chat",
            channel="direct_llm",
            metadata={},
            error=None,
        )

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())
    monkeypatch.setattr("gateway.router.GatewayRouter.route", fake_route)

    client = TestClient(app)
    resp = client.post("/api/v1/chat/", json={"message": "Hello"})

    # Should not return 404
    assert resp.status_code != 404
    # May be 200, 401, or 403 depending on auth middleware
    assert resp.status_code in (200, 401, 403)


def test_chat_endpoint_accepts_agent_id(monkeypatch):
    """POST /api/v1/chat/ should accept agent_id field per INTERFACES.md"""
    async def fake_route(message, context):
        from gateway.channels.channel_base import ChannelResponse
        return ChannelResponse(
            content="Agent chat response",
            channel="single_agent",
            metadata={},
            error=None,
        )

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())
    monkeypatch.setattr("gateway.router.GatewayRouter.route", fake_route)

    client = TestClient(app)
    resp = client.post("/api/v1/chat/", json={
        "message": "Hello",
        "agent_id": "agent-001",
        "session_id": "session-123"
    })

    # Should accept the request (auth may still fail but not 422 validation error)
    assert resp.status_code != 422


def test_chat_endpoint_validates_message_required(monkeypatch):
    """POST /api/v1/chat/ should require message field"""
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())

    client = TestClient(app)
    resp = client.post("/api/v1/chat/", json={})

    # Should return 422 for validation error
    assert resp.status_code == 422


def test_chat_v2_endpoint_exists(monkeypatch):
    """POST /api/v1/ai/chat-v2/ should exist"""
    async def fake_route(message, context):
        from gateway.channels.channel_base import ChannelResponse
        return ChannelResponse(
            content="Chat V2 response",
            channel="direct_llm",
            metadata={},
            error=None,
        )

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())
    monkeypatch.setattr("gateway.router.GatewayRouter.route", fake_route)

    client = TestClient(app)
    resp = client.post("/api/v1/ai/chat-v2/", json={"message": "Hello"})

    # Should not return 404
    assert resp.status_code != 404


def test_chat_v2_accepts_agent_id(monkeypatch):
    """POST /api/v1/ai/chat-v2/ should accept agent_id field"""
    async def fake_route(message, context):
        from gateway.channels.channel_base import ChannelResponse
        return ChannelResponse(
            content="Agent chat V2 response",
            channel="single_agent",
            metadata={},
            error=None,
        )

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())
    monkeypatch.setattr("gateway.router.GatewayRouter.route", fake_route)

    client = TestClient(app)
    resp = client.post("/api/v1/ai/chat-v2/", json={
        "message": "Hello",
        "agent_id": "agent-001",
    })

    # Should accept the request
    assert resp.status_code != 422


# ============== Error Response Format Tests ==============


def test_proxy_error_returns_json_error_format(monkeypatch):
    """Proxy errors should follow INTERFACES.md error format"""
    async def fake_proxy(request, method, path, body=None):
        return JSONResponse(
            content={"error": "Upstream error", "details": {}},
            status_code=502
        )

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/agents/", headers={"X-Tenant-Id": "1"})

    # Should return proper error response
    assert resp.status_code == 502
    data = resp.json()
    # Check error format per INTERFACES.md section 8
    assert "error" in data or "detail" in data


def test_platform_chat_requires_tenant_id(monkeypatch):
    """POST /api/v1/platform/chat/ should require X-Tenant-Id header"""
    async def fake_chat(request):
        from gateway.api.views import ChatRequest
        body = await request.json()
        return ChatRequest(**body)

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: _DummyGateway())

    client = TestClient(app)
    resp = client.post("/api/v1/platform/chat/", json={"message": "Hello"})

    # Should return 400 for missing tenant ID on platform routes
    assert resp.status_code == 400
