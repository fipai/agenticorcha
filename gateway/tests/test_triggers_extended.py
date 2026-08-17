"""
Tests for Trigger invoke and Webhook APIs.
"""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    """Create test client."""
    from gateway.main import app
    return TestClient(app)


class TestTriggerInvokeAPI:
    """Tests for POST /api/v1/platform/triggers/{trigger_id}/invoke"""

    def test_invoke_trigger_basic(self, client):
        """Test basic trigger invoke."""
        response = client.post(
            "/api/v1/platform/triggers/trigger_001/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        assert response.status_code == 200
        data = response.json()
        assert "trigger_id" in data
        assert "run_id" in data
        assert "status" in data
        assert "invoked_at" in data
        assert "message" in data
        assert data["trigger_id"] == "trigger_001"

    def test_invoke_trigger_with_payload(self, client):
        """Test trigger invoke with custom payload."""
        payload = {"action": "test", "data": {"key": "value"}}
        response = client.post(
            "/api/v1/platform/triggers/trigger_002/invoke",
            headers={"x-tenant-id": "1"},
            json={"payload": payload, "operator_id": "user_123"}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["trigger_id"] == "trigger_002"

    def test_invoke_trigger_with_run_id(self, client):
        """Test trigger invoke with provided run_id."""
        response = client.post(
            "/api/v1/platform/triggers/trigger_003/invoke",
            headers={"x-tenant-id": "1"},
            json={"run_id": "custom_run_id"}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["run_id"] == "custom_run_id"


class TestWebhookCallbackAPI:
    """Tests for POST /api/v1/platform/triggers/webhook/{trigger_id}"""

    def test_webhook_callback_basic(self, client):
        """Test basic webhook callback."""
        response = client.post(
            "/api/v1/platform/triggers/webhook/trigger_web_001",
            headers={
                "x-tenant-id": "1",
                "Content-Type": "application/json"
            },
            json={"event": "push", "data": {"ref": "refs/heads/main"}}
        )
        assert response.status_code == 200
        data = response.json()
        assert "trigger_id" in data
        assert "received_at" in data
        assert "status" in data
        assert "message" in data
        assert data["trigger_id"] == "trigger_web_001"

    def test_webhook_callback_no_signature(self, client):
        """Test webhook callback without signature (should succeed if no secret configured)."""
        response = client.post(
            "/api/v1/platform/triggers/webhook/trigger_web_002",
            headers={
                "x-tenant-id": "1",
                "Content-Type": "application/json"
            },
            json={"event": "pull_request", "data": {}}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["status"] in ("processed", "received", "failed")

    def test_webhook_callback_with_github_event(self, client):
        """Test webhook callback with GitHub-style event header."""
        response = client.post(
            "/api/v1/platform/triggers/webhook/trigger_web_003",
            headers={
                "x-tenant-id": "1",
                "x-github-event": "issues",
                "Content-Type": "application/json"
            },
            json={"action": "opened", "issue": {"id": 123}}
        )
        assert response.status_code == 200


class TestTriggerRunsAPI:
    """Tests for GET /api/v1/platform/triggers/{trigger_id}/runs"""

    def test_list_trigger_runs(self, client):
        """Test listing trigger runs."""
        response = client.get(
            "/api/v1/platform/triggers/trigger_list_001/runs",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        assert "trigger_id" in data
        assert "runs" in data
        assert "total" in data
        assert data["trigger_id"] == "trigger_list_001"

    def test_list_trigger_runs_with_pagination(self, client):
        """Test listing trigger runs with pagination."""
        response = client.get(
            "/api/v1/platform/triggers/trigger_list_002/runs?limit=5&offset=0",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        assert len(data["runs"]) <= 5

    def test_get_trigger_run_not_found(self, client):
        """Test getting non-existent trigger run."""
        response = client.get(
            "/api/v1/platform/triggers/nonexistent_trigger/runs/run_nonexistent",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 404
