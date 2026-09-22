"""Tests for agent drain state and admin endpoints."""

from __future__ import annotations

import os
import unittest
from unittest.mock import patch

from agent_gateway import INTERNAL_ADMIN_TOKEN_ENV, create_app
from model_config import load_models
from langgraph.checkpoint.memory import MemorySaver


class TestAgentDrain(unittest.TestCase):
    def setUp(self) -> None:
        self.app = create_app(
            models=load_models(),
            checkpointer=MemorySaver(),
            stateless_users=True,
        )

    def test_drain_admin_requires_internal_token(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with patch.dict(os.environ, {INTERNAL_ADMIN_TOKEN_ENV: "internal"}, clear=False):
            with TestClient(self.app) as client:
                response = client.post("/api/admin/drain/start")

        self.assertEqual(response.status_code, 401)

    def test_drain_status_and_readyz(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        headers = {"Authorization": "Bearer internal"}
        with patch.dict(os.environ, {INTERNAL_ADMIN_TOKEN_ENV: "internal"}, clear=False):
            with TestClient(self.app) as client:
                start = client.post("/api/admin/drain/start", headers=headers)
                ready = client.get("/readyz")
                status = client.get("/api/admin/drain/status", headers=headers)
                stop = client.post("/api/admin/drain/stop", headers=headers)
                ready_after = client.get("/readyz")

        self.assertEqual(start.status_code, 200)
        self.assertTrue(start.json()["draining"])
        self.assertEqual(ready.status_code, 503)
        self.assertEqual(status.json()["inflight_count"], 0)
        self.assertFalse(stop.json()["draining"])
        self.assertEqual(ready_after.status_code, 200)

    def test_business_request_rejected_while_draining(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        headers = {"Authorization": "Bearer internal"}
        payload = {
            "user_id": "gateway-user",
            "model_id": "default",
            "session_id": "s1",
            "message": "hello",
            "owned_skills": ["fast-search"],
            "selected_skills": ["fast-search"],
        }
        with patch.dict(os.environ, {INTERNAL_ADMIN_TOKEN_ENV: "internal"}, clear=False):
            with TestClient(self.app) as client:
                client.post("/api/admin/drain/start", headers=headers)
                response = client.post("/api/chat", json=payload)

        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.json()["detail"], "service is draining")


if __name__ == "__main__":
    unittest.main()
