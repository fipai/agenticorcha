from __future__ import annotations

from typing import Any

import httpx


class OpsBrainAdapter:
    """Adapter for operation brain metrics/insights."""

    def __init__(self, base_url: str, timeout: float = 5.0, retries: int = 1) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.retries = retries

    def fetch_metrics(self, *, tenant_id: str, names: list[str]) -> dict[str, Any]:
        headers = {"X-Tenant-Id": tenant_id}
        params = {"names": ",".join(names)}
        return self._request_with_retry("GET", "/api/ops/metrics", headers=headers, params=params)

    def publish_insight(self, *, tenant_id: str, payload: dict[str, Any]) -> dict[str, Any]:
        headers = {"X-Tenant-Id": tenant_id}
        return self._request_with_retry("POST", "/api/ops/insights", headers=headers, json=payload)

    def _request_with_retry(self, method: str, path: str, **kwargs) -> dict[str, Any]:
        last_exc: Exception | None = None
        for _ in range(self.retries + 1):
            try:
                with httpx.Client(timeout=httpx.Timeout(self.timeout)) as client:
                    resp = client.request(method, f"{self.base_url}{path}", **kwargs)
                    resp.raise_for_status()
                    return {"ok": True, "data": resp.json(), "error_type": None}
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
