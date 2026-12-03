"""Stateless user mode: no users.json registry."""

from __future__ import annotations

import os
import unittest
import unittest.mock

from agent_gateway import create_app
from model_config import load_models
from langgraph.checkpoint.memory import MemorySaver

ADMIN_TOKEN = "test-internal-admin-token"


class TestGatewayStateless(unittest.TestCase):
    def setUp(self) -> None:
        self.app = create_app(
            models=load_models(),
            checkpointer=MemorySaver(),
            stateless_users=True,
        )

    def test_list_users_disabled(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/users")
        self.assertEqual(response.status_code, 404)

    def test_chat_accepts_unknown_user_id(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.post(
                "/api/chat",
                json={
                    "user_id": "gateway-user-42",
                    "model_id": "default",
                    "session_id": "s1",
                    "message": "hello",
                    "owned_skills": ["fast-search"],
                    "selected_skills": ["fast-search"],
                },
            )
        self.assertNotEqual(response.status_code, 404)

    def test_session_info_stateless(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/session-info")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["user_registry"], "none")
        self.assertEqual(data["stateless_users"], "true")

    def test_reload_config_skips_users(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with unittest.mock.patch.dict(
            os.environ,
            {"AGENTICORCHA_INTERNAL_ADMIN_TOKEN": ADMIN_TOKEN},
        ):
            with unittest.mock.patch(
                "agent_gateway.try_load_users",
                return_value=None,
            ):
                with TestClient(self.app) as client:
                    response = client.post(
                        "/api/admin/reload-config",
                        headers={"Authorization": f"Bearer {ADMIN_TOKEN}"},
                    )
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data.get("stateless_users"))
        self.assertNotIn("users", data)


if __name__ == "__main__":
    unittest.main()
