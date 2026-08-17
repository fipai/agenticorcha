from __future__ import annotations
"""Tests for Spec Lifecycle API."""
import pytest
from fastapi.testclient import TestClient
from gateway.api import spec as spec_module


@pytest.fixture(autouse=True)
def reset_spec_store():
    """Reset in-memory spec stores before each test."""
    spec_module._draft_store.clear()
    spec_module._published_store.clear()
    spec_module._version_counter.clear()
    yield
    spec_module._draft_store.clear()
    spec_module._published_store.clear()
    spec_module._version_counter.clear()


@pytest.fixture
def client():
    from gateway.main import app
    return TestClient(app)


class TestSpecDraft:
    def test_save_draft(self, client):
        """POST /spec/draft saves a draft."""
        resp = client.post(
            "/api/v1/platform/agents/spec/draft",
            json={
                "agent_id": "agent_test_001",
                "spec": {"name": "TestAgent", "description": "A test agent"},
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["agent_id"] == "agent_test_001"
        assert data["status"] == "draft"
        assert data["spec"]["name"] == "TestAgent"

    def test_get_draft(self, client):
        """GET /spec/draft returns saved draft."""
        # First save
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={
                "agent_id": "agent_test_002",
                "spec": {"name": "TestAgent2", "description": "Another test"},
            },
            headers={"x-tenant-id": "1"},
        )
        # Then retrieve
        resp = client.get(
            "/api/v1/platform/agents/spec/draft",
            params={"agent_id": "agent_test_002"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["spec"]["name"] == "TestAgent2"

    def test_get_draft_not_found(self, client):
        """GET /spec/draft returns 404 for unknown agent."""
        resp = client.get(
            "/api/v1/platform/agents/spec/draft",
            params={"agent_id": "nonexistent_agent"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 404


class TestSpecValidate:
    def test_validate_success(self, client):
        """POST /spec/validate passes valid spec."""
        resp = client.post(
            "/api/v1/platform/agents/spec/validate",
            json={
                "agent_id": "agent_test_003",
                "spec": {"name": "ValidAgent", "description": "Valid description"},
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["validated"] is True
        assert data["status"] == "validated"
        assert data["errors"] == []

    def test_validate_missing_name(self, client):
        """POST /spec/validate fails when name is missing."""
        resp = client.post(
            "/api/v1/platform/agents/spec/validate",
            json={
                "agent_id": "agent_test_004",
                "spec": {"description": "No name provided"},
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["validated"] is False
        assert len(data["errors"]) > 0

    def test_validate_missing_description(self, client):
        """POST /spec/validate fails when description is missing."""
        resp = client.post(
            "/api/v1/platform/agents/spec/validate",
            json={
                "agent_id": "agent_test_005",
                "spec": {"name": "ValidName"},
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["validated"] is False

    def test_validate_name_too_long(self, client):
        """POST /spec/validate fails when name exceeds 200 chars."""
        resp = client.post(
            "/api/v1/platform/agents/spec/validate",
            json={
                "agent_id": "agent_test_006",
                "spec": {"name": "A" * 201, "description": "Too long"},
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["validated"] is False


class TestSpecPublish:
    def test_publish_requires_validation(self, client):
        """POST /spec/publish requires prior validation."""
        resp = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={
                "agent_id": "agent_test_007",
                "spec": {"name": "PublishTest", "description": "Should fail"},
            },
        )
        assert resp.status_code == 400
        assert "validated" in resp.json()["detail"].lower()

    def test_publish_after_validation(self, client):
        """POST /spec/publish succeeds after validation."""
        # Validate first
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={
                "agent_id": "agent_test_008",
                "spec": {"name": "WillPublish", "description": "Good to go"},
            },
        )
        # Then publish
        resp = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={
                "agent_id": "agent_test_008",
                "spec": {"name": "WillPublish", "description": "Good to go"},
                "changelog": "Initial publish",
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["status"] == "published"
        assert data["version"].startswith("v")
        assert "published_at" in data

    def test_publish_after_draft_then_validate(self, client):
        """POST /spec/publish works when draft is saved then validated."""
        agent_id = "agent_pub_draft_validate"
        # Save draft first
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={"agent_id": agent_id, "spec": {"name": "DraftThenValidate", "description": "test"}},
        )
        # Then validate
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "DraftThenValidate", "description": "test"}},
        )
        # Publish
        resp = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "DraftThenValidate", "description": "test"}},
        )
        assert resp.status_code == 200
        assert resp.json()["status"] == "published"

    def test_publish_multiple_versions(self, client):
        """Publishing increments version counter."""
        agent_id = "agent_test_009"
        # Validate and publish v1
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "MultiVersion", "description": "v1"}},
        )
        resp1 = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "MultiVersion", "description": "v1"}},
        )
        v1 = resp1.json()["version"]

        # Save new draft and re-validate for v2
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={"agent_id": agent_id, "spec": {"name": "MultiVersion", "description": "v2"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "MultiVersion", "description": "v2"}},
        )
        resp2 = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "MultiVersion", "description": "v2"}},
        )
        v2 = resp2.json()["version"]

        assert v1 != v2
        # Version counter should have incremented
        v1_num = int(v1.lstrip("v").split(".")[0])
        v2_num = int(v2.lstrip("v").split(".")[0])
        assert v2_num > v1_num


class TestSpecRollback:
    def test_rollback_not_found(self, client):
        """POST /spec/rollback returns 404 when no published versions."""
        resp = client.post(
            "/api/v1/platform/agents/spec/rollback",
            json={
                "agent_id": "agent_with_no_publish",
                "target_version": "v1.0.0",
            },
        )
        assert resp.status_code == 404

    def test_rollback_version_not_found(self, client):
        """POST /spec/rollback returns 404 for unknown version."""
        agent_id = "agent_rollback_test"
        # Publish something first
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "RollbackTest", "description": "test"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "RollbackTest", "description": "test"}},
        )

        resp = client.post(
            "/api/v1/platform/agents/spec/rollback",
            json={
                "agent_id": agent_id,
                "target_version": "nonexistent_version",
            },
        )
        assert resp.status_code == 404

    def test_rollback_success(self, client):
        """POST /spec/rollback reverts to previous version."""
        agent_id = "agent_rollback_ok"

        # Publish v1
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "RollbackOK", "description": "v1"}},
        )
        r1 = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "RollbackOK", "description": "v1"}},
        )
        v1 = r1.json()["version"]

        # Save draft and re-validate for v2
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={"agent_id": agent_id, "spec": {"name": "RollbackOK", "description": "v2"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "RollbackOK", "description": "v2"}},
        )
        # Publish v2
        client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "RollbackOK", "description": "v2"}},
        )

        # Rollback to v1
        resp = client.post(
            "/api/v1/platform/agents/spec/rollback",
            json={
                "agent_id": agent_id,
                "target_version": v1,
                "reason": "Reverting to stable version",
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["rolled_back_to"] == v1
        assert data["status"] == "published"


class TestSpecHistory:
    def test_get_history_empty(self, client):
        """GET /spec/history returns empty for agent with no publishes."""
        resp = client.get(
            "/api/v1/platform/agents/spec/history",
            params={"agent_id": "agent_no_history"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["history"] == []
        assert data["total"] == 0

    def test_get_history_after_publish(self, client):
        """GET /spec/history returns published versions."""
        agent_id = "agent_history_test"
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={"agent_id": agent_id, "spec": {"name": "HistoryTest", "description": "test"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "HistoryTest", "description": "test"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "HistoryTest", "description": "test"}},
        )

        resp = client.get(
            "/api/v1/platform/agents/spec/history",
            params={"agent_id": agent_id},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert len(data["history"]) >= 1
        assert data["history"][0]["status"] == "published"


class TestSpecCurrent:
    def test_get_current_not_found(self, client):
        """GET /spec/current returns 404 for unknown agent."""
        resp = client.get(
            "/api/v1/platform/agents/spec/current",
            params={"agent_id": "nonexistent"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 404

    def test_get_current_after_publish(self, client):
        """GET /spec/current returns current published version."""
        agent_id = "agent_current_test"
        client.post(
            "/api/v1/platform/agents/spec/draft",
            json={"agent_id": agent_id, "spec": {"name": "CurrentTest", "description": "test"}},
        )
        client.post(
            "/api/v1/platform/agents/spec/validate",
            json={"agent_id": agent_id, "spec": {"name": "CurrentTest", "description": "test"}},
        )
        publish_resp = client.post(
            "/api/v1/platform/agents/spec/publish",
            json={"agent_id": agent_id, "spec": {"name": "CurrentTest", "description": "test"}},
        )
        expected_version = publish_resp.json()["version"]

        resp = client.get(
            "/api/v1/platform/agents/spec/current",
            params={"agent_id": agent_id},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["version"] == expected_version
        assert data["status"] == "published"
