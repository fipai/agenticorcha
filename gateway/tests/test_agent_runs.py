"""Tests for Agent Runs interface (Sprint 2)."""
from __future__ import annotations

import pytest
from fastapi.testclient import TestClient

from gateway.main import app


@pytest.fixture
def client():
    """FastAPI test client."""
    return TestClient(app)


class TestAgentRunsEndpoints:
    """Test /api/v1/platform/agents/{agent_id}/runs/ endpoints."""

    def test_agent_runs_list_endpoint_exists(self, client):
        """GET /api/v1/platform/agents/{agent_id}/runs/ is registered."""
        resp = client.get(
            "/api/v1/platform/agents/123/runs/",
            headers={"X-Tenant-Id": "1"},
        )
        # Runtime may be unavailable, but endpoint should exist (not 404)
        assert resp.status_code != 404
        assert resp.status_code in (200, 502, 503)

    def test_agent_runs_list_requires_tenant_id(self, client):
        """Agent runs list requires X-Tenant-Id header."""
        resp = client.get("/api/v1/platform/agents/123/runs/")
        assert resp.status_code == 400

    def test_agent_run_detail_endpoint_exists(self, client):
        """GET /api/v1/platform/agents/{agent_id}/runs/{run_id}/ is registered."""
        resp = client.get(
            "/api/v1/platform/agents/123/runs/run_abc/",
            headers={"X-Tenant-Id": "1"},
        )
        # Runtime may be unavailable, but endpoint should exist (not 404)
        assert resp.status_code != 404
        assert resp.status_code in (200, 502, 503)


class TestRuntimeRunsEndpoints:
    """Test /api/v1/platform/runtime/runs/ endpoints."""

    def test_runtime_runs_list_endpoint_exists(self, client):
        """GET /api/v1/platform/runtime/runs/ is registered."""
        resp = client.get(
            "/api/v1/platform/runtime/runs/",
            headers={"X-Tenant-Id": "1"},
        )
        assert resp.status_code != 404
        assert resp.status_code in (200, 502, 503)

    def test_runtime_run_detail_endpoint_exists(self, client):
        """GET /api/v1/platform/runtime/runs/{run_id}/ is registered."""
        resp = client.get(
            "/api/v1/platform/runtime/runs/run_abc/",
            headers={"X-Tenant-Id": "1"},
        )
        assert resp.status_code != 404
        assert resp.status_code in (200, 502, 503)
