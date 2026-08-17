from __future__ import annotations

from fastapi.testclient import TestClient

from gateway.main import app
from gateway.settings import settings


class _DummyResp:
    status_code = 200
    content = b'{"ok": true}'
    headers = {}
    text = '{"ok": true}'

    @staticmethod
    def json():
        return {"ok": True}


def test_product_proxy_uses_configured_base_urls(monkeypatch):
    captured = {"urls": []}

    class _DummyClient:
        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc, tb):
            del exc_type, exc, tb
            return False

        async def request(self, method, url, params=None, content=None, headers=None):  # noqa: ANN001
            del method, params, content, headers
            captured["urls"].append(url)
            return _DummyResp()

    monkeypatch.setattr("gateway.api.product_proxy.httpx.AsyncClient", lambda timeout=60.0: _DummyClient())
    monkeypatch.setattr(settings, "orcha_proxy_base_url", "http://orcha-proxy:9000")
    monkeypatch.setattr(settings, "datacognis_proxy_base_url", "http://cognis-proxy:9100")
    monkeypatch.setattr(settings, "decisionops_proxy_base_url", "http://ops-proxy:9200")

    client = TestClient(app)
    r1 = client.get("/api/v1/agenticorcha/hello")
    r2 = client.get("/api/v1/datacognis/hello")
    r3 = client.get("/api/v1/decisionops/hello")

    assert r1.status_code == 200
    assert r2.status_code == 200
    assert r3.status_code == 200
    assert captured["urls"][0] == "http://orcha-proxy:9000/api/v1/hello"
    assert captured["urls"][1] == "http://cognis-proxy:9100/api/hello"
    assert captured["urls"][2] == "http://ops-proxy:9200/api/v1/hello"
