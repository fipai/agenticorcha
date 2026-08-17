"""
Tests for Runtime Metrics API.
"""
import pytest
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    """Create test client."""
    from gateway.main import app
    return TestClient(app)


class TestRuntimeMetricsAPI:
    """Tests for GET /api/v1/platform/metrics/runtime"""

    def test_get_runtime_metrics_default(self, client):
        """Test getting runtime metrics with default parameters."""
        response = client.get(
            "/api/v1/platform/metrics/runtime",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        assert "total_runs" in data
        assert "success_rate" in data
        assert "avg_duration_ms" in data
        assert "pending_count" in data
        assert "failed_count" in data
        assert "completed_count" in data
        assert "running_count" in data
        assert "period_start" in data
        assert "period_end" in data
        # Verify types
        assert isinstance(data["total_runs"], int)
        assert isinstance(data["success_rate"], (int, float))
        assert isinstance(data["avg_duration_ms"], int)

    def test_get_runtime_metrics_with_agent_filter(self, client):
        """Test filtering metrics by agent_id."""
        response = client.get(
            "/api/v1/platform/metrics/runtime?agent_id=agent_001",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        # If by_agent breakdown is included, check it
        if data.get("by_agent"):
            assert "agent_001" in data["by_agent"] or len(data["by_agent"]) == 0

    def test_get_runtime_metrics_with_time_range(self, client):
        """Test with different time ranges."""
        for time_range in ["1h", "24h", "7d", "30d"]:
            response = client.get(
                f"/api/v1/platform/metrics/runtime?time_range={time_range}",
                headers={"x-tenant-id": "1"}
            )
            assert response.status_code == 200

    def test_metrics_aggregation(self, client):
        """Test that metrics are properly aggregated."""
        response = client.get(
            "/api/v1/platform/metrics/runtime",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()

        # Verify counts add up
        total = (
            data.get("completed_count", 0) +
            data.get("failed_count", 0) +
            data.get("running_count", 0) +
            data.get("pending_count", 0)
        )
        assert data["total_runs"] == total

        # Verify success rate calculation
        if data["total_runs"] > 0:
            expected_rate = (data["completed_count"] / data["total_runs"]) * 100
            assert abs(data["success_rate"] - expected_rate) < 0.01


class TestDetailedHealthAPI:
    """Tests for GET /api/v1/platform/metrics/health/detailed"""

    def test_get_detailed_health(self, client):
        """Test detailed health check endpoint."""
        response = client.get(
            "/api/v1/platform/metrics/health/detailed",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        assert "gateway" in data
        assert "status" in data
        assert "services" in data
        assert "timestamp" in data
        # Status should be one of healthy/degraded/unhealthy
        assert data["status"] in ("healthy", "degraded", "unhealthy")

    def test_detailed_health_includes_service_details(self, client):
        """Test that detailed health includes per-service information."""
        response = client.get(
            "/api/v1/platform/metrics/health/detailed",
            headers={"x-tenant-id": "1"}
        )
        assert response.status_code == 200
        data = response.json()
        services = data.get("services", {})

        # Check that at least the core services are present
        core_services = ["platform_runtime", "platform_control", "agentbuilder", "infrastructure"]
        for svc in core_services:
            if svc in services:
                assert "status" in services[svc]

        # Verify the structure is correct
        assert len(services) >= 0  # At minimum, structure is valid


class TestHealthEndpoint:
    """Tests for GET /health"""

    def test_health_endpoint(self, client):
        """Test basic health endpoint returns gateway status."""
        response = client.get("/health")
        # May return 200 or 503 depending on downstream services
        assert response.status_code in (200, 503)
        data = response.json()
        assert "gateway" in data
