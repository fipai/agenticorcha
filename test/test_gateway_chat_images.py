"""Gateway validation for /api/chat image_urls."""

from __future__ import annotations

import unittest

from agent_gateway import create_app
from model_config import load_models
from langgraph.checkpoint.memory import MemorySaver


class TestDemoGatewayChatImages(unittest.TestCase):
    def setUp(self) -> None:
        self.app = create_app(
            models=load_models(),
            checkpointer=MemorySaver(),
            stateless_users=True,
        )

    def _post_chat(self, payload: dict[str, object]) -> int:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.post("/api/chat", json=payload)
        return response.status_code

    def _base_payload(self, **overrides: object) -> dict[str, object]:
        payload: dict[str, object] = {
            "user_id": "gateway-user",
            "model_id": "default",
            "session_id": "s1",
            "message": "hello",
            "owned_skills": ["fast-search"],
            "selected_skills": ["fast-search"],
        }
        payload.update(overrides)
        return payload

    def test_accepts_image_urls(self) -> None:
        status = self._post_chat(
            self._base_payload(
                message="",
                image_urls=["https://example.com/a.png"],
            )
        )
        self.assertNotEqual(status, 422)

    def test_rejects_empty_message_and_images(self) -> None:
        status = self._post_chat(
            self._base_payload(
                message="",
                image_urls=[],
            )
        )
        self.assertEqual(status, 422)

    def test_rejects_invalid_image_scheme(self) -> None:
        status = self._post_chat(
            self._base_payload(
                message="",
                image_urls=["file:///tmp/a.png"],
            )
        )
        self.assertEqual(status, 422)


if __name__ == "__main__":
    unittest.main()
