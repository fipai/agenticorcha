from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app


class DummyEngine:
    ready = True
    error = None

    def __init__(self):
        self.last_execute_context = None

    def execute(self, *, tenant_id, message, user_id=None, session_id=None, channel_hint=None, context=None):
        self.last_execute_context = context or {}
        return {
            "content": "ok",
            "channel": channel_hint or "single_agent",
            "metadata": {"engine": "dummy"},
            "error": None,
        }

    def dispatch_trigger(self, *, tenant_id, trigger_id=None, event_type=None, message=None, channel=None):
        return {"count": 1, "results": [{"task_id": "t-1"}]}

    def list_tasks(self, *, tenant_id, ordering=None, status=None, task_type=None):
        return {"count": 1, "results": [{"task_id": "t-1", "status": "pending"}]}

    def get_task_detail(self, *, tenant_id, task_id):
        return {"task_id": task_id, "status": "pending"}

    def execute_task(self, *, tenant_id, task_id):
        return {"task_id": task_id, "status": "pending"}



def test_runtime_execute_injects_lineage(monkeypatch):
    dummy = DummyEngine()
    monkeypatch.setattr("app.main.get_local_execution_engine", lambda: dummy)

    client = TestClient(app)
    resp = client.post(
        "/runtime/execute",
        json={"tenant_id": "1", "message": "hello", "channel_hint": "single_agent", "context": {}},
        headers={
            "x-trace-id": "trace-r-1",
            "x-run-id": "run-r-1",
            "x-parent-run-id": "parent-r-1",
        },
    )

    assert resp.status_code == 200
    assert dummy.last_execute_context["trace_id"] == "trace-r-1"
    assert dummy.last_execute_context["run_id"] == "run-r-1"
    assert dummy.last_execute_context["parent_run_id"] == "parent-r-1"


def test_runtime_tasks_list_local_engine(monkeypatch):
    dummy = DummyEngine()
    monkeypatch.setattr("app.main.get_local_execution_engine", lambda: dummy)

    client = TestClient(app)
    resp = client.get("/runtime/tasks", params={"tenant_id": "1"})

    assert resp.status_code == 200
    data = resp.json()
    assert data["runtime_mode"] == "local_engine"
    assert data["count"] == 1


def test_runtime_dispatch_trigger_local_engine(monkeypatch):
    dummy = DummyEngine()
    monkeypatch.setattr("app.main.get_local_execution_engine", lambda: dummy)

    client = TestClient(app)
    resp = client.post(
        "/runtime/dispatch-trigger",
        json={"tenant_id": "1", "agent_id": "99", "event_type": "message_received", "message": "run"},
    )

    assert resp.status_code == 200
    assert resp.json()["runtime_mode"] == "local_engine"
    assert resp.json()["count"] == 1
    assert resp.json()["agent_id"] == "99"


def test_runtime_uses_lifespan_instead_of_on_startup_handlers():
    assert len(app.router.on_startup) == 0
