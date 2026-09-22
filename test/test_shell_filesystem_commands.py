"""Unit tests for shell-based sandbox filesystem helpers."""

from __future__ import annotations

import base64
import json
import os
import unittest
from unittest.mock import MagicMock, patch

from deepagents.backends.protocol import ExecuteResponse, LsResult

from local_command_sandbox import (
    LocalCommandSandbox,
    _SHELL_UPLOAD_B64_CHUNK_CHARS,
    _glob_collect_via_ls,
    _glob_entry_matches_pattern,
    _glob_find_name_arg,
    _glob_requires_full_dir_walk,
    _glob_should_recurse_into_dir,
    _glob_should_use_find,
    _grep_include_arg,
    _is_broad_extension_glob_pattern,
    _is_recursive_literal_filename_glob,
    _iter_shell_upload_commands,
    _parse_grep_shell_output,
    _parse_shell_ls_output,
    _parse_shell_read_output,
    _prepare_glob_query,
    _resolve_glob_search_paths,
    _shell_broad_extension_glob_command,
    _shell_grep_command,
    _shell_ls_command,
    _shell_read_command,
    _shell_upload_command,
    deny_readonly_skills_write,
    normalize_filesystem_operation_error,
)


def _mock_httpx_stdout(lines: list[str]):
    mock_response = MagicMock()
    mock_response.status_code = 200
    mock_response.iter_lines.return_value = iter(lines)

    mock_stream_ctx = MagicMock()
    mock_stream_ctx.__enter__.return_value = mock_response
    mock_stream_ctx.__exit__.return_value = None

    mock_client = MagicMock()
    mock_client.__enter__.return_value.stream.return_value = mock_stream_ctx
    return patch("local_command_sandbox.httpx.Client", return_value=mock_client)


class TestShellUploadCommands(unittest.TestCase):
    def test_small_upload_uses_single_command(self) -> None:
        payload = base64.b64encode(b"hello").decode("ascii")
        commands = list(_iter_shell_upload_commands("/app/skills/sample.tar", payload))
        self.assertEqual(len(commands), 1)
        cmd, staging = commands[0]
        self.assertIsNone(staging)
        self.assertEqual(cmd, _shell_upload_command("/app/skills/sample.tar", payload))

    def test_large_upload_splits_into_chunks(self) -> None:
        raw = b"x" * (_SHELL_UPLOAD_B64_CHUNK_CHARS + 1)
        payload = base64.b64encode(raw).decode("ascii")
        commands = list(_iter_shell_upload_commands("/app/skills/big.tar", payload))
        self.assertGreater(len(commands), 2)
        init_cmd, init_staging = commands[0]
        self.assertIn(":>", init_cmd)
        self.assertIsNotNone(init_staging)
        assert init_staging is not None
        self.assertIn(init_staging, init_cmd)
        for cmd, staging in commands[1:-1]:
            self.assertIn("printf '%s'", cmd)
            self.assertIn(">>", cmd)
            self.assertEqual(staging, init_staging)
            self.assertLessEqual(
                len(cmd),
                _SHELL_UPLOAD_B64_CHUNK_CHARS + 256,
                "chunk command should stay within argv limits",
            )
        finalize_cmd, finalize_staging = commands[-1]
        self.assertIn("base64", finalize_cmd)
        self.assertIn("/app/skills/big.tar", finalize_cmd)
        self.assertEqual(finalize_staging, init_staging)

    def test_execute_shell_upload_runs_all_chunk_commands(self) -> None:
        raw = b"y" * (_SHELL_UPLOAD_B64_CHUNK_CHARS + 10)
        sandbox = LocalCommandSandbox(base_url="http://sandbox.test", enable_proot=False)
        calls: list[str] = []

        def fake_execute(command: str, **kwargs: object) -> ExecuteResponse:
            calls.append(command)
            return ExecuteResponse(output="", exit_code=0, truncated=False)

        sandbox.execute = fake_execute  # type: ignore[method-assign]
        payload = base64.b64encode(raw).decode("ascii")
        result = sandbox._execute_shell_upload("/app/skills/chunked.tar", payload)
        self.assertEqual(result.exit_code, 0)
        self.assertGreater(len(calls), 2)


class TestShellFilesystemCommands(unittest.TestCase):
    def test_ls_command_uses_find(self) -> None:
        cmd = _shell_ls_command("/app/skills")
        self.assertIn("find ", cmd)
        self.assertNotIn("python3", cmd)
        self.assertIn("/app/skills", cmd)

    def test_parse_shell_ls_output(self) -> None:
        output = "/app/skills/fast-search\td\n/app/skills/upload\tf\n"
        result = _parse_shell_ls_output("/app/skills", output)
        self.assertIsNone(result.error)
        assert result.entries is not None
        self.assertEqual(len(result.entries), 2)
        self.assertTrue(result.entries[0]["is_dir"])

    def test_glob_root_resolves_to_app_skills_and_workspace(self) -> None:
        paths, error = _resolve_glob_search_paths("/")
        self.assertIsNone(error)
        self.assertEqual(paths, ["/app/skills", "/workspace"])

    def test_glob_app_path_maps_to_app_skills(self) -> None:
        paths, error = _resolve_glob_search_paths("/app")
        self.assertIsNone(error)
        self.assertEqual(paths, ["/app/skills"])

    def test_glob_rejects_paths_outside_canonical_roots(self) -> None:
        paths, error = _resolve_glob_search_paths("/tmp")
        self.assertEqual(paths, [])
        assert error is not None
        self.assertIn("glob is limited to", error)
        self.assertIn("/app/skills", error)

    def test_grep_shell_command_limits_roots_and_excludes(self) -> None:
        cmd = _shell_grep_command("daily_guide", ["/app/skills", "/workspace"])
        self.assertIn("find /app/skills /workspace -type f", cmd)
        self.assertIn("! -path '*/__pycache__/*'", cmd)
        self.assertIn("! -path '*/node_modules/*'", cmd)
        self.assertIn("! -path '/workspace/skills/*'", cmd)
        self.assertNotIn("--include=", cmd)
        self.assertIn("grep -HnFZ", cmd)
        self.assertIn("head -n", cmd)

    def test_grep_shell_command_optional_glob_filter(self) -> None:
        cmd = _shell_grep_command(
            "daily_guide",
            ["/app/skills", "/workspace"],
            glob_filter="*.py",
        )
        self.assertIn("--include='*.py'", cmd)

    def test_grep_include_arg_strips_recursive_prefix(self) -> None:
        self.assertEqual(_grep_include_arg("**/*.py"), "--include='*.py'")
        self.assertEqual(_grep_include_arg("*.md"), "--include='*.md'")
        self.assertEqual(_grep_include_arg("**/scripts/*.py"), "")

    def test_parse_grep_shell_output(self) -> None:
        output = "/app/skills/foo.py\00012:print('daily_guide')\n"
        result = _parse_grep_shell_output(output, "/")
        self.assertIsNone(result.error)
        assert result.matches is not None
        self.assertEqual(result.matches[0]["path"], "/app/skills/foo.py")
        self.assertEqual(result.matches[0]["line"], 12)
        self.assertEqual(result.matches[0]["text"], "print('daily_guide')")

    def test_grep_rejects_paths_outside_canonical_roots(self) -> None:
        sandbox = LocalCommandSandbox(enable_proot=False)
        result = sandbox.grep("TODO", path="/tmp")
        self.assertIsNone(result.matches)
        assert result.error is not None
        self.assertIn("grep is limited to", result.error)

    def test_grep_defaults_to_canonical_roots(self) -> None:
        sandbox = LocalCommandSandbox(enable_proot=False)

        def fake_execute(command: str, **kwargs: object) -> ExecuteResponse:
            _ = kwargs
            self.assertIn("find /app/skills /workspace -type f", command)
            return ExecuteResponse(output="", exit_code=0, truncated=False)

        with patch.object(sandbox, "execute", side_effect=fake_execute):
            result = sandbox.grep("needle")
        self.assertEqual(result.matches, [])

    def test_broad_extension_glob_pattern_detection(self) -> None:
        self.assertTrue(_is_broad_extension_glob_pattern("**/*.xlsx"))
        self.assertTrue(_is_broad_extension_glob_pattern("*.xls"))
        self.assertFalse(_is_broad_extension_glob_pattern("**/skills/**/*.py"))
        self.assertFalse(_is_broad_extension_glob_pattern("**/*weather*"))
        self.assertFalse(_is_broad_extension_glob_pattern("**/daily_guide.py"))

    def test_recursive_literal_filename_glob_detection(self) -> None:
        self.assertTrue(_is_recursive_literal_filename_glob("**/daily_guide.py"))
        self.assertFalse(_is_recursive_literal_filename_glob("**/*.py"))
        self.assertFalse(_is_recursive_literal_filename_glob("**/scripts/daily_guide.py"))

    def test_recursive_literal_filename_uses_find(self) -> None:
        self.assertTrue(_glob_should_use_find("**/daily_guide.py"))
        self.assertEqual(_glob_find_name_arg("**/daily_guide.py"), "daily_guide.py")
        cmd = _shell_broad_extension_glob_command(
            ["/app/skills", "/workspace"],
            "**/daily_guide.py",
        )
        self.assertIn("-name daily_guide.py", cmd)

    def test_recursive_literal_filename_prepare_glob_query(self) -> None:
        paths, query_pattern = _prepare_glob_query(
            "**/daily_guide.py",
            ["/app/skills", "/workspace"],
        )
        self.assertEqual(paths, ["/app/skills", "/workspace"])
        self.assertEqual(query_pattern, "**/daily_guide.py")

    def test_recursive_literal_filename_glob_recurses_in_ls_walk(self) -> None:
        self.assertTrue(_glob_requires_full_dir_walk("**/daily_guide.py"))
        self.assertTrue(
            _glob_should_recurse_into_dir("**/daily_guide.py", "fast-search")
        )

    def test_glob_collect_finds_nested_literal_filename(self) -> None:
        def fake_ls(path: str) -> LsResult:
            if path == "/app/skills":
                return LsResult(
                    entries=[{"path": "/app/skills/fast-search", "is_dir": True}]
                )
            if path == "/app/skills/fast-search":
                return LsResult(
                    entries=[{"path": "/app/skills/fast-search/scripts", "is_dir": True}]
                )
            if path == "/app/skills/fast-search/scripts":
                return LsResult(
                    entries=[
                        {
                            "path": "/app/skills/fast-search/scripts/daily_guide.py",
                            "is_dir": False,
                        }
                    ]
                )
            return LsResult(entries=[])

        result = _glob_collect_via_ls(fake_ls, ["/app/skills"], "**/daily_guide.py")
        paths = [str(item["path"]) for item in result.matches or []]
        self.assertEqual(
            paths,
            ["/app/skills/fast-search/scripts/daily_guide.py"],
        )

    def test_broad_extension_glob_clamps_to_canonical_roots(self) -> None:
        paths, pattern = _prepare_glob_query("**/*.xlsx", ["/app/skills", "/workspace"])
        self.assertEqual(paths, ["/app/skills", "/workspace"])
        self.assertEqual(pattern, "**/*.xlsx")

    def test_glob_skills_pattern_narrows_search_roots(self) -> None:
        paths, pattern = _prepare_glob_query("**/skills/**", ["/app/skills", "/workspace"])
        self.assertEqual(paths, ["/app/skills", "/workspace/skills"])
        self.assertEqual(pattern, "**/*")

    def test_glob_weather_pattern_narrows_to_skills_tree(self) -> None:
        paths, pattern = _prepare_glob_query("**/weather/**", ["/app/skills", "/workspace"])
        self.assertEqual(paths, ["/app/skills/weather", "/workspace/weather"])
        self.assertEqual(pattern, "**/*")

    def test_glob_wildcard_name_uses_skills_not_whole_app(self) -> None:
        paths, pattern = _prepare_glob_query("**/*weather*", ["/app/skills", "/workspace"])
        self.assertEqual(paths, ["/app/skills", "/workspace"])
        self.assertEqual(pattern, "**/*weather*")

    def test_glob_entry_matches_pattern(self) -> None:
        root = "/app/skills"
        self.assertTrue(
            _glob_entry_matches_pattern(
                "**/*weather*",
                search_root=root,
                entry_path="/app/skills/weather-cn/SKILL.md",
            )
        )
        self.assertTrue(
            _glob_entry_matches_pattern(
                "**/*.md",
                search_root=root,
                entry_path="/app/skills/fast-search/SKILL.md",
            )
        )
        self.assertFalse(
            _glob_entry_matches_pattern(
                "**/*weather*",
                search_root=root,
                entry_path="/app/skills/fast-search/SKILL.md",
            )
        )

    def test_glob_skips_hidden_and_cache_dirs(self) -> None:
        self.assertFalse(_glob_should_recurse_into_dir("**/*weather*", ".cache"))
        self.assertFalse(_glob_should_recurse_into_dir("**/*weather*", ".config"))
        self.assertFalse(_glob_should_recurse_into_dir("**/*weather*", "__pycache__"))
        self.assertFalse(_glob_should_recurse_into_dir("**/*", "__pycache__"))
        self.assertTrue(_glob_should_recurse_into_dir("**/*weather*", "weather-cn"))
        self.assertTrue(_glob_should_recurse_into_dir("**/*", "reports"))

    def test_glob_collect_skips_workspace_skills_for_broad_extension_pattern(self) -> None:
        def fake_ls(path: str) -> LsResult:
            if path == "/workspace":
                return LsResult(
                    entries=[
                        {"path": "/workspace/skills", "is_dir": True},
                        {"path": "/workspace/report.xlsx", "is_dir": False},
                    ]
                )
            if path == "/workspace/skills":
                raise AssertionError("should not recurse into /workspace/skills for **/*.xlsx")
            return LsResult(entries=[])

        result = _glob_collect_via_ls(fake_ls, ["/workspace"], "**/*.xlsx")
        self.assertEqual(
            [item["path"] for item in result.matches or []],
            ["/workspace/report.xlsx"],
        )

    def test_glob_collect_skips_pycache_entries(self) -> None:
        listing = {
            "/app/skills": [
                ("/app/skills/sample", True),
            ],
            "/app/skills/sample": [
                ("/app/skills/sample/__pycache__", True),
                ("/app/skills/sample/run.py", False),
            ],
        }

        def fake_ls(path: str) -> LsResult:
            entries = [
                {"path": entry_path, "is_dir": is_dir}
                for entry_path, is_dir in listing.get(path, [])
            ]
            return LsResult(entries=entries)

        result = _glob_collect_via_ls(fake_ls, ["/app/skills"], "**/*")
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, ["/app/skills/sample", "/app/skills/sample/run.py"])
        self.assertTrue(all("__pycache__" not in path for path in paths))

    def test_glob_collect_via_ls_walks_directories(self) -> None:
        listing = {
            "/app/skills": [
                ("/app/skills/weather-cn", True),
                ("/app/skills/fast-search", True),
            ],
            "/app/skills/weather-cn": [
                ("/app/skills/weather-cn/SKILL.md", False),
            ],
            "/app/skills/fast-search": [
                ("/app/skills/fast-search/SKILL.md", False),
            ],
        }

        def fake_ls(path: str) -> LsResult:
            entries = [
                {"path": entry_path, "is_dir": is_dir}
                for entry_path, is_dir in listing.get(path, [])
            ]
            return LsResult(entries=entries)

        result = _glob_collect_via_ls(fake_ls, ["/app/skills"], "**/*weather*")
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, ["/app/skills/weather-cn", "/app/skills/weather-cn/SKILL.md"])

    def test_read_command_uses_sed_not_python(self) -> None:
        cmd = _shell_read_command("/app/skills/foo/SKILL.md", 0, 100)
        self.assertIn("sed -n", cmd)
        # Text-suffix paths may use a tiny python UTF-8 decode check, but paging
        # must still be sed (not a python content reader).
        self.assertNotIn("python3 -c \"", cmd)
        self.assertIn('decode("utf-8")', cmd)
        self.assertIn("sed -n '1,100p'", cmd)

    def test_parse_shell_read_text_output(self) -> None:
        output = "__READ_TEXT__\nline one\nline two\n"
        result = _parse_shell_read_output("/tmp/x.txt", output)
        self.assertIsNone(result.error)
        assert result.file_data is not None
        self.assertEqual(result.file_data["content"], "line one\nline two")
        self.assertEqual(result.file_data["encoding"], "utf-8")

    def test_parse_shell_read_text_output_without_marker_newline(self) -> None:
        output = "__READ_TEXT__line one\nline two\n"
        result = _parse_shell_read_output("/tmp/x.txt", output)
        self.assertIsNone(result.error)
        assert result.file_data is not None
        self.assertEqual(result.file_data["content"], "line one\nline two")

    def test_parse_shell_read_rejects_unmarked_json_output(self) -> None:
        payload = json.dumps({"encoding": "utf-8", "content": "hello"})
        result = _parse_shell_read_output("/tmp/x.txt", payload)
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIn("unexpected server response", result.error)

    def test_parse_shell_read_base64_output(self) -> None:
        payload = base64.b64encode(b"\x00\xffbinary").decode("ascii")
        output = f"__READ_B64__\n{payload}\n"
        result = _parse_shell_read_output("/tmp/response.bin", output)
        self.assertIsNone(result.error)
        assert result.file_data is not None
        self.assertEqual(result.file_data["encoding"], "base64")
        self.assertEqual(result.file_data["content"], payload)

    def test_parse_shell_read_non_utf8_text_error(self) -> None:
        result = _parse_shell_read_output(
            "/tmp/runtime/response.json",
            "__READ_ERR__:non_utf8_text\n",
        )
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIn("文件编码错误，已拦截请求", result.error)
        self.assertIn("请勿再次", result.error)

    def test_shell_read_command_text_suffix_avoids_base64_branch(self) -> None:
        cmd = _shell_read_command("/tmp/runtime/response.json", 0, 100)
        self.assertIn("non_utf8_text", cmd)
        self.assertIn("decode(\"utf-8\")", cmd)
        self.assertNotIn("__READ_B64__", cmd)

    def test_shell_read_command_non_text_keeps_base64_branch(self) -> None:
        cmd = _shell_read_command("/tmp/payload.bin", 0, 100)
        self.assertIn("__READ_B64__", cmd)
        self.assertNotIn("non_utf8_text", cmd)

    def test_sandbox_read_intercepts_non_image_base64(self) -> None:
        class ReadCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)

            def execute(self, command: str, **kwargs: object):
                payload = base64.b64encode(b"\x00not-json").decode("ascii")
                return ExecuteResponse(
                    output=f"__READ_B64__\n{payload}\n",
                    exit_code=0,
                    truncated=False,
                )

        sandbox = ReadCapturingSandbox()
        path = "/tmp/runtime/query-demo/response_20260721.json"
        result = sandbox.read(path)
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIsNone(result.file_data)
        self.assertIn("文件编码错误，已拦截请求", result.error)
        self.assertIn("请勿再次", result.error)
        self.assertIn(path, result.error)

    def test_sandbox_aread_intercepts_non_image_base64(self) -> None:
        import asyncio

        class ReadCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)

            def execute(self, command: str, **kwargs: object):
                payload = base64.b64encode(b"\x00not-json").decode("ascii")
                return ExecuteResponse(
                    output=f"__READ_B64__\n{payload}\n",
                    exit_code=0,
                    truncated=False,
                )

        sandbox = ReadCapturingSandbox()
        path = "/tmp/runtime/query-demo/response_async.json"
        result = asyncio.run(sandbox.aread(path))
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIsNone(result.file_data)
        self.assertIn("文件编码错误，已拦截请求", result.error)
        self.assertIn(path, result.error)

    def test_sandbox_ls_delegates_to_find(self) -> None:
        class LsCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)
                self.commands: list[str] = []

            def execute(self, command: str, **kwargs: object):
                from deepagents.backends.protocol import ExecuteResponse

                self.commands.append(command)
                return ExecuteResponse(
                    output="/app/skills/fast-search\td\n",
                    exit_code=0,
                    truncated=False,
                )

        sandbox = LsCapturingSandbox()
        result = sandbox.ls("/app/skills")
        self.assertIsNone(result.error)
        self.assertEqual(len(sandbox.commands), 1)
        self.assertIn("find ", sandbox.commands[0])
        assert result.entries is not None
        self.assertEqual(result.entries[0]["path"], "/app/skills/fast-search")

    def test_broad_extension_glob_command_uses_find_on_canonical_roots(self) -> None:
        cmd = _shell_broad_extension_glob_command(
            ["/app/skills", "/workspace"],
            "**/*.xlsx",
        )
        self.assertIn("find /app/skills /workspace", cmd)
        self.assertIn("-name '*.xlsx'", cmd)
        self.assertIn("! -path '/workspace/skills/*'", cmd)

    def test_sandbox_broad_extension_aglob_uses_find_not_python_glob(self) -> None:
        class GlobCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)
                self.commands: list[str] = []

            def execute(self, command: str, **kwargs: object):
                from deepagents.backends.protocol import ExecuteResponse

                self.commands.append(command)
                if "import glob" in command:
                    raise AssertionError(f"aglob should not use BaseSandbox python glob: {command[:120]}")
                return ExecuteResponse(output="", exit_code=0, truncated=False)

        async def run() -> None:
            sandbox = GlobCapturingSandbox()
            result = await sandbox.aglob("**/*.xlsx")
            self.assertIsNone(result.error)
            self.assertEqual(len(sandbox.commands), 1)
            self.assertIn("find ", sandbox.commands[0])
            self.assertIn("-name '*.xlsx'", sandbox.commands[0])

        import asyncio

        asyncio.run(run())

    def test_sandbox_broad_extension_glob_uses_find_not_ls_walk(self) -> None:
        class GlobCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)
                self.ls_paths: list[str] = []
                self.commands: list[str] = []

            def ls(self, path: str) -> LsResult:
                self.ls_paths.append(path)
                return LsResult(entries=[])

            def execute(self, command: str, **kwargs: object):
                from deepagents.backends.protocol import ExecuteResponse

                self.commands.append(command)
                return ExecuteResponse(
                    output="/workspace/report.xlsx\n",
                    exit_code=0,
                    truncated=False,
                )

        sandbox = GlobCapturingSandbox()
        result = sandbox.glob("**/*.xlsx")
        self.assertIsNone(result.error)
        self.assertEqual(sandbox.ls_paths, [])
        self.assertEqual(len(sandbox.commands), 1)
        self.assertIn("find ", sandbox.commands[0])
        self.assertIn("-name '*.xlsx'", sandbox.commands[0])
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, ["/workspace/report.xlsx"])

    def test_sandbox_glob_uses_ls_not_find_glob(self) -> None:
        class GlobCapturingSandbox(LocalCommandSandbox):
            def __init__(self) -> None:
                super().__init__(enable_proot=False)
                self.ls_paths: list[str] = []

            def ls(self, path: str) -> LsResult:
                self.ls_paths.append(path)
                if path == "/app/skills":
                    return LsResult(
                        entries=[{"path": "/app/skills/weather-cn", "is_dir": True}]
                    )
                if path == "/app/skills/weather-cn":
                    return LsResult(
                        entries=[{"path": "/app/skills/weather-cn/SKILL.md", "is_dir": False}]
                    )
                if path == "/workspace":
                    return LsResult(entries=[])
                return LsResult(entries=[])

            def execute(self, command: str, **kwargs: object):
                raise AssertionError(f"glob should not execute shell find: {command}")

        sandbox = GlobCapturingSandbox()
        result = sandbox.glob("**/*weather*")
        self.assertIsNone(result.error)
        self.assertIn("/app/skills", sandbox.ls_paths)
        self.assertIn("/workspace", sandbox.ls_paths)
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(
            paths,
            ["/app/skills/weather-cn", "/app/skills/weather-cn/SKILL.md"],
        )

    def test_structured_execute_preserves_base64_stdout(self) -> None:
        payload = base64.b64encode(b"---\nname: upload\n").decode()
        lines = [
            json.dumps({"type": "stdout", "text": payload}),
            json.dumps({"type": "execution_complete"}),
        ]
        sandbox = LocalCommandSandbox(enable_proot=False, stream_output=False)
        with _mock_httpx_stdout(lines):
            result = sandbox._run_structured_backend_call(
                lambda: sandbox.execute("dummy", stream=False)
            )
        self.assertEqual(result.exit_code, 0)
        self.assertEqual(result.output, payload)

    def test_agent_execute_suppresses_base64_stdout(self) -> None:
        payload = base64.b64encode(b"binary-ish" * 40).decode()
        lines = [
            json.dumps({"type": "stdout", "text": payload}),
            json.dumps({"type": "execution_complete"}),
        ]
        sandbox = LocalCommandSandbox(enable_proot=False, stream_output=False)
        with _mock_httpx_stdout(lines):
            result = sandbox.execute("cat /tmp/big.bin", stream=False)
        self.assertEqual(result.exit_code, 1)
        self.assertIn("suppressed", result.output.lower())

    def test_download_files_decodes_skill_md(self) -> None:
        content = b"---\nname: upload\n"
        payload = base64.b64encode(content).decode()
        lines = [
            json.dumps({"type": "stdout", "text": payload}),
            json.dumps({"type": "execution_complete"}),
        ]
        sandbox = LocalCommandSandbox(enable_proot=False, stream_output=False)
        with _mock_httpx_stdout(lines):
            responses = sandbox.download_files(["/app/skills/upload/SKILL.md"])
        self.assertIsNone(responses[0].error)
        self.assertEqual(responses[0].content, content)

    def test_read_with_stream_output_enabled(self) -> None:
        from agent_factory import create_shared_sandbox_agent, skill_catalog_routes
        from deepagents.backends.composite import CompositeBackend
        from skill_access import agent_request_scope

        _agent, sandbox = create_shared_sandbox_agent(stream_output=True)
        backend = CompositeBackend(
            default=sandbox,
            routes=skill_catalog_routes(sandbox, enabled=True),
        )
        with agent_request_scope(
            owned_skills=["upload"],
            selected_skills=[],
            user_id="u1",
        ):
            result = backend.read("/app/skills/upload/SKILL.md", offset=0, limit=50)
        self.assertIsNone(result.error, result.error)
        assert result.file_data is not None
        self.assertIn("name: upload", result.file_data["content"])

    def test_edit_uses_structured_backend_call_for_json_stdout(self) -> None:
        class FooterSandbox(LocalCommandSandbox):
            def execute(self, command: str, **kwargs: object) -> ExecuteResponse:
                payload = '{"count": 1}'
                if not self._structured_backend_call:
                    payload += "\n\nCurrent time: 2026-06-25T08:00:43+00:00"
                return ExecuteResponse(
                    output=payload,
                    exit_code=0,
                    truncated=False,
                )

        sandbox = FooterSandbox(stream_output=True)
        result = sandbox.edit("/tmp/chart_impl.py", "old", "new")
        self.assertIsNone(result.error, result.error)
        assert result.path is not None
        self.assertEqual(result.path, "/tmp/chart_impl.py")
        self.assertEqual(result.occurrences, 1)

    def test_edit_accepts_replace_all_positionally(self) -> None:
        class FooterSandbox(LocalCommandSandbox):
            def execute(self, command: str, **kwargs: object) -> ExecuteResponse:
                return ExecuteResponse(
                    output='{"count": 2}',
                    exit_code=0,
                    truncated=False,
                )

        sandbox = FooterSandbox(stream_output=True)
        result = sandbox.edit("/tmp/x.py", "a", "b", True)
        self.assertIsNone(result.error, result.error)
        self.assertEqual(result.occurrences, 2)

    def test_normalize_readonly_filesystem_edit_error(self) -> None:
        path = "/app/skills/agricultural-assistance-production-team/SKILL.md"
        raw = (
            f"Error editing file '{path}': unexpected server response: "
            "Traceback (most recent call last):\n"
            '  File "<string>", line 48, in <module>\n'
            "    with open(path, 'wb') as f:\n"
            "OSError: [Errno 30] Read-only file system: "
            "'/app/skills/agricultural-assistance-production-team/SKILL.md'"
        )
        normalized = normalize_filesystem_operation_error(raw, path)
        self.assertEqual(
            normalized,
            "Error: Read-only file system: "
            "'/app/skills/agricultural-assistance-production-team/SKILL.md'",
        )

    def test_edit_rejects_readonly_skills_before_execute(self) -> None:
        path = "/app/skills/sample-skill/SKILL.md"

        class GuardedEditSandbox(LocalCommandSandbox):
            def platform_skills_writable(self) -> bool:
                return False

            def execute(self, command: str, **kwargs: object) -> ExecuteResponse:
                raise AssertionError("edit must not call execute for read-only skills")

        sandbox = GuardedEditSandbox(stream_output=False)
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            result = sandbox.edit(path, "old", "new")
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertEqual(result.error, f"Error: Read-only file system: '{path}'")

    def test_write_rejects_readonly_skills_before_upload(self) -> None:
        path = "/app/skills/sample-skill/notes.txt"

        class GuardedWriteSandbox(LocalCommandSandbox):
            def platform_skills_writable(self) -> bool:
                return False

            def upload_files(self, files: list[tuple[str, bytes]]):
                raise AssertionError("write must not upload for read-only skills")

        sandbox = GuardedWriteSandbox(stream_output=False, allow_overwrite=True)
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            result = sandbox.write(path, "content")
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertEqual(result.error, f"Error: Read-only file system: '{path}'")

    def test_upload_allows_writable_skills_when_readonly_flag_set(self) -> None:
        path = "/app/skills/direct-purchase-order-inspection.tar"

        class DeploySandbox(LocalCommandSandbox):
            def platform_skills_writable(self) -> bool:
                return True

            def _execute_shell_upload(self, path: str, content_b64: str) -> ExecuteResponse:
                return ExecuteResponse(output="", exit_code=0, truncated=False)

        sandbox = DeploySandbox(stream_output=False)
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            responses = sandbox.upload_files([(path, b"payload")])
        self.assertEqual(len(responses), 1)
        self.assertIsNone(responses[0].error)

    def test_deny_readonly_skills_write_helper(self) -> None:
        path = "/app/skills/sample-skill/SKILL.md"
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            self.assertEqual(
                deny_readonly_skills_write(path),
                f"Error: Read-only file system: '{path}'",
            )
            self.assertIsNone(
                deny_readonly_skills_write(path, skills_writable=True),
            )
            self.assertEqual(
                deny_readonly_skills_write(path, skills_writable=False),
                f"Error: Read-only file system: '{path}'",
            )
            self.assertIsNone(deny_readonly_skills_write("/workspace/out.txt"))
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "0"}, clear=False):
            self.assertIsNone(deny_readonly_skills_write(path))
            self.assertEqual(
                deny_readonly_skills_write(path, skills_writable=False),
                f"Error: Read-only file system: '{path}'",
            )

    def test_edit_compacts_readonly_filesystem_traceback(self) -> None:
        path = "/app/skills/agricultural-assistance-production-team/SKILL.md"
        traceback_output = (
            "Traceback (most recent call last):\n"
            '  File "<string>", line 48, in <module>\n'
            "    with open(path, 'wb') as f:\n"
            "OSError: [Errno 30] Read-only file system: "
            "'/app/skills/agricultural-assistance-production-team/SKILL.md'"
        )

        class ReadonlyEditSandbox(LocalCommandSandbox):
            def platform_skills_writable(self) -> bool:
                return True

            def execute(self, command: str, **kwargs: object) -> ExecuteResponse:
                return ExecuteResponse(
                    output=traceback_output,
                    exit_code=0,
                    truncated=False,
                )

        sandbox = ReadonlyEditSandbox(stream_output=False)
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            result = sandbox.edit(path, "old", "new")
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertEqual(
            result.error,
            "Error: Read-only file system: "
            "'/app/skills/agricultural-assistance-production-team/SKILL.md'",
        )


if __name__ == "__main__":
    unittest.main()
