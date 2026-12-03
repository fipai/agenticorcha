"""Tests for demo gateway HTTP API (no LLM)."""

from __future__ import annotations

import os
import unittest
import unittest.mock

from agent_gateway import create_app, chat_thread_id
from model_config import ModelConfig, load_models
from agent.user_registry import load_users
from langgraph.checkpoint.memory import MemorySaver

ADMIN_TOKEN = "test-internal-admin-token"


class TestDemoGatewayUsers(unittest.TestCase):
    def setUp(self) -> None:
        self.users = load_users()
        self.models = load_models()
        self.app = create_app(
            users=self.users,
            models=self.models,
            checkpointer=MemorySaver(),
        )

    def test_list_users(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/users")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertIn("users", data)
        ids = {user["user_id"] for user in data["users"]}
        self.assertEqual(ids, {"alice", "bob", "admin"})

    def test_list_models(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/models")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertIn("models", data)
        self.assertIn("default_model_id", data)
        ids = {model["model_id"] for model in data["models"]}
        self.assertIn("default", ids)

    def test_chat_accepts_unregistered_user_id(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            with client.stream(
                "POST",
                "/api/chat",
                json={
                    "user_id": "11111",
                    "model_id": "default",
                    "session_id": "s1",
                    "message": "hello",
                    "owned_skills": ["fast-search"],
                    "selected_skills": ["fast-search"],
                },
            ) as response:
                self.assertEqual(response.status_code, 200)
                self.assertIn("text/event-stream", response.headers.get("content-type", ""))

    def test_chat_invalid_selected_skills_400(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.post(
                "/api/chat",
                json={
                    "user_id": "alice",
                    "model_id": "default",
                    "session_id": "s1",
                    "message": "hello",
                    "owned_skills": ["generate-charts-skills"],
                    "selected_skills": ["not-owned-skill"],
                },
            )
        self.assertEqual(response.status_code, 400)

    def test_list_skills(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/skills")
        self.assertEqual(response.status_code, 200)
        self.assertIn("skills", response.json())

    def test_reload_config(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with unittest.mock.patch.dict(
            os.environ,
            {"AGENTICORCHA_INTERNAL_ADMIN_TOKEN": ADMIN_TOKEN},
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/api/admin/reload-config",
                    headers={"Authorization": f"Bearer {ADMIN_TOKEN}"},
                )
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertIn("users", data)
        self.assertIn("skills", data)

    def test_chat_unknown_model_404(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.post(
                "/api/chat",
                json={
                    "user_id": "alice",
                    "model_id": "unknown-model",
                    "session_id": "s1",
                    "message": "hello",
                    "owned_skills": ["fast-search"],
                    "selected_skills": ["fast-search"],
                },
            )
        self.assertEqual(response.status_code, 404)

    def test_chat_thread_id_shared_across_models(self) -> None:
        self.assertEqual(
            chat_thread_id("alice", "sess-1", "default"),
            "alice:sess-1",
        )
        self.assertEqual(
            chat_thread_id("alice", "sess-1", "alt"),
            "alice:sess-1",
        )

    def test_session_info_memory_injected(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.get("/api/session-info")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["backend"], "memory")
        self.assertEqual(data["thread_id_format"], "{user_id}:{session_id}")


if __name__ == "__main__":
    unittest.main()
