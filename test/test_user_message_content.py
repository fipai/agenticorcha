"""Tests for multimodal user message helpers."""

from __future__ import annotations

import json
import unittest

from agent_stream import build_user_message_content, format_user_sse_payload
from agent_gateway import ChatRequest
from langchain_core.messages import HumanMessage
from session_history import (
    extract_message_image_urls,
    serialize_user_message_payload,
)


class TestBuildUserMessageContent(unittest.TestCase):
    def test_text_only_returns_string(self) -> None:
        self.assertEqual(build_user_message_content("hello", []), "hello")

    def test_with_images_returns_blocks(self) -> None:
        content = build_user_message_content(
            "describe",
            ["https://example.com/a.png", "https://example.com/b.jpg"],
        )
        self.assertIsInstance(content, list)
        self.assertEqual(content[0], {"type": "text", "text": "describe"})
        self.assertEqual(
            content[1],
            {"type": "image_url", "image_url": {"url": "https://example.com/a.png"}},
        )
        self.assertEqual(
            content[2],
            {"type": "image_url", "image_url": {"url": "https://example.com/b.jpg"}},
        )

    def test_image_only_omits_text_block(self) -> None:
        content = build_user_message_content("", ["https://example.com/a.png"])
        self.assertEqual(
            content,
            [{"type": "image_url", "image_url": {"url": "https://example.com/a.png"}}],
        )


class TestFormatUserSsePayload(unittest.TestCase):
    def test_plain_text_without_images(self) -> None:
        self.assertEqual(format_user_sse_payload("hello", []), "hello")

    def test_json_with_images(self) -> None:
        payload = format_user_sse_payload(
            "look",
            ["https://example.com/a.png"],
        )
        data = json.loads(payload)
        self.assertEqual(data["text"], "look")
        self.assertEqual(data["image_urls"], ["https://example.com/a.png"])


class TestSessionHistoryUserPayload(unittest.TestCase):
    def test_extract_image_urls_from_human_message(self) -> None:
        message = HumanMessage(
            content=[
                {"type": "text", "text": "hi"},
                {"type": "image_url", "image_url": {"url": "https://example.com/x.png"}},
            ]
        )
        self.assertEqual(
            extract_message_image_urls(message),
            ["https://example.com/x.png"],
        )
        payload = serialize_user_message_payload(message)
        data = json.loads(payload)
        self.assertEqual(data["text"], "hi")
        self.assertEqual(data["image_urls"], ["https://example.com/x.png"])


class TestChatRequestImageValidation(unittest.TestCase):
    def _base_payload(self, **overrides: object) -> dict[str, object]:
        payload: dict[str, object] = {
            "user_id": "alice",
            "session_id": "s1",
            "model_id": "default",
            "message": "",
            "owned_skills": ["fast-search"],
            "selected_skills": [],
            "image_urls": [],
        }
        payload.update(overrides)
        return payload

    def test_requires_message_or_images(self) -> None:
        with self.assertRaises(ValueError):
            ChatRequest.model_validate(self._base_payload())

    def test_accepts_images_only(self) -> None:
        body = ChatRequest.model_validate(
            self._base_payload(
                image_urls=["https://example.com/a.png"],
            )
        )
        self.assertEqual(body.message, "")
        self.assertEqual(body.image_urls, ["https://example.com/a.png"])

    def test_normalizes_and_deduplicates_urls(self) -> None:
        body = ChatRequest.model_validate(
            self._base_payload(
                message="  hi  ",
                image_urls=[
                    " https://example.com/a.png ",
                    "https://example.com/a.png",
                    "https://example.com/b.png",
                ],
            )
        )
        self.assertEqual(body.message, "hi")
        self.assertEqual(
            body.image_urls,
            ["https://example.com/a.png", "https://example.com/b.png"],
        )

    def test_rejects_invalid_scheme(self) -> None:
        with self.assertRaises(ValueError):
            ChatRequest.model_validate(
                self._base_payload(
                    image_urls=["ftp://example.com/a.png"],
                )
            )

    def test_rejects_too_many_urls(self) -> None:
        with self.assertRaises(ValueError):
            ChatRequest.model_validate(
                self._base_payload(
                    image_urls=[
                        "https://example.com/1.png",
                        "https://example.com/2.png",
                        "https://example.com/3.png",
                        "https://example.com/4.png",
                        "https://example.com/5.png",
                    ],
                )
            )


if __name__ == "__main__":
    unittest.main()
