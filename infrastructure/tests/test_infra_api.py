from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app


INTERNAL_HEADERS = {"X-Internal-Token": "dev-internal-token"}


def test_health():
    client = TestClient(app)
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["service"] == "infrastructure"


def test_auth_verify_success():
    client = TestClient(app)
    resp = client.post(
        "/internal/auth/verify",
        headers={"Authorization": "Bearer user-1-alice", **INTERNAL_HEADERS},
    )
    assert resp.status_code == 200
    assert resp.json()["tenant_id"] == "1"
    assert resp.json()["user_id"] == "alice"


def test_auth_verify_rejects_dev_backdoor_token():
    client = TestClient(app)
    resp = client.post(
        "/internal/auth/verify",
        headers={"Authorization": "Bearer dev-user-token", **INTERNAL_HEADERS},
    )
    assert resp.status_code == 401


def test_audit_write_and_query():
    client = TestClient(app)
    write = client.post(
        "/internal/audit/log",
        json={
            "tenant_id": "1",
            "actor": "alice",
            "action": "agent.publish",
            "source": "gateway",
            "details": {"agent_id": "a1"},
        },
        headers=INTERNAL_HEADERS,
    )
    assert write.status_code == 200

    read = client.get(
        "/internal/audit/logs",
        params={"tenant_id": "1", "action": "agent.publish"},
        headers=INTERNAL_HEADERS,
    )
    assert read.status_code == 200
    assert read.json()["count"] >= 1
