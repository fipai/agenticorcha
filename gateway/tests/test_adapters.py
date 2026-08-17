from __future__ import annotations
"""Tests for External Adapter Layer API - focused on gateway adapter logic."""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    from gateway.main import app
    return TestClient(app)


class TestDataPlatformAdapter:
    def test_data_query_request_structure(self, client):
        """POST /adapters/data/query accepts valid request structure."""
        # Since external services aren't available in test env,
        # we verify the endpoint accepts the request and returns
        # a properly structured error response (service unavailable).
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1", "timeout": 5.0, "max_retries": 0},
            headers={"x-tenant-id": "1"},
        )
        # Returns structured error, not 500
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data
        assert data["success"] is False
        assert data["error_type"] in ("timeout", "connection_error", "unknown")

    def test_data_query_validates_timeout_range(self, client):
        """timeout must be between 1.0 and 120.0."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1", "timeout": 200.0},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422  # Validation error

    def test_data_query_validates_max_retries_range(self, client):
        """max_retries must be between 0 and 5."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1", "max_retries": 10},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422

    def test_data_query_requires_tenant(self, client):
        """Request requires X-Tenant-Id header."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1"},
        )
        # Should still return structured response with error
        assert resp.status_code == 200
        data = resp.json()
        assert data["success"] is False


class TestOpsBrainAdapter:
    def test_ops_metrics_accepts_valid_request(self, client):
        """GET /adapters/ops/metrics accepts valid request via query params."""
        resp = client.get(
            "/api/v1/adapters/ops/metrics",
            params={"metric_names": "cpu", "time_range": "1h"},
            headers={"x-tenant-id": "1"},
        )
        # GET endpoint returns structured response (service may be unreachable)
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_ops_insights_accepts_valid_request(self, client):
        """POST /adapters/ops/insights accepts valid insight payload."""
        resp = client.post(
            "/api/v1/adapters/ops/insights",
            json={
                "insight": {"type": "anomaly", "message": "Test insight"},
                "topic": "testing",
                "timeout": 30.0,
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data
        assert data["success"] is False
        assert "error_type" in data

    def test_ops_insights_validates_timeout(self, client):
        """Insight timeout must be in range."""
        resp = client.post(
            "/api/v1/adapters/ops/insights",
            json={"insight": {"type": "test"}, "timeout": 200.0},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422


class TestCRMAdapter:
    def test_crm_lead_create_accepts_valid_request(self, client):
        """POST /adapters/crm/lead accepts valid lead creation."""
        resp = client.post(
            "/api/v1/adapters/crm/lead",
            json={
                "name": "Test Lead",
                "company": "Test Corp",
                "email": "test@example.com",
                "phone": "1234567890",
                "source": "api",
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data
        # Service unreachable in test env
        assert data["success"] is False
        assert "error_type" in data

    def test_crm_lead_create_validates_required_fields(self, client):
        """name is required for lead creation."""
        resp = client.post(
            "/api/v1/adapters/crm/lead",
            json={"company": "Test Corp"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422

    def test_crm_lead_update_accepts_partial_update(self, client):
        """PUT /adapters/crm/lead/{id} accepts partial updates."""
        resp = client.put(
            "/api/v1/adapters/crm/lead/lead_abc123",
            json={"phone": "9999999999"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_crm_lead_update_returns_error_for_not_found(self, client):
        """PUT /adapters/crm/lead/{id} handles not found gracefully."""
        # When CRM service returns 404, we get structured error
        resp = client.put(
            "/api/v1/adapters/crm/lead/definitely_not_exists_lead_id",
            json={"name": "Updated"},
            headers={"x-tenant-id": "1"},
        )
        # Gets a structured response (service returns error or connection error)
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_crm_lead_get_returns_structured_response(self, client):
        """GET /adapters/crm/lead/{id} returns structured response."""
        resp = client.get(
            "/api/v1/adapters/crm/lead/lead_get_123",
            headers={"x-tenant-id": "1"},
        )
        # Even if service is down, returns structured JSON response
        assert resp.status_code in (200, 502, 404)
        data = resp.json()
        assert "success" in data

    def test_crm_lead_get_not_found(self, client):
        """GET /adapters/crm/lead/{id} handles missing lead."""
        resp = client.get(
            "/api/v1/adapters/crm/lead/this_does_not_exist",
            headers={"x-tenant-id": "1"},
        )
        # Either 404 from CRM or connection error
        assert resp.status_code in (200, 404, 502)


class TestAdapterErrorClassification:
    """Tests for error classification in adapter responses."""

    def test_error_types_are_consistent(self, client):
        """All adapter endpoints return consistent error_type field."""
        endpoints_and_bodies = [
            ("/api/v1/adapters/data/query", {"query": "SELECT 1", "max_retries": 0}),
            ("/api/v1/adapters/ops/metrics", {"metric_names": ["cpu"]}),
            ("/api/v1/adapters/ops/insights", {"insight": {"type": "test"}}),
            ("/api/v1/adapters/crm/lead", {"name": "Test"}),
        ]
        for path, body in endpoints_and_bodies:
            if "query" in path:
                resp = client.post(path, json=body, headers={"x-tenant-id": "1"})
            else:
                resp = client.post(path, json=body, headers={"x-tenant-id": "1"})
            data = resp.json()
            # All should have consistent error structure
            if not data.get("success", True):
                assert "error_type" in data
                assert data["error_type"] in (
                    "timeout", "http_status", "connection_error", "unknown", "not_found"
                )
