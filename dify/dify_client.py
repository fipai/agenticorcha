"""Dify API client for chat and workflow streaming."""

from __future__ import annotations

import json
import logging
from collections.abc import AsyncIterator
from typing import Any

import httpx

logger = logging.getLogger(__name__)

DifyAppType = str  # "chat" | "workflow"


class DifyClient:
    """Call Dify chat-messages or workflows/run with SSE streaming."""

    def __init__(self, base_url: str, api_key: str, *, timeout: float = 600.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.default_api_key = api_key.strip()
        self.timeout = httpx.Timeout(timeout, connect=30.0)

    def _auth_headers(self, api_key: str | None) -> dict[str, str]:
        key = (api_key or self.default_api_key).strip()
        if not key:
            raise ValueError("Dify API key is not configured")
        return {
            "Authorization": f"Bearer {key}",
            "Content-Type": "application/json",
        }

    async def stream_chat(
        self,
        *,
        query: str,
        user: str,
        conversation_id: str = "",
        inputs: dict[str, Any] | None = None,
        files: list[dict[str, Any]] | None = None,
        api_key: str | None = None,
    ) -> AsyncIterator[dict[str, Any]]:
        """Stream events from POST /v1/chat-messages (Chat / Agent / Chatflow apps)."""
        payload: dict[str, Any] = {
            "inputs": inputs or {},
            "query": query,
            "response_mode": "streaming",
            "conversation_id": conversation_id,
            "user": user,
        }
        if files:
            payload["files"] = files
        url = f"{self.base_url}/chat-messages"
        async for event in self._stream_post(url, payload, api_key):
            yield event

    async def stream_workflow(
        self,
        *,
        inputs: dict[str, Any],
        user: str,
        api_key: str | None = None,
    ) -> AsyncIterator[dict[str, Any]]:
        """Stream events from POST /workflows/run (Workflow apps)."""
        payload = {
            "inputs": inputs,
            "response_mode": "streaming",
            "user": user,
        }
        url = f"{self.base_url}/workflows/run"
        async for event in self._stream_post(url, payload, api_key):
            yield event

    async def _stream_post(
        self,
        url: str,
        payload: dict[str, Any],
        api_key: str | None,
    ) -> AsyncIterator[dict[str, Any]]:
        headers = self._auth_headers(api_key)
        logger.info("Dify POST %s user=%s", url, payload.get("user"))

        async with httpx.AsyncClient(timeout=self.timeout, trust_env=False) as client:
            async with client.stream("POST", url, json=payload, headers=headers) as resp:
                if resp.status_code >= 400:
                    body = await resp.aread()
                    message = body.decode(errors="replace")[:2000]
                    logger.error("Dify error %s: %s", resp.status_code, message)
                    raise DifyApiError(resp.status_code, message)

                async for event in self._parse_sse(resp.aiter_lines()):
                    yield event

    @staticmethod
    async def _parse_sse(lines: AsyncIterator[str]) -> AsyncIterator[dict[str, Any]]:
        async for line in lines:
            line = line.strip()
            if not line or not line.startswith("data:"):
                continue
            data = line[5:].strip()
            if not data or data == "[DONE]":
                continue
            try:
                parsed = json.loads(data)
            except json.JSONDecodeError:
                logger.warning("Dify SSE parse skip: %s", data[:200])
                continue
            if isinstance(parsed, dict):
                yield parsed


class DifyApiError(Exception):
    """Raised when Dify returns a non-2xx response."""

    def __init__(self, status_code: int, message: str) -> None:
        self.status_code = status_code
        self.message = message
        super().__init__(f"Dify API error {status_code}: {message}")
