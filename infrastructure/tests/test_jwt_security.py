from __future__ import annotations

import pytest

from app.jwt_auth import JWTHandler


def test_jwt_handler_rejects_default_secret_in_production(monkeypatch):
    monkeypatch.setenv("APP_ENV", "production")
    monkeypatch.setenv("JWT_SECRET", "agenticorcha-secret-key-2026")
    with pytest.raises(RuntimeError):
        JWTHandler()


def test_jwt_handler_rejects_short_secret_in_production(monkeypatch):
    monkeypatch.setenv("APP_ENV", "production")
    monkeypatch.setenv("JWT_SECRET", "short-secret")
    with pytest.raises(RuntimeError):
        JWTHandler()


def test_jwt_handler_accepts_strong_secret_in_production(monkeypatch):
    monkeypatch.setenv("APP_ENV", "production")
    monkeypatch.setenv("JWT_SECRET", "prod-secret-with-minimum-length-32chars")
    handler = JWTHandler()
    token = handler.create_token("u1", "t1", ["admin"], ["agenticorcha"])
    assert isinstance(token, str)
    assert token.count(".") == 2
