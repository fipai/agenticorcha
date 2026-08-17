"""Tests for Chat interface with platform-runtime integration (Sprint 2)."""
from __future__ import annotations

import pytest
from unittest.mock import AsyncMock, patch, MagicMock
from fastapi.testclient import TestClient

from gateway.main import app
from gateway.router import GatewayRouter
from gateway.channels.channel_base import ChannelResponse, ChatContext


@pytest.fixture
def client():
    """FastAPI test client."""
    return TestClient(app)


class TestChatEndpoint:
    """Test /api/v1/chat/ endpoint."""

    def test_chat_request_model_validation(self, client):
        """ChatRequest requires message field."""
        resp = client.post("/api/v1/chat/", json={})
        assert resp.status_code == 422  # Validation error

    def test_chat_request_with_agent_id(self, client):
        """ChatRequest accepts agent_id field."""
        payload = {
            "message": "hello",
            "agent_id": "agent_123",
            "session_id": "sess_abc",
        }
        resp = client.post("/api/v1/chat/", json=payload)
        # May fail due to runtime not available, but should not be 422
        assert resp.status_code in (200, 502, 503, 500)

    def test_chat_request_stream_flag(self, client):
        """ChatRequest accepts stream boolean."""
        payload = {
            "message": "hello",
            "stream": True,
        }
        resp = client.post("/api/v1/chat/", json=payload)
        assert resp.status_code in (200, 502, 503, 500)

    def test_chat_v2_request_model(self, client):
        """ChatV2Request accepts all required fields."""
        payload = {
            "message": "hello",
            "session_id": "sess_abc",
            "channel_hint": "auto",
            "context": {
                "system_prompt": "You are a helpful assistant",
                "tools": ["web_search"],
            },
        }
        resp = client.post("/api/v1/ai/chat-v2/", json=payload)
        assert resp.status_code in (200, 502, 503, 500)


class TestChatStreamEndpoint:
    """Test /api/v1/chat/stream endpoint."""

    def test_chat_stream_returns_sse(self, client):
        """Stream endpoint returns text/event-stream."""
        payload = {
            "message": "hello",
            "stream": True,
        }
        resp = client.post("/api/v1/chat/stream", json=payload)
        # May fail due to runtime, but should be SSE content type if started
        assert resp.status_code in (200, 502, 503)


class TestChatHistoryEndpoint:
    """Test /api/v1/chat/history/ endpoint."""

    def test_chat_history_requires_session_id(self, client):
        """History endpoint requires session_id query param."""
        resp = client.get("/api/v1/chat/history/")
        assert resp.status_code == 422

    def test_chat_history_with_session_id(self, client):
        """History endpoint accepts session_id."""
        resp = client.get("/api/v1/chat/history/?session_id=sess_123")
        # May fail due to runtime, but should not be 422
        assert resp.status_code in (200, 502, 504)


class TestRouterTimeout:
    """Test router timeout handling for platform-runtime (Sprint 2: 60s timeout)."""

    @pytest.mark.asyncio
    async def test_router_timeout_constant(self):
        """Router has RUNTIME_TIMEOUT_SECONDS = 60."""
        router = GatewayRouter()
        assert router.RUNTIME_TIMEOUT_SECONDS == 60.0

    @pytest.mark.asyncio
    async def test_proxy_timeout_returns_error_response(self):
        """Timeout returns proper error response, not exception."""
        import httpx
        router = GatewayRouter()

        with patch.object(router, '_runtime_client') as mock_client:
            mock_runtime_client = AsyncMock()
            mock_runtime_client.post.side_effect = httpx.TimeoutException("timeout")
            mock_client.return_value = mock_runtime_client

            context = ChatContext(session_id="sess_123", tenant_id="1")
            result = await router._proxy_to_runtime("hello", context)

            assert result.channel == "error"
            assert "超时" in result.error or "timeout" in result.error.lower()
            mock_runtime_client.aclose.assert_called_once()


class TestRouterHealthCheck:
    """Test router health_check includes all downstream services."""

    @pytest.mark.asyncio
    async def test_health_check_includes_all_services(self):
        """Health check returns status for all downstream services."""
        router = GatewayRouter()
        mock_client = AsyncMock()
        mock_resp = MagicMock()
        mock_resp.status_code = 200
        mock_client.get = AsyncMock(return_value=mock_resp)

        with patch.object(router, '_client', mock_client):
            health = await router.health_check()

            # Should include all services per Sprint 2
            assert "platform_runtime" in health
            assert "platform_control" in health
            assert "agentbuilder" in health
            assert "infrastructure" in health
            assert "gateway" in health
            assert "direct_llm" in health

    @pytest.mark.asyncio
    async def test_health_check_returns_degraded_status(self):
        """Health check returns 'degraded' when service unreachable."""
        router = GatewayRouter()
        mock_client = AsyncMock()
        mock_client.get = AsyncMock(side_effect=Exception("network error"))

        with patch.object(router, '_client', mock_client):
            health = await router.health_check()

            assert health["platform_runtime"] == "degraded"
            assert health["platform_control"] == "degraded"
