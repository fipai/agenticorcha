"""Tests for gateway-driven agent restart orchestration."""

from __future__ import annotations

import asyncio
import os
import unittest
from unittest.mock import patch

import httpx

from gateway.front_proxy import (
    AGENT_DRAIN_TIMEOUT_SECONDS_ENV,
    AGENT_HEALTH_TIMEOUT_SECONDS_ENV,
    DockerComposeRestarter,
    FrontGateway,
    INTERNAL_ADMIN_TOKEN_ENV,
    InMemoryRequestQueue,
)


class FakeRestarter(DockerComposeRestarter):
    def __init__(self, events: list[str]) -> None:
        self.events = events

    async def restart(self) -> None:
        self.events.append("restart")


class TestGatewayRestart(unittest.TestCase):
    def test_restart_agent_orchestration_order(self) -> None:
        async def run() -> None:
            events: list[str] = []

            def handler(request: httpx.Request) -> httpx.Response:
                path = request.url.path
                if path == "/api/admin/drain/start":
                    events.append("drain_start")
                    return httpx.Response(200, json={"draining": True, "inflight_count": 1})
                if path == "/api/admin/drain/status":
                    events.append("drain_status")
                    return httpx.Response(200, json={"draining": True, "inflight_count": 0})
                if path == "/healthz":
                    events.append("health")
                    return httpx.Response(200, json={"ok": True})
                if path == "/readyz":
                    events.append("ready")
                    return httpx.Response(200, json={"ready": True})
                if path == "/api/admin/drain/stop":
                    events.append("drain_stop")
                    return httpx.Response(200, json={"draining": False, "inflight_count": 0})
                return httpx.Response(404)

            client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=InMemoryRequestQueue(),
                client=client,
                restarter=FakeRestarter(events),
            )

            result = await gateway.restart_agent()
            await client.aclose()

            self.assertTrue(result["restarted"])
            self.assertEqual(result["mode"], "running")
            self.assertEqual(
                events,
                [
                    "drain_start",
                    "drain_status",
                    "restart",
                    "health",
                    "ready",
                    "drain_stop",
                ],
            )

        with patch.dict(
            os.environ,
            {
                INTERNAL_ADMIN_TOKEN_ENV: "internal",
                AGENT_DRAIN_TIMEOUT_SECONDS_ENV: "1",
                AGENT_HEALTH_TIMEOUT_SECONDS_ENV: "1",
            },
            clear=False,
        ):
            asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
