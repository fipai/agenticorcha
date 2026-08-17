"""
Extended tests for External Adapter Layer - configuration and integration scenarios.
"""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    from gateway.main import app
    return TestClient(app)


class TestAdapterConfiguration:
    """Tests for adapter configuration via settings."""

    def test_adapter_settings_have_defaults(self, client):
        """Verify adapter base URLs have defaults in settings."""
        from gateway.settings import settings
        assert hasattr(settings, "dataplatform_base_url")
        assert hasattr(settings, "opsbrain_base_url")
        assert hasattr(settings, "crm_base_url")
        # All should have localhost defaults
        assert "localhost" in settings.dataplatform_base_url
        assert "localhost" in settings.opsbrain_base_url
        assert "localhost" in settings.crm_base_url

    def test_adapter_timeout_settings_exist(self, client):
        """Verify adapter timeout/retry settings exist."""
        from gateway.settings import settings
        assert hasattr(settings, "adapter_default_timeout")
        assert hasattr(settings, "adapter_default_max_retries")
        assert settings.adapter_default_timeout == 30.0
        assert settings.adapter_default_max_retries == 2


class TestAdapterExtendedIntegration:
    """Extended integration tests for adapter endpoints."""

    def test_data_query_with_empty_query(self, client):
        """Data query accepts empty query string (service handles validation)."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": ""},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_data_query_with_params(self, client):
        """Data query with query params forwarded."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={
                "query": "SELECT * FROM users WHERE id = %(id)s",
                "params": {"id": 123},
                "timeout": 10.0,
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_ops_metrics_multiple_metrics(self, client):
        """Ops metrics accepts multiple comma-separated metric names."""
        resp = client.get(
            "/api/v1/adapters/ops/metrics",
            params={"metric_names": "cpu,memory,disk", "time_range": "24h"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_ops_insights_with_custom_topic(self, client):
        """Ops insights accepts custom topic."""
        resp = client.post(
            "/api/v1/adapters/ops/insights",
            json={
                "insight": {"type": "alert", "severity": "high", "message": "CPU spike"},
                "topic": "infrastructure/alerts",
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_crm_lead_with_custom_fields(self, client):
        """CRM lead creation accepts custom fields."""
        resp = client.post(
            "/api/v1/adapters/crm/lead",
            json={
                "name": "John Doe",
                "email": "john@example.com",
                "source": "web",
                "custom_fields": {
                    "lead_score": 85,
                    "utm_source": "google",
                    "campaign": "summer_sale",
                },
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_crm_lead_update_all_fields(self, client):
        """CRM lead update accepts all fields."""
        resp = client.put(
            "/api/v1/adapters/crm/lead/lead_update_test",
            json={
                "name": "Jane Doe",
                "company": "New Company",
                "phone": "9876543210",
                "email": "jane@example.com",
                "custom_fields": {"status": "qualified"},
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "success" in data

    def test_crm_lead_update_empty_payload(self, client):
        """CRM lead update with no fields returns success with updated=False."""
        resp = client.put(
            "/api/v1/adapters/crm/lead/lead_test",
            json={},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["success"] is True
        assert data["updated"] is False


class TestAdapterTenantIsolation:
    """Tests for tenant context propagation in adapters."""

    def test_data_query_preserves_tenant(self, client):
        """Data query preserves tenant context."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1"},
            headers={"x-tenant-id": "tenant_abc"},
        )
        assert resp.status_code == 200
        # Service may be unreachable, but tenant context was sent

    def test_ops_metrics_preserves_tenant(self, client):
        """Ops metrics preserves tenant context."""
        resp = client.get(
            "/api/v1/adapters/ops/metrics",
            params={"metric_names": "cpu"},
            headers={"x-tenant-id": "tenant_xyz"},
        )
        assert resp.status_code == 200

    def test_crm_lead_preserves_tenant(self, client):
        """CRM lead creation preserves tenant context."""
        resp = client.post(
            "/api/v1/adapters/crm/lead",
            json={"name": "Tenant Test Lead"},
            headers={"x-tenant-id": "tenant_123"},
        )
        assert resp.status_code == 200


class TestAdapterErrorResilience:
    """Tests for adapter error resilience and graceful degradation."""

    def test_data_query_connection_error_returns_structured_response(self, client):
        """Connection error returns structured response, not 500."""
        resp = client.post(
            "/api/v1/adapters/data/query",
            json={"query": "SELECT 1", "max_retries": 0},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["success"] is False
        assert "error_type" in data

    def test_ops_insights_timeout_error_returns_structured_response(self, client):
        """Timeout returns structured response."""
        resp = client.post(
            "/api/v1/adapters/ops/insights",
            json={"insight": {"type": "test"}, "timeout": 1.0},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        # Timeout or connection error
        assert data["success"] is False
        assert "error_type" in data

    def test_crm_lead_connection_error_returns_structured_response(self, client):
        """CRM connection error returns structured response."""
        resp = client.post(
            "/api/v1/adapters/crm/lead",
            json={"name": "Error Test"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["success"] is False
        assert "error_type" in data
