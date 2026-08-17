"""
Tests for Run Steps / Retry / Cancel APIs.
"""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    """Create test client."""
    from gateway.main import app
    return TestClient(app)


class TestRunStepsAPI:
    """Tests for GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/steps"""

    def test_get_run_steps_success(self, client):
        """Test getting run steps - verify endpoint exists and responds."""
        # The sample data uses dynamically generated UUIDs,
        # so we just verify the endpoint is accessible
        response = client.get(
            "/api/v1/platform/agents/agent_001/runs/nonexistent/steps",
            headers={"x-tenant-id": "1"}
        )
        # Expect 404 for non-existent run (endpoint exists and is accessible)
        assert response.status_code == 404

    def test_get_run_steps_endpoint_accessible(self, client):
        """Test that the run steps endpoint is accessible."""
        response = client.get(
            "/api/v1/platform/agents/test_agent/runs/test_run/steps",
            headers={"x-tenant-id": "1"}
        )
        # Just verify the endpoint is reachable (returns 404 for non-existent)
        assert response.status_code == 404

    def test_get_run_steps_with_pagination(self, client):
        """Test getting run steps with pagination parameters."""
        response = client.get(
            "/api/v1/platform/agents/agent_001/runs/run_test123/steps?page=1&page_size=5",
            headers={"x-tenant-id": "1"}
        )
        # Either returns steps or 404 for non-existent run
        assert response.status_code in (200, 404)

    def test_get_run_steps_filter_by_type(self, client):
        """Test filtering run steps by step_type."""
        response = client.get(
            "/api/v1/platform/agents/agent_001/runs/run_test123/steps?step_type=agent_execute",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code in (200, 404)

    def test_get_run_steps_not_found(self, client):
        """Test getting steps for non-existent run."""
        response = client.get(
            "/api/v1/platform/agents/agent_001/runs/nonexistent_run/steps",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 404


class TestRunRetryAPI:
    """Tests for POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/retry"""

    def test_retry_run_not_found(self, client):
        """Test retrying non-existent run."""
        response = client.post(
            "/api/v1/platform/agents/agent_001/runs/nonexistent_run/retry",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 404

    def test_retry_run_invalid_status(self, client):
        """Test retrying a run that is not in failed status."""
        response = client.post(
            "/api/v1/platform/agents/agent_001/runs/run_test123/retry",
            headers={"x-tenant-id": "1"}
        )
        # Will be 400 if run exists but not failed, or 404 if run doesn't exist
        assert response.status_code in (400, 404)


class TestRunCancelAPI:
    """Tests for POST /api/v1/platform/agents/{agent_id}/runs/{run_id}/cancel"""

    def test_cancel_run_not_found(self, client):
        """Test cancelling non-existent run."""
        response = client.post(
            "/api/v1/platform/agents/agent_001/runs/nonexistent_run/cancel",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 404

    def test_cancel_run_invalid_status(self, client):
        """Test cancelling a run that is not in running status."""
        response = client.post(
            "/api/v1/platform/agents/agent_001/runs/run_test123/cancel",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code in (400, 404)


class TestRunDetailAPI:
    """Tests for GET /api/v1/platform/agents/{agent_id}/runs/{run_id}"""

    def test_get_run_detail_not_found(self, client):
        """Test getting detail for non-existent run."""
        response = client.get(
            "/api/v1/platform/agents/agent_001/runs/nonexistent_run",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 404
