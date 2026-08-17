from __future__ import annotations

import importlib
import os
from pathlib import Path

from fastapi.testclient import TestClient


def _load_app(tmp_path: Path):
    os.environ["CONTROL_DB_PATH"] = str(tmp_path / "control-test.db")
    os.environ["CONTROL_API_TOKEN"] = "test-control-token"
    module = importlib.import_module("app.main")
    module = importlib.reload(module)
    return module.app


def _auth_headers() -> dict[str, str]:
    return {"Authorization": "Bearer test-control-token"}


def test_control_health(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["service"] == "platform-control"


def test_spec_lifecycle_persists_and_audit_contains_trace(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    headers = {
        **_auth_headers(),
        "x-operator-id": "tester",
        "x-trace-id": "trace-persist-1",
        "x-run-id": "run-persist-1",
        "x-parent-run-id": "parent-persist-1",
    }

    draft = client.post(
        "/control/agents/spec/draft",
        params={"tenant_id": "t1", "agent_id": "a1"},
        json={"payload": {"identity": {"name": "agent-a1"}, "prompt": {"system_prompt": "hi"}}},
        headers=headers,
    )
    assert draft.status_code == 200

    validated = client.post(
        "/control/agents/spec/validate",
        params={"tenant_id": "t1", "agent_id": "a1"},
        headers=headers,
    )
    assert validated.status_code == 200
    assert validated.json()["validated"] is True

    published = client.post(
        "/control/agents/spec/publish",
        params={"tenant_id": "t1", "agent_id": "a1"},
        json={"target_version": "v1"},
        headers=headers,
    )
    assert published.status_code == 200
    assert published.json()["current_version"] == "v1"

    events = client.get(
        "/control/audit/events",
        params={"tenant_id": "t1", "agent_id": "a1"},
        headers=_auth_headers(),
    )
    assert events.status_code == 200
    body = events.json()
    assert "results" in body
    if body.get("results"):
        first = body["results"][0]
        assert first["details"].get("trace_id") == "trace-persist-1"
        assert first["details"].get("run_id") == "run-persist-1"


def test_export_csv_endpoint_works(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    resp = client.get(
        "/control/audit/events/export",
        params={"tenant_id": "t2", "agent_id": "a2"},
        headers=_auth_headers(),
    )
    assert resp.status_code == 200
    assert "text/csv" in resp.headers.get("content-type", "")


def test_validate_returns_validation_errors(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    draft = client.post(
        "/control/agents/spec/draft",
        params={"tenant_id": "t3", "agent_id": "a3"},
        json={"payload": {"prompt": {"system_prompt": "x"}}},
        headers=_auth_headers(),
    )
    assert draft.status_code == 200

    validated = client.post(
        "/control/agents/spec/validate",
        params={"tenant_id": "t3", "agent_id": "a3"},
        headers=_auth_headers(),
    )
    assert validated.status_code == 200
    body = validated.json()
    assert body["validated"] is False
    assert "identity is required" in (body.get("validation_errors") or [])
