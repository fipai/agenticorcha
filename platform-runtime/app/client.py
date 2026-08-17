from __future__ import annotations

from typing import Any, Optional

import httpx


class RuntimeContractClient:
    """Contract-based client for runtime <-> compatibility adapter HTTP interactions."""

    def __init__(self, adapter_base_url: str, timeout: float = 120.0):
        self._base = adapter_base_url.rstrip("/")
        self._timeout = httpx.Timeout(timeout)

    def _platform_base(self) -> str:
        return self._base if self._base.endswith("/api/v1") else f"{self._base}/api/v1"

    def _platform_url(self, path: str) -> str:
        return f"{self._platform_base()}{path}"

    def execute_chat(self, *, tenant_id: str, payload: dict[str, Any], lineage_headers: dict[str, str] | None = None) -> dict[str, Any]:
        headers = {"X-Tenant-Id": str(tenant_id)}
        if lineage_headers:
            headers.update(lineage_headers)
        with httpx.Client(timeout=self._timeout) as client:
            resp = client.post(self._platform_url("/platform/runtime/execute/"), json=payload, headers=headers)
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {}

    def dispatch_trigger(
        self,
        *,
        tenant_id: str,
        payload: dict[str, Any],
        authorization: Optional[str] = None,
        lineage_headers: dict[str, str] | None = None,
    ) -> dict[str, Any]:
        headers = {"X-Tenant-Id": str(tenant_id)}
        if authorization:
            headers["Authorization"] = authorization
        if lineage_headers:
            headers.update(lineage_headers)
        with httpx.Client(timeout=self._timeout) as client:
            resp = client.post(self._platform_url("/platform/triggers/dispatch/"), json=payload, headers=headers)
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {}

    def list_tasks(
        self,
        *,
        tenant_id: str,
        ordering: Optional[str] = None,
        status: Optional[str] = None,
        task_type: Optional[str] = None,
        authorization: Optional[str] = None,
    ) -> dict[str, Any]:
        params: dict[str, str] = {}
        if ordering:
            params["ordering"] = ordering
        if status:
            params["status"] = status
        if task_type:
            params["task_type"] = task_type
        headers = {"X-Tenant-Id": str(tenant_id)}
        if authorization:
            headers["Authorization"] = authorization
        with httpx.Client(timeout=self._timeout) as client:
            resp = client.get(self._platform_url("/platform/tasks/"), params=params or None, headers=headers)
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {"count": 0, "results": []}

    def get_task_detail(self, *, tenant_id: str, task_id: str, authorization: Optional[str] = None) -> dict[str, Any]:
        headers = {"X-Tenant-Id": str(tenant_id)}
        if authorization:
            headers["Authorization"] = authorization
        with httpx.Client(timeout=self._timeout) as client:
            resp = client.get(self._platform_url(f"/platform/tasks/{task_id}/"), headers=headers)
            if resp.status_code == 404:
                raise LookupError("task not found")
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {}

    def execute_task(self, *, tenant_id: str, task_id: str, authorization: Optional[str] = None) -> dict[str, Any]:
        headers = {"X-Tenant-Id": str(tenant_id)}
        if authorization:
            headers["Authorization"] = authorization
        with httpx.Client(timeout=self._timeout) as client:
            resp = client.post(self._platform_url(f"/platform/tasks/{task_id}/execute/"), headers=headers)
            if resp.status_code == 404:
                raise LookupError("task not found")
            resp.raise_for_status()
            data = resp.json()
            return data if isinstance(data, dict) else {}

    def health_check(self) -> str:
        with httpx.Client(timeout=httpx.Timeout(5.0)) as client:
            resp = client.get(self._platform_url("/platform/runtime/health/"))
            return "ok" if resp.status_code < 400 else "error"
