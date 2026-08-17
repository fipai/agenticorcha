from __future__ import annotations

from typing import Any, Optional

import httpx


class AgentConfigCacheStore:
    """In-memory cache with AppBuilder pull fallback."""

    def __init__(self, appbuilder_base_url: str, timeout: float = 5.0) -> None:
        self._cache: dict[str, dict[str, Any]] = {}
        self._appbuilder_base_url = appbuilder_base_url.rstrip("/")
        self._timeout = timeout

    @staticmethod
    def _cache_key(tenant_id: str, agent_id: str, version: Optional[int] = None) -> str:
        ver = str(version) if version is not None else "latest"
        return f"{tenant_id}:{agent_id}:{ver}"

    def set(self, *, tenant_id: str, agent_id: str, config: dict[str, Any], version: Optional[int] = None) -> None:
        self._cache[self._cache_key(tenant_id, agent_id, version)] = dict(config or {})

    def get(self, *, tenant_id: str, agent_id: str, version: Optional[int] = None) -> Optional[dict[str, Any]]:
        key = self._cache_key(tenant_id, agent_id, version)
        value = self._cache.get(key)
        return dict(value) if isinstance(value, dict) else None

    def pull_from_appbuilder(self, *, tenant_id: str, agent_id: str, version: Optional[int] = None) -> dict[str, Any]:
        params: dict[str, Any] = {"tenant_id": tenant_id}
        if version is not None:
            params["version"] = version
        with httpx.Client(timeout=httpx.Timeout(self._timeout)) as client:
            resp = client.get(f"{self._appbuilder_base_url}/api/appbuilder/agents/{agent_id}", params=params)
            resp.raise_for_status()
            payload = resp.json()
            if not isinstance(payload, dict):
                payload = {}

        config = payload.get("config") if isinstance(payload.get("config"), dict) else payload
        self.set(tenant_id=tenant_id, agent_id=agent_id, version=version, config=config)
        return dict(config)

    def get_or_pull(self, *, tenant_id: str, agent_id: str, version: Optional[int] = None) -> dict[str, Any]:
        cached = self.get(tenant_id=tenant_id, agent_id=agent_id, version=version)
        if cached is not None:
            return cached
        return self.pull_from_appbuilder(tenant_id=tenant_id, agent_id=agent_id, version=version)
