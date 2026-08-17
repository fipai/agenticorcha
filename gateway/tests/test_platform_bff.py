from __future__ import annotations

from fastapi.testclient import TestClient
from fastapi.responses import JSONResponse

from gateway.main import app


def test_platform_dashboard_stats_proxy(monkeypatch):
    captured = {"agentbuilder": {}, "runtime": {}}

    async def fake_agentbuilder(request, method, path, body=None):
        captured["agentbuilder"] = {"method": method, "path": path, "body": body}
        return JSONResponse({"count": 3, "results": []})

    async def fake_runtime(request, method, path, body=None):
        captured["runtime"] = {"method": method, "path": path, "body": body}
        return JSONResponse({"count": 7, "results": []})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_agentbuilder)
    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/dashboard/stats/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["total_agents"] == 3
    assert resp.json()["total_sessions"] == 7
    assert captured["agentbuilder"]["method"] == "GET"
    assert captured["agentbuilder"]["path"] == "/api/agentbuilder/agents/"
    assert captured["runtime"]["method"] == "GET"
    assert captured["runtime"]["path"] == "/runtime/runs"


def test_platform_agents_create_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 123, **(body or {})}, status_code=201)

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "bff-agent", "agent_type": "custom"}
    resp = client.post("/api/v1/platform/agents/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 201
    assert resp.json()["id"] == 123
    assert captured["method"] == "POST"
    assert captured["path"] == "/api/agentbuilder/agents/"
    assert captured["body"] == payload


def test_platform_agents_detail_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": 123, "name": "bff-agent", "agent_type": "custom"})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/agents/123/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["id"] == 123
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/agents/123/"
    assert captured["body"] is None


def test_platform_workflow_delete_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"success": True})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.delete("/api/v1/platform/workflows/88/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["success"] is True
    assert captured["method"] == "DELETE"
    assert captured["path"] == "/api/agentbuilder/workflows/88/"
    assert captured["body"] is None


def test_platform_prompt_config_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"config": {"system_prompt": "x"}})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/prompts/config/?agent_id=12", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["config"]["system_prompt"] == "x"
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/prompts/config/"
    assert captured["body"] is None


def test_platform_trigger_update_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"id": "t-1", "enabled": True})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"name": "daily", "enabled": True}
    resp = client.put("/api/v1/platform/triggers/t-1/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["id"] == "t-1"
    assert captured["method"] == "PUT"
    assert captured["path"] == "/api/agentbuilder/triggers/t-1/"
    assert captured["body"] == payload


def test_platform_trigger_dispatch_proxy_to_runtime(monkeypatch):
    captured = {}

    async def fake_runtime_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 1, "runtime_mode": "local_engine"})

    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime_proxy)

    client = TestClient(app)
    payload = {"event_type": "message_received", "message": "run now"}
    resp = client.post("/api/v1/platform/triggers/dispatch/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert captured["method"] == "POST"
    assert captured["path"] == "/runtime/dispatch-trigger"
    assert captured["body"] == payload


def test_platform_tasks_list_proxy_to_runtime(monkeypatch):
    captured = {}

    async def fake_runtime_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 0, "results": [], "runtime_mode": "local_engine"})

    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/tasks/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert captured["method"] == "GET"
    assert captured["path"] == "/runtime/tasks"
    assert captured["body"] is None


def test_platform_tasks_detail_proxy_to_runtime(monkeypatch):
    captured = {}

    async def fake_runtime_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"task_id": "t-1", "runtime_mode": "local_engine"})

    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/tasks/t-1/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert captured["method"] == "GET"
    assert captured["path"] == "/runtime/tasks/t-1"
    assert captured["body"] is None


def test_platform_tasks_execute_proxy_to_runtime(monkeypatch):
    captured = {}

    async def fake_runtime_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"task_id": "t-1", "runtime_mode": "local_engine"})

    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime_proxy)

    client = TestClient(app)
    resp = client.post("/api/v1/platform/tasks/t-1/execute/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert captured["method"] == "POST"
    assert captured["path"] == "/runtime/tasks/t-1/execute"
    assert captured["body"] is None


def test_platform_tasks_require_tenant_header():
    client = TestClient(app)

    list_resp = client.get("/api/v1/platform/tasks/")
    detail_resp = client.get("/api/v1/platform/tasks/t-1/")
    exec_resp = client.post("/api/v1/platform/tasks/t-1/execute/")

    assert list_resp.status_code == 400
    assert detail_resp.status_code == 400
    assert exec_resp.status_code == 400
    assert list_resp.json()["error"] == "X-Tenant-Id header is required"


def test_platform_runtime_dispatch_require_tenant_header():
    client = TestClient(app)
    resp = client.post("/api/v1/platform/runtime/dispatch-trigger/", json={"event_type": "message_received"})
    assert resp.status_code == 400
    assert resp.json()["error"] == "X-Tenant-Id header is required"


def test_platform_triggers_dispatch_proxy_to_runtime_with_tenant(monkeypatch):
    captured = {}

    async def fake_runtime_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 1, "runtime_mode": "local_engine"})

    monkeypatch.setattr("gateway.api.views._proxy_runtime_json", fake_runtime_proxy)

    client = TestClient(app)
    payload = {"event_type": "message_received", "message": "run now"}
    resp = client.post("/api/v1/platform/triggers/dispatch/", json=payload, headers={"X-Tenant-Id": "84"})

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert captured["method"] == "POST"
    assert captured["path"] == "/runtime/dispatch-trigger"
    assert captured["body"] == payload


def test_runtime_proxy_forwards_run_lineage_headers(monkeypatch):
    captured = {}

    class DummyResponse:
        status_code = 200
        content = b'{"ok": true}'
        headers = {}
        text = '{"ok": true}'

        @staticmethod
        def json():
            return {"ok": True}

    class DummyClient:
        async def request(self, method, url, params=None, json=None, headers=None):
            captured["method"] = method
            captured["url"] = url
            captured["params"] = params
            captured["body"] = json
            captured["headers"] = headers or {}
            return DummyResponse()

    class DummyGateway:
        def __init__(self):
            self.client = DummyClient()

        async def _refresh_runtime_config(self):
            return None

    monkeypatch.setattr("gateway.api.views._runtime_base_url", lambda: "http://runtime")
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: DummyGateway())

    client = TestClient(app)
    payload = {"event_type": "message_received", "message": "run now"}
    resp = client.post(
        "/api/v1/platform/triggers/dispatch/?from=test",
        json=payload,
        headers={
            "X-Tenant-Id": "1",
            "Authorization": "Bearer user-token",
            "X-Trace-Id": "trace-1",
            "X-Run-Id": "run-1",
            "X-Parent-Run-Id": "parent-1",
        },
    )

    assert resp.status_code == 200
    assert captured["method"] == "POST"
    assert captured["url"] == "http://runtime/runtime/dispatch-trigger"
    assert captured["headers"]["authorization"] == "Bearer user-token"
    assert captured["headers"]["x-trace-id"] == "trace-1"
    assert captured["headers"]["x-run-id"] == "run-1"
    assert captured["headers"]["x-parent-run-id"] == "parent-1"


def test_control_proxy_forwards_run_lineage_headers(monkeypatch):
    captured = {}

    class DummyResponse:
        status_code = 200
        content = b'{"ok": true}'
        headers = {}
        text = '{"ok": true}'

        @staticmethod
        def json():
            return {"ok": True}

    class DummyClient:
        async def request(self, method, url, params=None, json=None, headers=None):
            captured["method"] = method
            captured["url"] = url
            captured["params"] = params
            captured["body"] = json
            captured["headers"] = headers or {}
            return DummyResponse()

    class DummyGateway:
        def __init__(self):
            self.client = DummyClient()

        async def _refresh_runtime_config(self):
            return None

    async def fake_operator_id(request):
        return "operator-1"

    monkeypatch.setattr("gateway.api.views._control_base_url", lambda: "http://control")
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: DummyGateway())
    monkeypatch.setattr("gateway.api.views._resolve_operator_id", fake_operator_id)

    client = TestClient(app)
    resp = client.post(
        "/api/v1/platform/control/agents/spec/validate/?tenant_id=1&agent_id=2",
        json={},
        headers={
            "X-Tenant-Id": "1",
            "X-Trace-Id": "trace-2",
            "X-Run-Id": "run-2",
            "X-Parent-Run-Id": "parent-2",
        },
    )

    assert resp.status_code == 200
    assert captured["method"] == "POST"
    assert captured["url"] == "http://control/control/agents/spec/validate"
    assert captured["headers"]["x-operator-id"] == "operator-1"
    assert captured["headers"]["x-trace-id"] == "trace-2"
    assert captured["headers"]["x-run-id"] == "run-2"
    assert captured["headers"]["x-parent-run-id"] == "parent-2"


def test_platform_control_agent_spec_get_proxy(monkeypatch):
    captured = {}

    async def fake_control_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"agent_id": "12", "current_version": "v3"})

    monkeypatch.setattr("gateway.api.views._proxy_control_json", fake_control_proxy)

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/control/agents/spec/?tenant_id=1&agent_id=12",
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert resp.json()["current_version"] == "v3"
    assert captured["method"] == "GET"
    assert captured["path"] == "/control/agents/spec"
    assert captured["body"] is None


def test_platform_control_agent_spec_publish_proxy(monkeypatch):
    captured = {}

    async def fake_control_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"current_version": "v4", "lifecycle": "published"})

    monkeypatch.setattr("gateway.api.views._proxy_control_json", fake_control_proxy)

    client = TestClient(app)
    payload = {"target_version": "v4", "agent_id": "12"}
    resp = client.post(
        "/api/v1/platform/control/agents/spec/publish/?tenant_id=1&agent_id=12",
        json=payload,
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert resp.json()["lifecycle"] == "published"
    assert captured["method"] == "POST"
    assert captured["path"] == "/control/agents/spec/publish"
    assert captured["body"] == payload


def test_platform_control_audit_events_proxy(monkeypatch):
    captured = {}

    async def fake_infra_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"count": 1, "results": [{"action": "spec.published"}]})

    monkeypatch.setattr("gateway.api.views._proxy_infra_json", fake_infra_proxy)

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/control/audit/events/?tenant_id=1&agent_id=12&limit=10",
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert resp.json()["count"] == 1
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/infra/audit/logs"
    assert captured["body"] is None


def test_platform_control_audit_events_export_proxy(monkeypatch):
    captured = {}

    async def fake_infra_raw(request, method, path):
        captured["method"] = method
        captured["path"] = path
        return JSONResponse({"ok": True})

    monkeypatch.setattr("gateway.api.views._proxy_infra_raw", fake_infra_raw)

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/control/audit/events/export/?tenant_id=1&agent_id=12",
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/infra/audit/logs/export"


def test_platform_control_audit_export_job_create_proxy(monkeypatch):
    captured = {"post": {}}

    class DummyResp:
        status_code = 200
        content = b'{"job_id":"j-1","status":"pending"}'

        @staticmethod
        def json():
            return {"job_id": "j-1", "status": "pending"}

    class DummyClient:
        async def post(self, url, json=None, headers=None):
            captured["post"] = {"url": url, "json": json, "headers": headers or {}}
            return DummyResp()

    class DummyGateway:
        def __init__(self):
            self.client = DummyClient()

    async def fake_inject(request, headers, gw):
        del request, gw
        headers["x-user-id"] = "u-1"
        headers["x-tenant-id"] = "1"
        return headers

    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: DummyGateway())
    monkeypatch.setattr("gateway.api.views._inject_verified_identity", fake_inject)

    client = TestClient(app)
    payload = {"tenant_id": "1", "agent_id": "12"}
    resp = client.post(
        "/api/v1/platform/control/audit/export-jobs/",
        json=payload,
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert resp.json()["status"] == "pending"
    assert captured["post"]["url"].endswith("/api/infra/audit/export-jobs")
    assert captured["post"]["json"] == payload
    assert captured["post"]["headers"]["x-tenant-id"] == "1"


def test_platform_control_audit_export_job_download_proxy(monkeypatch):
    captured = {}

    async def fake_infra_raw(request, method, path):
        captured["method"] = method
        captured["path"] = path
        return JSONResponse({"ok": True})

    monkeypatch.setattr("gateway.api.views._proxy_infra_raw", fake_infra_raw)

    client = TestClient(app)
    resp = client.get(
        "/api/v1/platform/control/audit/export-jobs/j-1/download/",
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/infra/audit/export-jobs/j-1/download"


def test_platform_runtime_config_get_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"module": "scheduler", "config": {"rules": []}})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/runtime/scheduler/", headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["module"] == "scheduler"
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/runtime/scheduler/"
    assert captured["body"] is None


def test_platform_runtime_config_put_proxy(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        return JSONResponse({"module": "scheduler", "config": body or {}})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    payload = {"rules": [{"id": "1", "ruleName": "x"}]}
    resp = client.put("/api/v1/platform/runtime/scheduler/", json=payload, headers={"X-Tenant-Id": "1"})

    assert resp.status_code == 200
    assert resp.json()["config"] == payload
    assert captured["method"] == "PUT"
    assert captured["path"] == "/api/agentbuilder/runtime/scheduler/"
    assert captured["body"] == payload


def test_platform_runtime_config_get_proxy_pass_query(monkeypatch):
    captured = {}

    async def fake_proxy(request, method, path, body=None):
        captured["method"] = method
        captured["path"] = path
        captured["body"] = body
        captured["query"] = dict(request.query_params)
        return JSONResponse({"module": "scheduler", "config": {"rules": []}})

    monkeypatch.setattr("gateway.api.views._proxy_agentbuilder_json", fake_proxy)

    client = TestClient(app)
    resp = client.get("/api/v1/platform/runtime/scheduler/?tenant_id=901")

    assert resp.status_code == 200
    assert captured["method"] == "GET"
    assert captured["path"] == "/api/agentbuilder/runtime/scheduler/"
    assert captured["query"]["tenant_id"] == "901"


class _MockResp:
    def __init__(self, status_code: int, payload: dict):
        self.status_code = status_code
        self._payload = payload
        self.content = b"1"
        self.text = str(payload)

    def json(self):
        return self._payload


class _MockGatewayClient:
    def __init__(self):
        self.put_calls = []
        self.get_calls = []

    async def put(self, url, json=None, headers=None):
        self.put_calls.append({"url": url, "json": json, "headers": headers})
        return _MockResp(200, {"status": "ok"})

    async def get(self, url, headers=None):
        self.get_calls.append({"url": url, "headers": headers})
        if url.endswith("/api/config/gateway/"):
            return _MockResp(200, {
                "gateway_config": {
                    "runtime_http_fallback_enabled": False,
                    "runtime_base_url": "http://runtime:8011",
                }
            })
        if url.endswith("/runtime/health"):
            return _MockResp(200, {
                "status": "ok",
                "local_engine": "ok",
                "upstream_adapter": "disabled",
                "http_fallback_enabled": False,
                "http_fallback_source": "env_default",
            })
        return _MockResp(404, {"error": "not found"})


class _MockGateway:
    def __init__(self):
        self.client = _MockGatewayClient()
        self.refreshed = False

    async def _refresh_runtime_config(self):
        self.refreshed = True


class _MockConfigClient:
    agentbuilder_base_url = "http://agentbuilder:8030"

    def __init__(self):
        self._cfg = {
            "runtime_http_fallback_enabled": False,
            "runtime_base_url": "http://runtime:8011",
        }

    def update_gateway_config(self, patch):
        self._cfg.update(patch or {})
        return dict(self._cfg)


def test_platform_runtime_mode_switch_drill(monkeypatch):
    mock_gw = _MockGateway()
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: mock_gw)
    monkeypatch.setattr("gateway.api.views.get_config_client", lambda: _MockConfigClient())
    monkeypatch.setattr("gateway.api.views._runtime_base_url", lambda: "http://runtime:8011")

    client = TestClient(app)
    resp = client.post(
        "/api/v1/platform/runtime/mode/",
        json={"mode": "drill"},
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["mode"] == "drill"
    assert body["desired"] == {
        "runtime_http_fallback_enabled": False,
    }
    assert body["runtime_health"]["http_fallback_enabled"] is False
    assert body["runtime_health"]["upstream_adapter"] == "disabled"


def test_platform_runtime_mode_switch_prod(monkeypatch):
    mock_gw = _MockGateway()

    async def fake_get(url, headers=None):
        mock_gw.client.get_calls.append({"url": url, "headers": headers})
        if url.endswith("/api/config/gateway/"):
            return _MockResp(200, {
                "gateway_config": {
                    "runtime_http_fallback_enabled": False,
                    "runtime_base_url": "http://runtime:8011",
                }
            })
        if url.endswith("/runtime/health"):
            return _MockResp(200, {
                "status": "ok",
                "local_engine": "ok",
                "upstream_adapter": "disabled",
                "http_fallback_enabled": False,
                "http_fallback_source": "env_default",
            })
        return _MockResp(404, {"error": "not found"})

    mock_gw.client.get = fake_get
    monkeypatch.setattr("gateway.api.views.get_router_instance", lambda: mock_gw)
    monkeypatch.setattr("gateway.api.views.get_config_client", lambda: _MockConfigClient())
    monkeypatch.setattr("gateway.api.views._runtime_base_url", lambda: "http://runtime:8011")

    client = TestClient(app)
    resp = client.post(
        "/api/v1/platform/runtime/mode/",
        json={"mode": "prod"},
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["mode"] == "prod"
    assert body["desired"] == {
        "runtime_http_fallback_enabled": False,
    }
    assert body["runtime_health"]["http_fallback_enabled"] is False


def test_platform_runtime_mode_switch_invalid_mode(monkeypatch):
    client = TestClient(app)
    resp = client.post(
        "/api/v1/platform/runtime/mode/",
        json={"mode": "invalid"},
        headers={"X-Tenant-Id": "1"},
    )

    assert resp.status_code == 400
    assert resp.json()["error"] == "mode must be drill or prod"
