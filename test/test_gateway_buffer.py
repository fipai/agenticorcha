"""Tests for gateway buffering while the agent is paused."""

from __future__ import annotations

import asyncio
import os
import unittest
from unittest.mock import patch

import httpx
from starlette.requests import Request

from gateway.front_proxy import (
    DockerComposeRestarter,
    FrontGateway,
    GATEWAY_MAX_WAIT_SECONDS_ENV,
    InMemoryRequestQueue,
)


def _make_request(path: str, body: bytes = b"hello") -> Request:
    async def receive() -> dict[str, object]:
        return {"type": "http.request", "body": body, "more_body": False}

    return Request(
        {
            "type": "http",
            "method": "POST",
            "path": path,
            "query_string": b"",
            "headers": [(b"content-type", b"text/plain")],
        },
        receive,
    )


async def _response_body(response) -> bytes:  # type: ignore[no-untyped-def]
    chunks = []
    async for chunk in response.body_iterator:
        chunks.append(chunk)
    return b"".join(chunks)


class TestGatewayBuffer(unittest.TestCase):
    def test_paused_request_waits_then_forwards(self) -> None:
        async def run() -> None:
            queue = InMemoryRequestQueue()

            def handler(request: httpx.Request) -> httpx.Response:
                return httpx.Response(200, content=b"forwarded:" + request.content)

            client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=queue,
                client=client,
                restarter=DockerComposeRestarter(),
            )
            await gateway.pause()
            task = asyncio.create_task(
                gateway.proxy_or_buffer(_make_request("/api/chat"), "api/chat")
            )
            await asyncio.sleep(0.05)

            self.assertEqual(await queue.length(), 1)
            self.assertFalse(task.done())

            await gateway.resume()
            response = await task
            body = await _response_body(response)
            await client.aclose()

            self.assertEqual(await queue.length(), 0)
            self.assertEqual(body, b"forwarded:hello")

        asyncio.run(run())

    def test_paused_request_times_out_and_is_removed(self) -> None:
        async def run() -> None:
            queue = InMemoryRequestQueue()
            client = httpx.AsyncClient(
                transport=httpx.MockTransport(lambda _request: httpx.Response(200))
            )
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=queue,
                client=client,
                restarter=DockerComposeRestarter(),
            )
            await gateway.pause()

            response = await gateway.proxy_or_buffer(_make_request("/api/chat"), "api/chat")
            await client.aclose()

            self.assertEqual(response.status_code, 504)
            self.assertEqual(await queue.length(), 0)

        with patch.dict(os.environ, {GATEWAY_MAX_WAIT_SECONDS_ENV: "0.1"}, clear=False):
            asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
