from __future__ import annotations

from app.cache_store import AgentConfigCacheStore
from app.config_consumer import AgentConfigConsumer


def test_config_consumer_refreshes_cache_on_agent_config_update(monkeypatch):
    store = AgentConfigCacheStore("http://appbuilder:8030")
    consumer = AgentConfigConsumer(store)

    called = {}

    def fake_pull(*, tenant_id, agent_id, version=None):
        called["tenant_id"] = tenant_id
        called["agent_id"] = agent_id
        called["version"] = version
        data = {"agent_id": agent_id, "version": version or 1, "system_prompt": "hello"}
        store.set(tenant_id=tenant_id, agent_id=agent_id, version=version, config=data)
        return data

    monkeypatch.setattr(store, "pull_from_appbuilder", fake_pull)

    msg = {"type": "agent_published", "tenant_id": "t-1", "agent_id": "a-1", "version": 2}
    out = consumer.handle_message(msg)

    assert out["ok"] is True
    assert called["tenant_id"] == "t-1"
    assert called["agent_id"] == "a-1"
    assert called["version"] == 2
    cached = store.get(tenant_id="t-1", agent_id="a-1", version=2)
    assert cached is not None
    assert cached["version"] == 2


def test_cache_store_fallback_pull_when_cache_miss(monkeypatch):
    store = AgentConfigCacheStore("http://appbuilder:8030")

    def fake_pull(*, tenant_id, agent_id, version=None):
        data = {"agent_id": agent_id, "version": version or 3}
        store.set(tenant_id=tenant_id, agent_id=agent_id, version=version, config=data)
        return data

    monkeypatch.setattr(store, "pull_from_appbuilder", fake_pull)

    data = store.get_or_pull(tenant_id="t-9", agent_id="a-9", version=3)
    assert data["agent_id"] == "a-9"
    assert data["version"] == 3
