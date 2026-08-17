from __future__ import annotations

import os
from typing import Any, Optional

import httpx


class InfrastructureModelClient:
    """Client for Infrastructure model gateway (`/v1/models/chat`)."""

    def __init__(self, base_url: Optional[str] = None, timeout: float = 60.0) -> None:
        self._base_url = (base_url or os.environ.get("INFRA_BASE_URL", "http://127.0.0.1:8020")).rstrip("/")
        self._timeout = httpx.Timeout(timeout)
        self._provider = os.environ.get("RUNTIME_MODEL_PROVIDER", "mock").strip() or "mock"
        self._model = os.environ.get("RUNTIME_MODEL_NAME", "gpt-4o-mini").strip() or "gpt-4o-mini"

    def chat(
        self,
        *,
        tenant_id: str,
        message: str,
        user_id: Optional[str] = None,
        temperature: float = 0.7,
        trace_id: Optional[str] = None,
        run_id: Optional[str] = None,
        parent_run_id: Optional[str] = None,
    ) -> dict[str, Any]:
        payload = {
            "provider": self._provider,
            "model": self._model,
            "temperature": temperature,
            "messages": [{"role": "user", "content": message}],
        }
        headers = {"X-Tenant-Id": str(tenant_id)}
        if user_id:
            headers["X-User-Id"] = str(user_id)
        if trace_id:
            headers["X-Trace-Id"] = str(trace_id)
        if run_id:
            headers["X-Run-Id"] = str(run_id)
        if parent_run_id:
            headers["X-Parent-Run-Id"] = str(parent_run_id)

        with httpx.Client(timeout=self._timeout) as client:
            resp = client.post(f"{self._base_url}/v1/models/chat", json=payload, headers=headers)
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {}
