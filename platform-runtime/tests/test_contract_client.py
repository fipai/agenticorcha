from __future__ import annotations

import httpx

from app.client import RuntimeContractClient


class DummyResponse:
    def __init__(self, status_code: int = 200, payload: dict | None = None):
        self.status_code = status_code
        self._payload = payload if payload is not None else {}
        self.request = httpx.Request("GET", "http://example.test")

    def raise_for_status(self) -> None:
        if self.status_code >= 400:
            raise httpx.HTTPStatusError("bad status", request=self.request, response=self)

    def json(self) -> dict:
        return self._payload


def test_runtime_contract_client_uses_platform_routes(monkeypatch):
    calls: list[tuple[str, str]] = []

    def fake_post(self, url, **kwargs):  # noqa: ANN001
        calls.append(("POST", url))
        return DummyResponse(payload={"ok": True})

    def fake_get(self, url, **kwargs):  # noqa: ANN001
        calls.append(("GET", url))
        return DummyResponse(payload={"ok": True})

    monkeypatch.setattr(httpx.Client, "post", fake_post, raising=True)
    monkeypatch.setattr(httpx.Client, "get", fake_get, raising=True)

    client = RuntimeContractClient("http://localhost:8000")
    client.execute_chat(tenant_id="t1", payload={"message": "hi"})
    client.dispatch_trigger(tenant_id="t1", payload={"event_type": "message_received"})
    client.list_tasks(tenant_id="t1")
    client.get_task_detail(tenant_id="t1", task_id="abc")
    client.execute_task(tenant_id="t1", task_id="abc")
    client.health_check()

    assert ("POST", "http://localhost:8000/api/v1/platform/runtime/execute/") in calls
    assert ("POST", "http://localhost:8000/api/v1/platform/triggers/dispatch/") in calls
    assert ("GET", "http://localhost:8000/api/v1/platform/tasks/") in calls
    assert ("GET", "http://localhost:8000/api/v1/platform/tasks/abc/") in calls
    assert ("POST", "http://localhost:8000/api/v1/platform/tasks/abc/execute/") in calls
    assert ("GET", "http://localhost:8000/api/v1/platform/runtime/health/") in calls


def test_runtime_contract_client_keeps_existing_api_v1_base(monkeypatch):
    calls: list[str] = []

    def fake_get(self, url, **kwargs):  # noqa: ANN001
        calls.append(url)
        return DummyResponse(payload={"ok": True})

    monkeypatch.setattr(httpx.Client, "get", fake_get, raising=True)

    client = RuntimeContractClient("http://localhost:8000/api/v1")
    client.list_tasks(tenant_id="t1")
    assert "http://localhost:8000/api/v1/platform/tasks/" in calls


def test_runtime_contract_client_execute_chat_passes_payload_and_tenant_header(monkeypatch):
    captured: dict = {}

    def fake_post(self, url, **kwargs):  # noqa: ANN001
        captured["url"] = url
        captured["json"] = kwargs.get("json")
        captured["headers"] = kwargs.get("headers")
        return DummyResponse(payload={"ok": True})

    monkeypatch.setattr(httpx.Client, "post", fake_post, raising=True)

    client = RuntimeContractClient("http://localhost:8000")
    payload = {"message": "hello", "context": {"trace_id": "t-123"}}
    client.execute_chat(tenant_id="tenant-a", payload=payload, lineage_headers={"x-trace-id": "t-123"})

    assert captured["url"] == "http://localhost:8000/api/v1/platform/runtime/execute/"
    assert captured["json"] == payload
    assert captured["headers"]["X-Tenant-Id"] == "tenant-a"
    assert captured["headers"]["x-trace-id"] == "t-123"
