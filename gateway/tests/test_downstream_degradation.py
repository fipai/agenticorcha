"""Tests for downstream service degradation handling (Sprint 2)."""
from __future__ import annotations

import pytest
from unittest.mock import AsyncMock, patch, MagicMock
import httpx

from gateway.router import GatewayRouter
from gateway.channels.channel_base import ChatContext


class TestRuntimeDegradation:
    """Test graceful degradation when platform-runtime is unavailable."""

    @pytest.mark.asyncio
    async def test_timeout_returns_user_friendly_error(self):
        """Timeout returns Chinese user-friendly error message."""
        router = GatewayRouter()

        with patch.object(router, '_runtime_client') as mock_client:
            mock_runtime_client = AsyncMock()
            mock_runtime_client.post.side_effect = httpx.TimeoutException("connection timeout")
            mock_client.return_value = mock_runtime_client

            context = ChatContext(session_id="sess_123", tenant_id="1")
            result = await router._proxy_to_runtime("hello", context)

            assert result.channel == "error"
            assert "超时" in result.error
            assert mock_runtime_client.aclose.called

    @pytest.mark.asyncio
    async def test_http_error_returns_proper_response(self):
        """HTTP error returns proper error response."""
        router = GatewayRouter()

        with patch.object(router, '_runtime_client') as mock_client:
            mock_runtime_client = AsyncMock()
            mock_response = MagicMock()
            mock_response.status_code = 503
            mock_response.text = "Service Unavailable"
            error_resp = httpx.HTTPStatusError(
                "Service Unavailable",
                request=MagicMock(),
                response=mock_response,
            )
            mock_runtime_client.post.side_effect = error_resp
            mock_client.return_value = mock_runtime_client

            context = ChatContext(session_id="sess_123", tenant_id="1")
            result = await router._proxy_to_runtime("hello", context)

            assert result.channel == "error"
            assert "503" in result.error or "错误" in result.error
            assert mock_runtime_client.aclose.called

    @pytest.mark.asyncio
    async def test_connection_error_returns_proper_response(self):
        """Connection error returns proper error response."""
        router = GatewayRouter()

        with patch.object(router, '_runtime_client') as mock_client:
            mock_runtime_client = AsyncMock()
            mock_runtime_client.post.side_effect = httpx.ConnectError("connection failed")
            mock_client.return_value = mock_runtime_client

            context = ChatContext(session_id="sess_123", tenant_id="1")
            result = await router._proxy_to_runtime("hello", context)

            assert result.channel == "error"
            assert "不可用" in result.error or "error" in result.error.lower()
            assert mock_runtime_client.aclose.called


class TestHealthCheckDegradation:
    """Test health check reports degraded status correctly."""

    @pytest.mark.asyncio
    async def test_health_returns_degraded_not_error(self):
        """Health check returns 'degraded' string, not exception."""
        router = GatewayRouter()
        mock_client = AsyncMock()
        mock_client.get = AsyncMock(side_effect=Exception("network error"))

        with patch.object(router, '_client', mock_client):
            # Should not raise, should return degraded status
            health = await router.health_check()

            assert health["gateway"] == "ok"
            assert health["platform_runtime"] == "degraded"
            assert health["platform_control"] == "degraded"
            assert health["agentbuilder"] == "degraded"
