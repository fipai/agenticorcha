from __future__ import annotations

import json
import os
from typing import Any, Optional

from app.cache_store import AgentConfigCacheStore


class AgentConfigConsumer:
    """
    MQ consumer for topic/exchange `agent.config.update`.

    Message contract:
    {
      "type": "agent_published",
      "tenant_id": "t-1",
      "agent_id": "a-1",
      "version": 2,
      "timestamp": 1718000000
    }
    """

    def __init__(self, cache_store: AgentConfigCacheStore) -> None:
        self._cache = cache_store
        self.exchange = os.environ.get("RUNTIME_CONFIG_EXCHANGE", "agent.config.update")
        self.rabbitmq_url = os.environ.get("RABBITMQ_URL", "")

    def handle_message(self, raw_message: str | bytes | dict[str, Any]) -> dict[str, Any]:
        payload = self._decode_message(raw_message)
        msg_type = str(payload.get("type") or "").strip()
        tenant_id = str(payload.get("tenant_id") or "").strip()
        agent_id = str(payload.get("agent_id") or "").strip()
        version = payload.get("version")
        if not tenant_id or not agent_id:
            return {"ok": False, "reason": "missing tenant_id or agent_id"}
        if msg_type not in {"agent_published", "agent_config_updated", "trigger_updated"}:
            return {"ok": False, "reason": "unsupported message type"}
        ver_int: Optional[int] = int(version) if version is not None else None
        config = self._cache.pull_from_appbuilder(tenant_id=tenant_id, agent_id=agent_id, version=ver_int)
        return {"ok": True, "tenant_id": tenant_id, "agent_id": agent_id, "version": ver_int, "config": config}

    @staticmethod
    def _decode_message(raw_message: str | bytes | dict[str, Any]) -> dict[str, Any]:
        if isinstance(raw_message, dict):
            return raw_message
        if isinstance(raw_message, bytes):
            raw_message = raw_message.decode("utf-8")
        try:
            payload = json.loads(raw_message)
        except Exception:
            return {}
        return payload if isinstance(payload, dict) else {}
