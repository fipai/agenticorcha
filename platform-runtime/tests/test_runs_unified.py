from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app
from app.runs_store import get_runs_store


class DummyEngine:
    ready = True
    error = None

    def execute(self, *, tenant_id, message, user_id=None, session_id=None, channel_hint=None, context=None):
        return {"content": "chat ok", "channel": "single_agent", "metadata": {"engine": "dummy"}, "error": None}

    def dispatch_trigger(self, *, tenant_id, trigger_id=None, event_type=None, message=None, channel=None):
        return {"count": 1, "results": [{"task_id": "t-1"}]}

    def list_tasks(self, *, tenant_id, ordering=None, status=None, task_type=None):
        return {"count": 0, "results": []}

    def get_task_detail(self, *, tenant_id, task_id):
        return {"task_id": task_id}

    def execute_task(self, *, tenant_id, task_id):
        return {"task_id": task_id, "status": "pending"}


def test_unified_runs_store_chat_and_trigger(monkeypatch):
    monkeypatch.setattr("app.main.get_local_execution_engine", lambda: DummyEngine())
    store = get_runs_store()
    store.reset_for_test()

    client = TestClient(app)

    chat = client.post(
        "/runtime/execute",
        json={"tenant_id": "1", "message": "hello", "channel_hint": "single_agent", "agent_id": "42"},
    )
    assert chat.status_code == 200
    chat_run_id = chat.json()["metadata"]["run_id"]
    assert chat.json()["metadata"]["agent_id"] == "42"

    trig = client.post(
        "/runtime/dispatch-trigger",
        json={"tenant_id": "1", "event_type": "event", "message": "go", "agent_id": "42"},
    )
    assert trig.status_code == 200
    trig_run_id = trig.json()["run_id"]
    assert trig.json()["agent_id"] == "42"

    runs = client.get("/runtime/runs", params={"tenant_id": "1"})
    assert runs.status_code == 200
    payload = runs.json()
    assert payload["count"] >= 2
    assert payload["page"] == 1
    assert payload["page_size"] == 20
    types = {r["run_type"] for r in payload["results"]}
    assert "chat" in types
    assert "trigger" in types

    agent_runs = client.get("/runtime/runs", params={"tenant_id": "1", "run_type": "chat", "agent_id": "42"})
    assert agent_runs.status_code == 200
    assert agent_runs.json()["count"] >= 1
    assert all(str(item.get("metadata", {}).get("agent_id")) == "42" for item in agent_runs.json()["results"])

    chat_detail = client.get(f"/runtime/runs/{chat_run_id}", params={"tenant_id": "1"})
    assert chat_detail.status_code == 200
    assert isinstance(chat_detail.json()["run_steps"], list)
    assert str(chat_detail.json()["run"].get("agent_id")) == "42"

    trig_detail = client.get(f"/runtime/runs/{trig_run_id}", params={"tenant_id": "1"})
    assert trig_detail.status_code == 200
    assert isinstance(trig_detail.json()["run_steps"], list)
    assert str(trig_detail.json()["run"].get("agent_id")) == "42"
    assert str(trig_detail.json()["run"]["metadata"].get("agent_id")) == "42"

    trigger_runs = client.get("/runtime/runs", params={"tenant_id": "1", "run_type": "trigger", "agent_id": "42"})
    assert trigger_runs.status_code == 200
    assert trigger_runs.json()["count"] >= 1

    # pagination mode
    paged = client.get("/runtime/runs", params={"tenant_id": "1", "page": 1, "page_size": 1})
    assert paged.status_code == 200
    assert paged.json()["page"] == 1
    assert paged.json()["page_size"] == 1
    assert len(paged.json()["results"]) == 1
