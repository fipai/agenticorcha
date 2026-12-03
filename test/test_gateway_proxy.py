"""Tests for the front gateway proxy path."""

from __future__ import annotations

import asyncio
import unittest

import httpx

from gateway.front_proxy import (
    BufferedRequest,
    DockerComposeRestarter,
    FrontGateway,
    InMemoryRequestQueue,
    RequestState,
)


async def _response_body(response) -> bytes:  # type: ignore[no-untyped-def]
    chunks = []
    async for chunk in response.body_iterator:
        chunks.append(chunk)
    return b"".join(chunks)


class TestGatewayProxy(unittest.TestCase):
    def test_proxy_forwards_body_and_headers(self) -> None:
        async def run() -> None:
            seen: dict[str, object] = {}

            def handler(request: httpx.Request) -> httpx.Response:
                seen["url"] = str(request.url)
                seen["body"] = request.content
                seen["authorization"] = request.headers.get("authorization")
                return httpx.Response(
                    200,
                    content=b"ok",
                    headers={"content-type": "text/plain"},
                )

            client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=InMemoryRequestQueue(),
                client=client,
                restarter=DockerComposeRestarter(),
            )
            request = BufferedRequest(
                request_id="r1",
                method="POST",
                path="/api/chat",
                query_string="debug=1",
                headers={"authorization": "Bearer user-token"},
                body_b64="aGVsbG8=",
            )

            response = await gateway._proxy(request)
            body = await _response_body(response)
            await client.aclose()

            self.assertEqual(response.status_code, 200)
            self.assertEqual(body, b"ok")
            self.assertEqual(seen["url"], "http://agent:8080/api/chat?debug=1")
            self.assertEqual(seen["body"], b"hello")
            self.assertEqual(seen["authorization"], "Bearer user-token")

        asyncio.run(run())

    def test_proxy_streams_sse_chunks(self) -> None:
        async def run() -> None:
            def handler(_request: httpx.Request) -> httpx.Response:
                return httpx.Response(
                    200,
                    stream=httpx.ByteStream(b"data: one\n\ndata: two\n\n"),
                    headers={"content-type": "text/event-stream"},
                )

            client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=InMemoryRequestQueue(),
                client=client,
                restarter=DockerComposeRestarter(),
            )
            request = BufferedRequest(
                request_id="r1",
                method="POST",
                path="/api/chat",
                query_string="",
                headers={},
                body_b64="",
            )

            response = await gateway._proxy(request)
            body = await _response_body(response)
            await client.aclose()

            self.assertEqual(response.media_type, "text/event-stream")
            self.assertEqual(body, b"data: one\n\ndata: two\n\n")

        asyncio.run(run())

    def test_proxy_unregisters_active_after_stream_ends(self) -> None:
        async def run() -> None:
            def handler(_request: httpx.Request) -> httpx.Response:
                return httpx.Response(
                    200,
                    stream=httpx.ByteStream(b"data: done\n\n"),
                    headers={"content-type": "text/event-stream"},
                )

            client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            gateway = FrontGateway(
                agent_base_url="http://agent:8080",
                queue=InMemoryRequestQueue(),
                client=client,
                restarter=DockerComposeRestarter(),
            )
            buffered = BufferedRequest(
                request_id="r-stream",
                method="POST",
                path="/api/chat",
                query_string="",
                headers={},
                body_b64="",
            )
            await gateway._register_active(buffered, RequestState.PROXYING)
            response = await gateway._proxy(buffered)
            self.assertEqual(len(gateway._active_requests), 1)
            await _response_body(response)
            self.assertEqual(len(gateway._active_requests), 0)
            await client.aclose()

        asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
