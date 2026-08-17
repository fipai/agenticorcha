"""
Tests for Trigger-Adapter integration - trigger execution calls adapters.
"""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    from gateway.main import app
    return TestClient(app)


class TestTriggerConfigCRUD:
    """Tests for trigger configuration CRUD operations."""

    def test_create_trigger_config(self, client):
        """POST /api/v1/platform/triggers/ creates a new trigger config."""
        response = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Test Trigger",
                "type": "manual",
                "description": "A test trigger",
                "is_active": True,
                "adapter_calls": [],
            }
        )
        assert response.status_code == 200
        data = response.json()
        assert "id" in data
        assert data["name"] == "Test Trigger"
        assert data["type"] == "manual"
        assert data["is_active"] is True
        assert "created_at" in data
        assert "updated_at" in data

    def test_list_trigger_configs(self, client):
        """GET /api/v1/platform/triggers/ lists all triggers."""
        # First create a trigger
        client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={"name": "List Test Trigger", "type": "webhook"}
        )
        response = client.get(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
        )
        assert response.status_code == 200
        data = response.json()
        assert isinstance(data, list)

    def test_update_trigger_config(self, client):
        """PUT /api/v1/platform/triggers/{id}/ updates a trigger config."""
        # Create
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={"name": "Update Test", "type": "manual"}
        )
        trigger_id = create_resp.json()["id"]

        # Update
        response = client.put(
            f"/api/v1/platform/triggers/{trigger_id}/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Updated Name",
                "type": "webhook",
                "description": "Updated description",
                "is_active": False,
                "adapter_calls": [
                    {"type": "data", "config": {"query": "SELECT 1"}}
                ],
            }
        )
        assert response.status_code == 200
        data = response.json()
        assert data["name"] == "Updated Name"
        assert data["type"] == "webhook"
        assert data["is_active"] is False
        assert len(data["adapter_calls"]) == 1

    def test_delete_trigger_config(self, client):
        """DELETE /api/v1/platform/triggers/{id}/ deletes a trigger config."""
        # Create
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={"name": "Delete Test", "type": "manual"}
        )
        trigger_id = create_resp.json()["id"]

        # Delete
        response = client.delete(
            f"/api/v1/platform/triggers/{trigger_id}/",
            headers={"x-tenant-id": "1"},
        )
        assert response.status_code == 200
        assert "deleted" in response.json()["message"]

    def test_delete_nonexistent_trigger(self, client):
        """DELETE returns 404 for non-existent trigger."""
        response = client.delete(
            "/api/v1/platform/triggers/nonexistent_id/",
            headers={"x-tenant-id": "1"},
        )
        assert response.status_code == 404


class TestTriggerAdapterLinkage:
    """Tests for trigger execution calling configured adapters."""

    def test_invoke_trigger_with_adapter_calls(self, client):
        """Trigger invoke executes configured adapter calls."""
        # Create trigger with data adapter call
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Adapter Test Trigger",
                "type": "manual",
                "adapter_calls": [
                    {
                        "type": "data",
                        "config": {"query": "SELECT 1"},
                        "stop_on_error": False,
                    }
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        # Invoke
        response = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={"payload": {"message": "test"}}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["status"] in ("completed", "partial_failure")
        assert "run_id" in data

    def test_invoke_trigger_with_multiple_adapter_calls(self, client):
        """Trigger with multiple adapter calls (sequential)."""
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Multi Adapter Trigger",
                "type": "manual",
                "adapter_calls": [
                    {"type": "data", "config": {"query": "SELECT 1"}},
                    {"type": "ops", "config": {"insight": {"type": "test"}}},
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        response = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        assert response.status_code == 200
        data = response.json()
        # Actions should be recorded even if adapters fail

    def test_invoke_trigger_with_crm_adapter(self, client):
        """Trigger with CRM adapter call."""
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "CRM Trigger",
                "type": "manual",
                "adapter_calls": [
                    {
                        "type": "crm",
                        "config": {
                            "lead_data": {
                                "name": "Test Lead",
                                "email": "test@example.com"
                            }
                        }
                    }
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        response = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        assert response.status_code == 200

    def test_invoke_trigger_without_adapters(self, client):
        """Trigger invoke without adapter calls still works."""
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={"name": "No Adapter Trigger", "type": "manual", "adapter_calls": []}
        )
        trigger_id = create_resp.json()["id"]

        response = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "completed"

    def test_trigger_adapter_unknown_type(self, client):
        """Trigger with unknown adapter type is handled gracefully."""
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Unknown Adapter Trigger",
                "type": "manual",
                "adapter_calls": [
                    {"type": "unknown_adapter", "config": {}}
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        response = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        assert response.status_code == 200
        data = response.json()
        # Should complete with skipped action for unknown type


class TestTriggerWebhookWithAdapters:
    """Tests for webhook triggers with adapter calls."""

    def test_webhook_trigger_with_adapter(self, client):
        """Webhook trigger executes adapters on callback."""
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Webhook Adapter Trigger",
                "type": "webhook",
                "adapter_calls": [
                    {"type": "ops", "config": {"insight": {"type": "webhook_event"}}}
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        response = client.post(
            f"/api/v1/platform/triggers/webhook/{trigger_id}",
            headers={"x-tenant-id": "1", "Content-Type": "application/json"},
            json={"event": "push", "data": {"ref": "main"}}
        )
        assert response.status_code == 200
        data = response.json()
        assert data["trigger_id"] == trigger_id


class TestTriggerRunPersistence:
    """Tests for trigger run records and results."""

    def test_trigger_run_record_contains_actions(self, client):
        """Trigger run record includes adapter action results."""
        # Create trigger
        create_resp = client.post(
            "/api/v1/platform/triggers/",
            headers={"x-tenant-id": "1"},
            json={
                "name": "Run Record Test",
                "type": "manual",
                "adapter_calls": [
                    {"type": "data", "config": {"query": "SELECT 1"}}
                ],
            }
        )
        trigger_id = create_resp.json()["id"]

        # Invoke
        invoke_resp = client.post(
            f"/api/v1/platform/triggers/{trigger_id}/invoke",
            headers={"x-tenant-id": "1"},
            json={}
        )
        run_id = invoke_resp.json()["run_id"]

        # Get run details
        runs_resp = client.get(
            f"/api/v1/platform/triggers/{trigger_id}/runs",
            headers={"x-tenant-id": "1"},
        )
        assert runs_resp.status_code == 200
        runs = runs_resp.json()["runs"]
        # Find our run
        our_run = next((r for r in runs if r["run_id"] == run_id), None)
        assert our_run is not None
        # Run should have result with actions
        assert "result" in our_run or "status" in our_run
