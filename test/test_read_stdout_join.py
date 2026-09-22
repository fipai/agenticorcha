"""Tests for merging chunked read_file JSON stdout from execd."""

from __future__ import annotations

import asyncio
import base64
import json
import unittest
from pathlib import Path
from unittest.mock import patch

from deepagents.backends.protocol import ExecuteResponse
from deepagents.backends.sandbox import BaseSandbox

from local_command_sandbox import (
    LocalCommandSandbox,
    _parse_shell_read_output,
)

_REPO_ROOT = Path(__file__).resolve().parent.parent
_SAMPLE_FILE = _REPO_ROOT / "execute-output-20260615-023946-5639d8ec.stdout.txt"


class ChunkedStdoutSandbox(LocalCommandSandbox):
    """Simulate execd delivering one logical stdout line as multiple SSE chunks."""

    def __init__(self, stdout_chunks: list[str]) -> None:
        super().__init__()
        self._stdout_chunks = stdout_chunks

    def execute(self, command: str, **kwargs):  # noqa: ANN003
        del command, kwargs
        previous_join = self._stdout_line_join
        try:
            if previous_join:
                body = "\n".join(self._stdout_chunks)
            else:
                body = "".join(self._stdout_chunks)
            return ExecuteResponse(output=body, exit_code=0, truncated=False)
        finally:
            self._stdout_line_join = previous_join


class TestReadStdoutJoin(unittest.TestCase):
    def test_format_output_line_join_breaks_single_line_json(self) -> None:
        payload = json.dumps({"encoding": "utf-8", "content": "x" * 12000})
        chunks = [payload[i : i + 4096] for i in range(0, len(payload), 4096)]
        sandbox = LocalCommandSandbox()
        sandbox._stdout_line_join = True
        broken = sandbox._format_output(chunks, [])
        with self.assertRaises(json.JSONDecodeError):
            json.loads(broken)

    def test_format_output_contiguous_join_preserves_single_line_json(self) -> None:
        payload = json.dumps({"encoding": "utf-8", "content": "x" * 12000})
        chunks = [payload[i : i + 4096] for i in range(0, len(payload), 4096)]
        sandbox = LocalCommandSandbox()
        sandbox._stdout_line_join = False
        merged = sandbox._format_output(chunks, [])
        data = json.loads(merged)
        self.assertEqual(data["encoding"], "utf-8")
        self.assertEqual(len(data["content"]), 12000)

    def test_read_uses_line_join_for_chunked_shell_read(self) -> None:
        # Execd typically delivers one stdout line per SSE event.
        chunks = ["__READ_TEXT__\n", "---\n", "name: demo\n"]
        sandbox = ChunkedStdoutSandbox(chunks)

        with patch.object(
            ChunkedStdoutSandbox,
            "execute",
            wraps=sandbox.execute,
        ) as execute_mock:
            result = sandbox.read("/app/skills/sample/SKILL.md")

        self.assertIsNone(result.error, result.error)
        assert result.file_data is not None
        self.assertIn("name: demo", result.file_data["content"])
        self.assertGreaterEqual(execute_mock.call_count, 1)

    def test_aread_overrides_base_sandbox_async_json_read(self) -> None:
        self.assertIsNot(LocalCommandSandbox.aread, BaseSandbox.aread)

    def test_aread_uses_shell_read_path(self) -> None:
        chunks = ["__READ_TEXT__\n", "---\n", "name: demo\n"]
        sandbox = ChunkedStdoutSandbox(chunks)

        result = asyncio.run(sandbox.aread("/app/skills/sample/SKILL.md"))

        self.assertIsNone(result.error, result.error)
        assert result.file_data is not None
        self.assertIn("name: demo", result.file_data["content"])

    def test_als_overrides_base_sandbox_async_ls(self) -> None:
        self.assertIsNot(LocalCommandSandbox.als, BaseSandbox.als)

    def test_als_uses_shell_find_path(self) -> None:
        class LsCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)
                self.commands: list[str] = []

            def execute(self, command: str, **kwargs: object):
                self.commands.append(command)
                return ExecuteResponse(
                    output="/app/skills/fast-search\td\n",
                    exit_code=0,
                    truncated=False,
                )

        sandbox = LsCapturingSandbox()
        result = asyncio.run(sandbox.als("/app/skills"))
        self.assertIsNone(result.error)
        self.assertEqual(len(sandbox.commands), 1)
        self.assertIn("find ", sandbox.commands[0])
        self.assertNotIn("scandir", sandbox.commands[0])

    def test_aglob_overrides_base_sandbox_async_glob(self) -> None:
        self.assertIsNot(LocalCommandSandbox.aglob, BaseSandbox.aglob)

    def test_agrep_overrides_base_sandbox_async_grep(self) -> None:
        self.assertIsNot(LocalCommandSandbox.agrep, BaseSandbox.agrep)

    def test_structured_backend_call_restores_stdout_join_default(self) -> None:
        sandbox = LocalCommandSandbox()

        def probe() -> bool:
            return sandbox._stdout_line_join

        self.assertTrue(sandbox._stdout_line_join)
        self.assertFalse(
            sandbox._run_structured_backend_call(probe, stdout_line_join=False)
        )
        self.assertTrue(sandbox._stdout_line_join)

    def test_format_output_omits_stderr_for_structured_calls(self) -> None:
        payload = json.dumps({"encoding": "utf-8", "content": "ok"})
        sandbox = LocalCommandSandbox()
        sandbox._structured_backend_call = True
        sandbox._stdout_line_join = False
        merged = sandbox._format_output(
            [payload],
            ["proot warning: can't sanitize binding \"/app/skills/foo\": No such file"],
        )
        self.assertEqual(merged, payload)
        data = json.loads(merged)
        self.assertEqual(data["content"], "ok")

    def test_read_tolerates_proot_stderr_when_skill_only_in_workspace(self) -> None:
        sandbox = LocalCommandSandbox(enable_proot=True, user_id="1787394")
        path = "/workspace/skills/pig-price-query/SKILL.md"
        try:
            from skill_access import agent_request_scope
        except ImportError:
            self.skipTest("skill_access unavailable")
        with agent_request_scope(
            user_id="1787394",
            owned_skills=["pig-price-query"],
            selected_skills=["pig-price-query"],
        ):
            result = sandbox.read(path)
        if result.error and "No such file" in result.error:
            self.skipTest("pig-price-query workspace skill not present in sandbox")
        self.assertIsNone(result.error, result.error)
        assert result.file_data is not None
        self.assertIn("操作步骤", result.file_data["content"])


if __name__ == "__main__":
    unittest.main()
