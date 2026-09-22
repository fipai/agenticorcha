"""Tests for bounded stdout capture without large joins."""

from __future__ import annotations

import unittest

from local_command_sandbox import (
    MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    _StdoutStreamCapture,
)


class TestStdoutStreamCapture(unittest.TestCase):
    def test_stays_inline_below_limit(self) -> None:
        capture = _StdoutStreamCapture(
            inline_limit=MAX_EXECUTE_TOOL_OUTPUT_CHARS,
            line_join=False,
        )
        capture.append("hello\n")
        self.assertFalse(capture.spill_mode)
        self.assertEqual(capture.inline_text(), "hello\n")
        self.assertEqual(capture.char_count, 6)

    def test_promotes_to_spill_without_huge_parts_list(self) -> None:
        inline_limit = 100
        capture = _StdoutStreamCapture(inline_limit=inline_limit, line_join=False)
        chunk = "x" * 40
        for _ in range(10):
            capture.append(chunk)
        self.assertTrue(capture.spill_mode)
        self.assertEqual(capture.parts, [])
        spill_bytes = capture.read_spill_bytes()
        self.assertEqual(len(spill_bytes), 400)
        self.assertEqual(capture.char_count, 400)
        capture.cleanup()

    def test_scan_buffers_track_head_and_tail(self) -> None:
        capture = _StdoutStreamCapture(inline_limit=50, line_join=False)
        capture.append("START\n")
        capture.append("tail-marker\n", store=False)
        self.assertIn("START", capture.scan_head)
        self.assertIn("tail-marker", capture.scan_tail)
        self.assertEqual(capture.line_count, 2)


if __name__ == "__main__":
    unittest.main()
