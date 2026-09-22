"""Tests for unified read/execute output limits."""

from __future__ import annotations

import unittest

import filesystem_limits  # noqa: F401 - apply deepagents patch
import deepagents.middleware.filesystem as fs_mw

from filesystem_limits import GLOB_TIMEOUT_SECONDS
from local_command_sandbox import (
    EXECUTE_OUTPUT_PREVIEW_MAX_LINES,
    MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    MAX_TOOL_OUTPUT_LINES,
)


class TestFilesystemLimits(unittest.TestCase):
    def test_shared_line_and_char_limits(self) -> None:
        self.assertEqual(MAX_TOOL_OUTPUT_LINES, 2000)
        self.assertEqual(EXECUTE_OUTPUT_PREVIEW_MAX_LINES, 2000)
        self.assertEqual(MAX_EXECUTE_TOOL_OUTPUT_CHARS, 30000)

    def test_deepagents_read_file_default_limit_matches(self) -> None:
        self.assertEqual(fs_mw.DEFAULT_READ_LIMIT, MAX_TOOL_OUTPUT_LINES)
        self.assertEqual(
            fs_mw.ReadFileSchema.model_fields["limit"].default,
            MAX_TOOL_OUTPUT_LINES,
        )
        self.assertEqual(
            fs_mw.ReadFileSchema(file_path="/tmp/example.txt").limit,
            MAX_TOOL_OUTPUT_LINES,
        )
        self.assertIn(
            f"reads up to {MAX_TOOL_OUTPUT_LINES} lines",
            fs_mw.READ_FILE_TOOL_DESCRIPTION,
        )

    def test_deepagents_glob_timeout_matches_project_default(self) -> None:
        self.assertEqual(fs_mw.GLOB_TIMEOUT, GLOB_TIMEOUT_SECONDS)
        self.assertEqual(GLOB_TIMEOUT_SECONDS, 5.0)
        self.assertIn(
            f"glob timed out after {GLOB_TIMEOUT_SECONDS}s",
            fs_mw._glob_timeout_message(),
        )


if __name__ == "__main__":
    unittest.main()
