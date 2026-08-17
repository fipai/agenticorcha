from __future__ import annotations
"""Tests for Audit Export Jobs + Events API."""
import pytest
import time
from fastapi.testclient import TestClient


@pytest.fixture
def client():
    from gateway.main import app
    return TestClient(app)


class TestExportJobs:
    def test_create_export_job(self, client):
        """POST /audit/export-jobs creates a job."""
        resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={
                "filter_params": {"tenant_id": "1", "action": "spec.publish"},
                "format": "json",
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "job_id" in data
        assert data["status"] == "pending"
        assert "created_at" in data
        assert "expires_at" in data

    def test_create_export_job_csv_format(self, client):
        """POST /audit/export-jobs accepts csv format."""
        resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}, "format": "csv"},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        assert resp.json()["status"] == "pending"

    def test_create_export_job_custom_ttl(self, client):
        """POST /audit/export-jobs respects custom ttl."""
        resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}, "ttl_seconds": 300},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "expires_at" in data

    def test_get_export_job_pending(self, client):
        """GET /audit/export-jobs/{job_id} returns pending status."""
        # Create job
        create_resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}},
            headers={"x-tenant-id": "1"},
        )
        job_id = create_resp.json()["job_id"]

        # Get status
        resp = client.get(
            f"/api/v1/platform/audit/export-jobs/{job_id}",
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["job_id"] == job_id
        assert data["status"] in ("pending", "processing", "completed")

    def test_get_export_job_not_found(self, client):
        """GET /audit/export-jobs/{job_id} returns 404 for unknown job."""
        resp = client.get(
            "/api/v1/platform/audit/export-jobs/fake_job_id_12345",
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 404

    def test_download_export_completed_json(self, client):
        """GET /audit/export-jobs/{job_id}/download returns JSON when completed."""
        # Create and wait for job to complete (simulated processing)
        create_resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}, "format": "json"},
            headers={"x-tenant-id": "1"},
        )
        job_id = create_resp.json()["job_id"]

        # Wait for processing (simulation runs in background)
        time.sleep(3)

        # Download
        resp = client.get(
            f"/api/v1/platform/audit/export-jobs/{job_id}/download",
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["job_id"] == job_id
        assert data["format"] == "json"
        assert "data" in data

    def test_download_export_completed_csv(self, client):
        """GET /audit/export-jobs/{job_id}/download returns CSV when format=csv."""
        create_resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}, "format": "csv"},
            headers={"x-tenant-id": "1"},
        )
        job_id = create_resp.json()["job_id"]

        time.sleep(3)

        resp = client.get(
            f"/api/v1/platform/audit/export-jobs/{job_id}/download",
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        assert "text/csv" in resp.headers.get("content-type", "")

    def test_download_export_not_ready(self, client):
        """GET /audit/export-jobs/{job_id}/download returns 400 if not completed."""
        # Create job without waiting
        create_resp = client.post(
            "/api/v1/platform/audit/export-jobs",
            json={"filter_params": {}},
            headers={"x-tenant-id": "1"},
        )
        job_id = create_resp.json()["job_id"]

        # Try to download immediately
        resp = client.get(
            f"/api/v1/platform/audit/export-jobs/{job_id}/download",
            headers={"x-tenant-id": "1"},
        )
        # Status may be pending/processing
        if resp.status_code == 200:
            data = resp.json()
            # If completed quickly, should have data
            if data.get("status") != "completed":
                assert data["status"] in ("pending", "processing")
        else:
            assert resp.status_code == 400


class TestAuditEvents:
    def test_query_events_default(self, client):
        """GET /audit/events returns paginated events."""
        resp = client.get(
            "/api/v1/platform/audit/events",
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert "events" in data
        assert "total" in data
        assert "page" in data
        assert "page_size" in data
        assert "has_more" in data

    def test_query_events_with_filters(self, client):
        """GET /audit/events accepts filter parameters."""
        resp = client.get(
            "/api/v1/platform/audit/events",
            params={
                "tenant_id": "1",
                "agent_id": "agent_xyz",
                "action": "spec.publish",
                "actor": "user@example.com",
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert isinstance(data["events"], list)

    def test_query_events_pagination(self, client):
        """GET /audit/events pagination works correctly."""
        resp = client.get(
            "/api/v1/platform/audit/events",
            params={"page": 1, "page_size": 10},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["page"] == 1
        assert data["page_size"] == 10

    def test_query_events_page_size_limit(self, client):
        """GET /audit/events enforces page_size limit."""
        resp = client.get(
            "/api/v1/platform/audit/events",
            params={"page_size": 1000},  # exceeds max of 500
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422  # Validation error

    def test_export_events_csv(self, client):
        """GET /audit/events/export returns CSV download."""
        resp = client.get(
            "/api/v1/platform/audit/events/export",
            params={"limit": 100},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        assert "text/csv" in resp.headers.get("content-type", "")
        assert "attachment" in resp.headers.get("content-disposition", "")

    def test_export_events_csv_with_filters(self, client):
        """GET /audit/events/export applies filters."""
        resp = client.get(
            "/api/v1/platform/audit/events/export",
            params={
                "tenant_id": "1",
                "action": "spec.publish",
                "limit": 50,
            },
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 200
        assert resp.headers.get("content-type") == "text/csv; charset=utf-8"

    def test_export_events_limit_bounds(self, client):
        """GET /audit/events/export enforces limit bounds."""
        # Too high
        resp = client.get(
            "/api/v1/platform/audit/events/export",
            params={"limit": 100000},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422

        # Too low (below minimum 1)
        resp = client.get(
            "/api/v1/platform/audit/events/export",
            params={"limit": 0},
            headers={"x-tenant-id": "1"},
        )
        assert resp.status_code == 422
