"""Tests for execute result current-time footer."""

from __future__ import annotations

import unittest
from datetime import datetime, timezone
import base64
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path
from unittest.mock import patch

from deepagents.backends.protocol import ExecuteResponse, ReadResult
from local_command_sandbox import (
    LocalCommandSandbox,
    _build_execute_analyzer_command,
    _build_execute_capture_command,
    _build_execute_managed_command,
    _build_execute_read_and_cleanup_command,
    _parse_execute_output_meta,
    append_current_time_footer,
    current_time_tool_footer,
    truncate_execute_tool_output,
)
from shared.stream_log import StreamLog

PROJECT_ROOT = Path(__file__).resolve().parents[1]
EXECUTE_MANAGED_SCRIPT = PROJECT_ROOT / "sandbox_scripts" / "execute_managed.py"
MANAGED_TEST_PYTHON = sys.executable


def _managed_payload(**overrides) -> str:
    payload = {
        "command": "true",
        "stdout_path": "/tmp/stdout.txt",
        "stderr_path": "/tmp/stderr.txt",
        "max_chars": 1000,
        "max_lines": 300,
        "max_preview_chars": 4000,
        "meta_prefix": "__EXECUTE_OUTPUT_META__",
    }
    payload.update(overrides)
    return base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")


class CapturingSpillSandbox(LocalCommandSandbox):
    def __init__(self, *, spill_exit_code: int = 0) -> None:
        super().__init__(enable_proot=True)
        self.spill_exit_code = spill_exit_code
        self.execute_calls: list[tuple[str, dict[str, object]]] = []

    def execute(self, command: str, **kwargs) -> ExecuteResponse:
        self.execute_calls.append((command, kwargs))
        return ExecuteResponse(
            output="ok" if self.spill_exit_code == 0 else "failed",
            exit_code=self.spill_exit_code,
            truncated=False,
        )


class CleanupSandbox(LocalCommandSandbox):
    def __init__(self, stdout: str, stderr: str = "") -> None:
        super().__init__(enable_proot=True)
        self.stdout = stdout
        self.stderr = stderr

    def _read_and_cleanup_captured_execute_output(self, meta, *, user_id):
        del meta, user_id
        return self.stdout, self.stderr


class FakeReadSandbox(LocalCommandSandbox):
    def __init__(self, content: str, *, encoding: str = "utf-8") -> None:
        super().__init__()
        self.content = content
        self.encoding = encoding

    def _run_structured_backend_call(self, func):
        del func
        return ReadResult(
            file_data={
                "content": self.content,
                "encoding": self.encoding,
            }
        )


class TestExecuteTimeFooter(unittest.TestCase):
    def test_current_time_footer_uses_iso8601_seconds(self) -> None:
        now = datetime(2026, 6, 8, 17, 45, 30, tzinfo=timezone.utc)

        self.assertEqual(
            current_time_tool_footer(now),
            "当前时间：2026-06-08T17:45:30+00:00",
        )

    def test_append_current_time_footer_preserves_output(self) -> None:
        now = datetime(2026, 6, 8, 17, 45, 30, tzinfo=timezone.utc)

        self.assertEqual(
            append_current_time_footer("hello\n", now),
            "hello\n\n当前时间：2026-06-08T17:45:30+00:00",
        )

    def test_append_current_time_footer_can_reuse_footer(self) -> None:
        self.assertEqual(
            append_current_time_footer("hello", footer="Current time: fixed"),
            "hello\n\nCurrent time: fixed",
        )

    def test_execute_time_footer_only_for_streamed_execute(self) -> None:
        sandbox = LocalCommandSandbox()

        self.assertFalse(sandbox._execute_time_footer_enabled(should_stream=False))
        self.assertTrue(sandbox._execute_time_footer_enabled(should_stream=True))

    def test_structured_backend_call_suppresses_execute_time_footer(self) -> None:
        sandbox = LocalCommandSandbox(stream_output=True)

        def probe() -> bool:
            return sandbox._execute_time_footer_enabled(should_stream=True)

        self.assertFalse(sandbox._run_structured_backend_call(probe))
        self.assertTrue(sandbox._execute_time_footer_enabled(should_stream=True))

    def test_stream_log_execute_tracking_can_reset(self) -> None:
        sandbox = LocalCommandSandbox(
            stream_output=True,
            stream_log=StreamLog(write=lambda _text: None),
        )
        log = sandbox._active_stream_log()
        log.begin_execute_output()
        self.assertTrue(log.execute_output_was_streamed())

        log.reset_execute_output_tracking()

        self.assertFalse(log.execute_output_was_streamed())

    def test_truncate_execute_tool_output_keeps_head_and_tail(self) -> None:
        output = "A" * 20 + "\nTRACEBACK\n" + "B" * 20

        truncated = truncate_execute_tool_output(
            output,
            max_chars=20,
            head_chars=8,
            tail_chars=7,
        )

        self.assertIn("AAAAAAAA", truncated)
        self.assertIn("BBBBBBB", truncated)
        self.assertIn("Execute output truncated", truncated)
        self.assertNotIn("TRACEBACK", truncated)

    def test_execute_capture_command_limits_preview_and_writes_meta(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = str(Path(tmp) / "stdout.txt")
            stderr_path = str(Path(tmp) / "stderr.txt")
            command = _build_execute_capture_command(
                "python3 -c \"print('x' * 40000)\"",
                stdout_path=stdout_path,
                stderr_path=stderr_path,
                max_chars=1000,
                max_lines=300,
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                command,
                shell=True,
                executable="/bin/sh",
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            self.assertLess(len(result.stdout), 2000)
            self.assertIn("execute output preview truncated", result.stderr)
            meta_line = next(
                line
                for line in result.stdout.splitlines()
                if line.startswith("__EXECUTE_OUTPUT_META__")
            )
            meta = _parse_execute_output_meta(meta_line)
            self.assertIsNotNone(meta)
            assert meta is not None
            self.assertTrue(meta["preview_truncated"])
            self.assertGreater(meta["stdout_bytes"], 30000)
            self.assertGreater(Path(stdout_path).stat().st_size, 30000)

    def test_execute_managed_command_inlines_short_output_and_deletes_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.txt"
            stderr_path = Path(tmp) / "stderr.txt"
            payload = _managed_payload(
                command="python3 -c \"import sys; print('hello'); print('warn', file=sys.stderr)\"",
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                [MANAGED_TEST_PYTHON, str(EXECUTE_MANAGED_SCRIPT), payload],
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            meta = _parse_execute_output_meta(result.stdout.strip())
            self.assertIsNotNone(meta)
            assert meta is not None
            self.assertEqual(meta["mode"], "inline")
            self.assertEqual(meta["stdout"], "hello\n")
            self.assertEqual(meta["stderr"], "warn\n")
            self.assertFalse(stdout_path.exists())
            self.assertFalse(stderr_path.exists())

    def test_execute_managed_command_summarizes_large_json_and_keeps_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.json"
            stderr_path = Path(tmp) / "stderr.txt"
            payload = _managed_payload(
                command="python3 -c \"import json; print(json.dumps({'items':[{'name':'item','body':'x'*1000} for _ in range(50)]}))\"",
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
                max_chars=1000,
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                [MANAGED_TEST_PYTHON, str(EXECUTE_MANAGED_SCRIPT), payload],
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            meta = _parse_execute_output_meta(result.stdout.strip())
            self.assertIsNotNone(meta)
            assert meta is not None
            self.assertEqual(meta["mode"], "summary")
            self.assertEqual(meta["detected_type"], "json")
            self.assertIn("list[50]", meta["feature_preview"])
            self.assertIn('"item"', meta["feature_preview"])
            self.assertNotIn("x" * 100, meta["feature_preview"])
            self.assertTrue(stdout_path.exists())
            self.assertTrue(stderr_path.exists())

    def test_execute_managed_command_detects_large_base64_output(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.txt"
            stderr_path = Path(tmp) / "stderr.txt"
            payload = _managed_payload(
                command="python3 -c \"print('iVBORw0KGgo' + 'A' * 40000)\"",
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
                max_chars=1000,
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                [MANAGED_TEST_PYTHON, str(EXECUTE_MANAGED_SCRIPT), payload],
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            meta = _parse_execute_output_meta(result.stdout.strip())
            self.assertIsNotNone(meta)
            assert meta is not None
            self.assertEqual(meta["mode"], "summary")
            self.assertEqual(meta["detected_type"], "binary/base64")
            self.assertIn("base64-like", meta["feature_preview"])

    def test_execute_capture_disabled_when_sandbox_execute_managed_off(self) -> None:
        sandbox = LocalCommandSandbox(enable_proot=True)
        with patch.dict(os.environ, {"SANDBOX_EXECUTE_MANAGED": "0"}, clear=False):
            self.assertFalse(sandbox._execute_capture_enabled(user_id="alice"))
        self.assertTrue(sandbox._execute_capture_enabled(user_id="alice"))

    def test_execute_managed_command_uses_sandbox_script_path(self) -> None:
        command = _build_execute_managed_command(
            "echo hi",
            stdout_path="/tmp/stdout.txt",
            stderr_path="/tmp/stderr.txt",
        )

        self.assertIn("/var/sandbox_scripts/execute_managed.py", command)
        self.assertNotIn("python3 - <<'PY'", command)

    def test_execute_analyzer_command_summarizes_json_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.json"
            stderr_path = Path(tmp) / "stderr.txt"
            stdout_path.write_text(
                json.dumps(
                    {
                        "items": [
                            {"name": "item", "body": "x" * 1000, "count": 1},
                            "plain",
                            42,
                            {"nested": {"ok": True}},
                        ]
                    }
                ),
                encoding="utf-8",
            )
            stderr_path.write_text("", encoding="utf-8")
            command = _build_execute_analyzer_command(
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                command,
                shell=True,
                executable="/bin/sh",
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            analysis = json.loads(result.stdout)
            self.assertEqual(analysis["detected_type"], "json")
            self.assertIn("list[4]", analysis["feature_preview"])
            self.assertIn('"items"', analysis["feature_preview"])
            self.assertIn('"item"', analysis["feature_preview"])
            self.assertIn('"plain"', analysis["feature_preview"])
            self.assertIn("int", analysis["feature_preview"])
            self.assertIn('"nested"', analysis["feature_preview"])
            self.assertNotIn("x" * 100, analysis["feature_preview"])

    def test_execute_analyzer_marks_max_json_depth(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.json"
            stderr_path = Path(tmp) / "stderr.txt"
            stdout_path.write_text(
                json.dumps({"a": {"b": {"c": {"d": {"e": {"f": "too deep"}}}}}}),
                encoding="utf-8",
            )
            stderr_path.write_text("", encoding="utf-8")
            command = _build_execute_analyzer_command(
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                command,
                shell=True,
                executable="/bin/sh",
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            analysis = json.loads(result.stdout)
            self.assertIn("max_json_depth_reached", analysis["feature_preview"])
            self.assertNotIn('"..."', analysis["feature_preview"])

    def test_execute_read_and_cleanup_command_returns_contents_and_deletes_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            stdout_path = Path(tmp) / "stdout.txt"
            stderr_path = Path(tmp) / "stderr.txt"
            stdout_path.write_text("hello", encoding="utf-8")
            stderr_path.write_text("warn", encoding="utf-8")
            command = _build_execute_read_and_cleanup_command(
                stdout_path=str(stdout_path),
                stderr_path=str(stderr_path),
            )

            result = subprocess.run(  # noqa: S602 - test exercises shell wrapper
                command,
                shell=True,
                executable="/bin/sh",
                capture_output=True,
                text=True,
                check=False,
            )

            self.assertEqual(result.returncode, 0)
            data = json.loads(result.stdout)
            self.assertEqual(data["stdout"], "hello")
            self.assertEqual(data["stderr"], "warn")
            self.assertFalse(stdout_path.exists())
            self.assertFalse(stderr_path.exists())

    def test_short_captured_execute_output_is_returned_and_not_summarized(self) -> None:
        sandbox = CleanupSandbox("hello", "warn")
        output, truncated = sandbox._prepare_execute_tool_output(
            "short",
            user_id="alice",
            exit_code=0,
            current_time_footer=None,
        )
        self.assertEqual(output, "short")
        self.assertFalse(truncated)

        meta = {
            "stdout_path": "/tmp/stdout",
            "stderr_path": "/tmp/stderr",
            "stdout_bytes": 5,
            "stderr_bytes": 4,
            "stdout_lines": 1,
            "stderr_lines": 1,
            "preview_truncated": False,
            "exit_code": 0,
        }
        captured = sandbox._read_and_cleanup_captured_execute_output(
            meta,
            user_id="alice",
        )
        self.assertEqual(captured, ("hello", "warn"))

    def test_large_execute_output_spills_to_user_tmp(self) -> None:
        sandbox = CapturingSpillSandbox()
        output = "line\n" * 8000

        summary, truncated = sandbox._prepare_execute_tool_output(
            output,
            user_id="alice",
            exit_code=0,
            current_time_footer="Current time: fixed",
        )

        self.assertTrue(truncated)
        self.assertIn("Execute output is too large", summary)
        self.assertIn("Path: /tmp/execute-output-", summary)
        self.assertIn("Detected type: text", summary)
        self.assertIn("Current time: fixed", summary)
        self.assertEqual(len(sandbox.execute_calls), 1)
        _command, kwargs = sandbox.execute_calls[0]
        self.assertEqual(kwargs["user_id"], "alice")
        self.assertEqual(kwargs["visible_skills"], ())
        self.assertFalse(kwargs["stream"])

    def test_large_json_output_spills_with_shape_preview(self) -> None:
        sandbox = CapturingSpillSandbox()
        output = json.dumps(
            {
                "items": [{"name": "item", "body": "x" * 1000} for _ in range(200)],
                "metadata": {"source": "test", "count": 200},
            }
        )

        summary, truncated = sandbox._prepare_execute_tool_output(
            output,
            user_id="alice",
            exit_code=0,
            current_time_footer=None,
        )

        self.assertTrue(truncated)
        self.assertIn("Detected type: json", summary)
        self.assertIn('"items"', summary)
        self.assertIn("list[200]", summary)
        self.assertIn('"name"', summary)
        self.assertIn('"body"', summary)
        self.assertNotIn("x" * 100, summary)

    def test_large_markdown_output_spills_with_outline(self) -> None:
        sandbox = CapturingSpillSandbox()
        output = "# Title\n\n" + ("body\n" * 8000) + "\n## Details\n"

        summary, truncated = sandbox._prepare_execute_tool_output(
            output,
            user_id="alice",
            exit_code=0,
            current_time_footer=None,
        )

        self.assertTrue(truncated)
        self.assertIn("Detected type: markdown", summary)
        self.assertIn("- Title", summary)
        self.assertIn("  - Details", summary)

    def test_large_execute_output_without_user_falls_back_to_truncation(self) -> None:
        sandbox = LocalCommandSandbox()
        output = "A" * 40000 + "TAIL"

        summary, truncated = sandbox._prepare_execute_tool_output(
            output,
            user_id=None,
            exit_code=0,
            current_time_footer=None,
        )

        self.assertTrue(truncated)
        self.assertIn("Execute output truncated", summary)
        self.assertIn("TAIL", summary)
        self.assertNotIn("Path: /tmp/", summary)

    def test_structured_backend_call_suppresses_output_spill(self) -> None:
        sandbox = CapturingSpillSandbox()
        output = "A" * 40000

        summary, truncated = sandbox._run_structured_backend_call(
            lambda: sandbox._prepare_execute_tool_output(
                output,
                user_id="alice",
                exit_code=0,
                current_time_footer=None,
            )
        )

        self.assertFalse(truncated)
        self.assertEqual(summary, output)
        self.assertEqual(sandbox.execute_calls, [])

    def test_spill_failure_falls_back_to_truncation(self) -> None:
        sandbox = CapturingSpillSandbox(spill_exit_code=1)
        output = "A" * 40000 + "TAIL"

        summary, truncated = sandbox._prepare_execute_tool_output(
            output,
            user_id="alice",
            exit_code=0,
            current_time_footer=None,
        )

        self.assertTrue(truncated)
        self.assertIn("Execute output truncated", summary)
        self.assertIn("TAIL", summary)

    def test_large_read_result_is_summarized_without_spill(self) -> None:
        content = json.dumps(
            {
                "items": [{"name": "item", "body": "x" * 1000} for _ in range(200)],
                "metadata": {"source": "test"},
            }
        )
        sandbox = FakeReadSandbox(content)

        result = sandbox.read("/tmp/large.json", offset=10, limit=20)

        self.assertIsNone(result.error)
        assert result.file_data is not None
        summary = result.file_data["content"]
        self.assertIn("Read file output is too large", summary)
        self.assertIn("Path: /tmp/large.json", summary)
        self.assertIn("Detected type: json", summary)
        self.assertIn("Read window: offset=10, limit=20", summary)
        self.assertIn("list[200]", summary)
        self.assertNotIn("x" * 100, summary)
        self.assertEqual(result.file_data["encoding"], "utf-8")

    def test_small_read_result_is_returned_unchanged(self) -> None:
        sandbox = FakeReadSandbox("small")

        result = sandbox.read("/tmp/small.txt")

        self.assertIsNone(result.error)
        assert result.file_data is not None
        self.assertEqual(result.file_data["content"], "small")


if __name__ == "__main__":
    unittest.main()
