from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app
from app.models_gateway import get_provider, MockProvider


def test_get_provider_default_mock():
    p = get_provider(None)
    assert isinstance(p, MockProvider)


def test_model_chat_mock():
    client = TestClient(app)
    resp = client.post(
        "/v1/models/chat",
        json={
            "provider": "mock",
            "model": "gpt-4o-mini",
            "messages": [{"role": "user", "content": "hello"}],
            "temperature": 0.2,
        },
        headers={"X-Tenant-Id": "1"},
    )
    assert resp.status_code == 200
    payload = resp.json()
    assert payload["provider"] == "mock"
    assert "usage" in payload
    assert "content" in payload


def test_model_chat_stream_contract():
    client = TestClient(app)
    with client.stream(
        "POST",
        "/v1/models/chat",
        json={
            "provider": "mock",
            "model": "gpt-4o-mini",
            "messages": [{"role": "user", "content": "stream this"}],
            "stream": True,
        },
        headers={"X-Tenant-Id": "1"},
    ) as resp:
        body = "".join(chunk for chunk in resp.iter_text())

    assert resp.status_code == 200
    assert "event: message" in body
    assert "event: usage" in body
    assert "event: done" in body
