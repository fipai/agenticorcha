"""Tests for optional gateway API token protection."""

from __future__ import annotations

import os
import unittest
from unittest.mock import patch

from agent_gateway import API_TOKEN_ENV, WEB_PASSWORD_ENV, WEB_USERNAME_ENV, create_app
from model_config import load_models
from agent.user_registry import load_users
from langgraph.checkpoint.memory import MemorySaver


class TestGatewayApiToken(unittest.TestCase):
    def setUp(self) -> None:
        self.app = create_app(
            users=load_users(),
            models=load_models(),
            checkpointer=MemorySaver(),
        )

    def test_unconfigured_token_keeps_api_compatible(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(os.environ, {API_TOKEN_ENV: ""}, clear=False),
            TestClient(self.app) as client,
        ):
            response = client.get("/api/models")

        self.assertEqual(response.status_code, 200)

    def test_auth_status_reports_login_enabled(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(
                os.environ,
                {
                    API_TOKEN_ENV: "secret",
                    WEB_USERNAME_ENV: "alice",
                    WEB_PASSWORD_ENV: "pw",
                },
                clear=False,
            ),
            TestClient(self.app) as client,
        ):
            response = client.get("/api/auth/status")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(
            response.json(),
            {"auth_required": True, "login_enabled": True},
        )

    def test_configured_token_rejects_missing_header(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(os.environ, {API_TOKEN_ENV: "secret"}, clear=False),
            TestClient(self.app) as client,
        ):
            response = client.get("/api/models")

        self.assertEqual(response.status_code, 401)

    def test_configured_token_rejects_legacy_gateway_header(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(os.environ, {API_TOKEN_ENV: "secret"}, clear=False),
            TestClient(self.app) as client,
        ):
            response = client.get(
                "/api/models",
                headers={"X-Orchestrator-Token": "secret"},
            )

        self.assertEqual(response.status_code, 401)

    def test_configured_token_accepts_bearer_header(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(os.environ, {API_TOKEN_ENV: "secret"}, clear=False),
            TestClient(self.app) as client,
        ):
            response = client.get(
                "/api/models",
                headers={"Authorization": "Bearer secret"},
            )

        self.assertEqual(response.status_code, 200)

    def test_login_returns_token_for_valid_credentials(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(
                os.environ,
                {
                    API_TOKEN_ENV: "secret",
                    WEB_USERNAME_ENV: "alice",
                    WEB_PASSWORD_ENV: "pw",
                },
                clear=False,
            ),
            TestClient(self.app) as client,
        ):
            response = client.post(
                "/api/auth/login",
                json={"username": "alice", "password": "pw"},
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["token"], "secret")

    def test_login_rejects_invalid_credentials(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(
                os.environ,
                {
                    API_TOKEN_ENV: "secret",
                    WEB_USERNAME_ENV: "alice",
                    WEB_PASSWORD_ENV: "pw",
                },
                clear=False,
            ),
            TestClient(self.app) as client,
        ):
            response = client.post(
                "/api/auth/login",
                json={"username": "alice", "password": "bad"},
            )

        self.assertEqual(response.status_code, 401)

    def test_login_requires_configured_credentials_when_token_enabled(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with (
            patch.dict(
                os.environ,
                {
                    API_TOKEN_ENV: "secret",
                    WEB_USERNAME_ENV: "",
                    WEB_PASSWORD_ENV: "",
                },
                clear=False,
            ),
            TestClient(self.app) as client,
        ):
            response = client.post(
                "/api/auth/login",
                json={"username": "alice", "password": "pw"},
            )

        self.assertEqual(response.status_code, 503)


if __name__ == "__main__":
    unittest.main()
