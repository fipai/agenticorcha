from __future__ import annotations

from typing import Any, Optional

import httpx


class DataPlatformAdapter:
    """Adapter for enterprise data platform query/event integration."""

    def __init__(self, base_url: str, timeout: float = 5.0, retries: int = 1) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.retries = retries

    def query(
        self,
        *,
        tenant_id: str,
        query: str,
        source: str,
        token: Optional[str] = None,
    ) -> dict[str, Any]:
        payload = {"source": source, "query": query}
        headers = {"X-Tenant-Id": tenant_id}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        return self._request_with_retry("POST", "/api/data/query", headers=headers, json=payload)

    def _request_with_retry(self, method: str, path: str, **kwargs) -> dict[str, Any]:
        last_exc: Exception | None = None
        for _ in range(self.retries + 1):
            try:
                with httpx.Client(timeout=httpx.Timeout(self.timeout)) as client:
                    resp = client.request(method, f"{self.base_url}{path}", **kwargs)
                    resp.raise_for_status()
                    data = resp.json()
                    return {"ok": True, "data": data, "error_type": None}
            except httpx.TimeoutException as exc:
                last_exc = exc
                error_type = "timeout"
            except httpx.HTTPStatusError as exc:
                last_exc = exc
                error_type = "http_status"
            except Exception as exc:
                last_exc = exc
                error_type = "unknown"
        return {"ok": False, "data": None, "error_type": error_type, "error": str(last_exc)}
