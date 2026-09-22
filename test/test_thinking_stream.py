"""Tests for reasoning/thinking extraction in agent stream."""

from __future__ import annotations

import unittest

from langchain_core.messages import AIMessageChunk

from agent_stream import _extract_reasoning_from_chunk, _extract_text


class TestThinkingStream(unittest.TestCase):
    def test_extract_reasoning_from_content_blocks(self) -> None:
        chunk = AIMessageChunk(
            content=[
                {"type": "reasoning", "text": "Let me think"},
                {"type": "text", "text": "Hello"},
            ]
        )
        self.assertEqual(_extract_reasoning_from_chunk(chunk), "Let me think")
        self.assertEqual(_extract_text(chunk.content), "Hello")

    def test_extract_reasoning_from_additional_kwargs(self) -> None:
        chunk = AIMessageChunk(
            content="",
            additional_kwargs={"reasoning_content": "chain of thought"},
        )
        self.assertEqual(_extract_reasoning_from_chunk(chunk), "chain of thought")

    def test_extract_reasoning_returns_empty_without_thinking(self) -> None:
        chunk = AIMessageChunk(content="plain answer")
        self.assertEqual(_extract_reasoning_from_chunk(chunk), "")


if __name__ == "__main__":
    unittest.main()
