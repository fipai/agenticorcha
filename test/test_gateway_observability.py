"""Tests for gateway observability endpoint."""

from __future__ import annotations

import asyncio
import json
import os
import unittest
from unittest.mock import patch

import httpx
from starlette.requests import Request

from gateway.front_proxy import (
    DockerComposeRestarter,
    FrontGateway,
    INTERNAL_ADMIN_TOKEN_ENV,
    InMemoryRequestQueue,
    create_app,
)


def _make_chat_request(
    path: str,
    *,
    session_id: str,
    body_key: str = "session_id",
) -> Request:
    body = json.dumps({body_key: session_id, "message": "hi"}).encode("utf-8")

    async def receive() -> dict[str, object]:
        return {"type": "http.request", "body": body, "more_body": False}

    return Request(
        {
            "type": "http",
            "method": "POST",
            "path": path,
            "query_string": b"",
            "headers": [(b"content-type", b"application/json")],
        },
        receive,
    )


class TestGatewayObservability(unittest.TestCase):
    def test_observability_reports_requests_sessions_and_mode(self) -> None:
        async def run() -> None:
            queue = InMemoryRequestQueue()
            client = httpx.AsyncClient(
                transport=httpx.MockTransport(
                    lambda _request: httpx.Response(
                        200,
                        json={"draining": False, "inflight_count": 1, "ready": True},
                    )
                )
            )
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=queue,
                client=client,
                restarter=DockerComposeRestarter(),
            )
            await gateway.pause()
            task = asyncio.create_task(
                gateway.proxy_or_buffer(_make_chat_request("/api/chat", session_id="s1"), "api/chat")
            )
            await asyncio.sleep(0.05)

            data = await gateway.observability()
            await gateway.resume()
            await task
            await client.aclose()

            self.assertEqual(data["mode"], "pausing")
            self.assertEqual(data["request_count"], 1)
            self.assertEqual(data["inflight_count"], 1)
            self.assertEqual(data["buffered_count"], 1)
            self.assertEqual(data["session_ids"], ["s1"])
            self.assertEqual(data["requests"][0]["state"], "waiting")
            self.assertEqual(data["requests"][0]["session_id"], "s1")
            self.assertTrue(data["agent"]["reachable"])

        asyncio.run(run())

    def test_observability_endpoint_requires_internal_token(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        queue = InMemoryRequestQueue()
        app = create_app(queue=queue, agent_base_url="http://agent:8080")
        with patch.dict(os.environ, {INTERNAL_ADMIN_TOKEN_ENV: "internal"}, clear=False):
            with TestClient(app) as client:
                denied = client.get("/gateway/observability")
                allowed = client.get(
                    "/gateway/observability",
                    headers={"Authorization": "Bearer internal"},
                )

        self.assertEqual(denied.status_code, 401)
        self.assertEqual(allowed.status_code, 200)
        self.assertIn("request_count", allowed.json())


if __name__ == "__main__":
    unittest.main()
