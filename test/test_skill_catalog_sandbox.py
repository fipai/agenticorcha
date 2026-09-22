"""Tests for sandbox skill catalog listing."""

from __future__ import annotations

import unittest
from types import SimpleNamespace
from unittest.mock import MagicMock

from skill_catalog import (
    SandboxSkillCatalogError,
    list_sandbox_skill_names,
    parse_ls_skill_names,
)


class TestSkillCatalogSandbox(unittest.TestCase):
    def test_parse_ls_skill_names(self) -> None:
        output = "fast-search\n\nupload\n.hidden\n"
        self.assertEqual(parse_ls_skill_names(output), ["fast-search", "upload"])

    def test_list_sandbox_skill_names(self) -> None:
        sandbox = MagicMock()
        sandbox.execute.return_value = SimpleNamespace(
            exit_code=0,
            output="upload\nfast-search\n",
        )
        self.assertEqual(
            list_sandbox_skill_names(sandbox),
            ["fast-search", "upload"],
        )
        sandbox.execute.assert_called_once_with("ls -1 /app/skills", stream=False)

    def test_list_sandbox_skill_names_unavailable(self) -> None:
        from local_command_sandbox import SANDBOX_UNAVAILABLE_EXIT_CODE

        sandbox = MagicMock()
        sandbox.execute.return_value = SimpleNamespace(
            exit_code=SANDBOX_UNAVAILABLE_EXIT_CODE,
            output="SANDBOX_UNAVAILABLE",
        )
        with self.assertRaises(SandboxSkillCatalogError):
            list_sandbox_skill_names(sandbox)

    def test_list_sandbox_skill_names_command_failed(self) -> None:
        sandbox = MagicMock()
        sandbox.execute.return_value = SimpleNamespace(
            exit_code=2,
            output="ls: cannot access",
        )
        with self.assertRaisesRegex(SandboxSkillCatalogError, "failed"):
            list_sandbox_skill_names(sandbox)


if __name__ == "__main__":
    unittest.main()
