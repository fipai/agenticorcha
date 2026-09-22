"""Unit tests for proot command wrapping in LocalCommandSandbox."""

from __future__ import annotations

import os
import subprocess
import unittest

from deepagents.backends.protocol import ExecuteResponse

from local_command_sandbox import (
    DEFAULT_PROC_HIDE_MOUNT,
    DEFAULT_SKILLS_HIDE_MOUNT,
    DEFAULT_TMP_HIDE_MOUNT,
    DEFAULT_USERS_HIDE_MOUNT,
    LocalCommandSandbox,
    PROOT_HIDDEN_SANDBOX_ENV_NAMES,
    build_proot_env_prefix,
    build_proot_skill_bind_args,
    build_proot_unset_env_args,
    build_proot_user_bind_args,
    wrap_command_in_proot,
)


class LsCapturingSandbox(LocalCommandSandbox):
    def __init__(self, *, enable_proot: bool) -> None:
        super().__init__(enable_proot=enable_proot)
        self.commands: list[str] = []
        self.timeouts: list[int | None] = []
        self.ls_paths: list[str] = []

    def execute(
        self,
        command: str,
        *,
        timeout: int | None = None,
        **kwargs: object,
    ) -> ExecuteResponse:
        self.commands.append(command)
        self.timeouts.append(timeout)
        return ExecuteResponse(output="", exit_code=0)

    def ls(self, path: str):
        from deepagents.backends.protocol import LsResult

        self.ls_paths.append(path)
        if path == "/app/skills":
            return LsResult(entries=[{"path": "/app/skills/fast-search", "is_dir": True}])
        if path == "/app/skills/fast-search":
            return LsResult(entries=[{"path": "/app/skills/fast-search/SKILL.md", "is_dir": False}])
        if path == "/workspace":
            return LsResult(entries=[])
        if path == "/app/skills/weather":
            return LsResult(entries=[{"path": "/app/skills/weather/SKILL.md", "is_dir": False}])
        if path == "/workspace/skills":
            return LsResult(entries=[])
        if path == "/workspace/weather":
            return LsResult(entries=[])
        return LsResult(entries=[])


class TestProotWrap(unittest.TestCase):
    def test_build_proot_user_bind_args(self) -> None:
        binds = build_proot_user_bind_args("alice")
        self.assertIn(f"-b {DEFAULT_USERS_HIDE_MOUNT}:/var/node/users", binds)
        self.assertIn(f"-b {DEFAULT_TMP_HIDE_MOUNT}:/var/node/tmp", binds)
        self.assertNotIn("-b /var/empty:/var/node ", binds)
        self.assertIn("-b /var/node/users/alice/files:/workspace", binds)
        self.assertIn("-b /var/node/tmp/alice:/tmp", binds)

    def test_build_proot_env_prefix_with_user(self) -> None:
        env = build_proot_env_prefix("alice")
        self.assertIn("HOME=/workspace", env)
        self.assertIn("TMPDIR=/tmp", env)
        self.assertIn("-u SANDBOX_USERS_ROOT", env)
        self.assertIn("-u SANDBOX_NODE_HOME", env)

    def test_build_proot_unset_env_args_includes_all_hidden_names(self) -> None:
        unset_args = build_proot_unset_env_args()
        self.assertIn("-u LD_PRELOAD", unset_args)
        for name in PROOT_HIDDEN_SANDBOX_ENV_NAMES:
            self.assertIn(f"-u {name}", unset_args)

    def test_build_proot_env_prefix_unsets_sandbox_vars_at_runtime(self) -> None:
        prefix = build_proot_env_prefix("alice")
        inherited = os.environ.copy()
        inherited.update(
            {
                "SANDBOX_USERS_ROOT": "/var/node/users",
                "SANDBOX_NODE_HOME": "/var/node",
                "SANDBOX_ACCESS_TOKEN": "secret",
            }
        )
        cmd = (
            f"{prefix}sh -c "
            "'test -z \"$SANDBOX_USERS_ROOT\" "
            "&& test -z \"$SANDBOX_NODE_HOME\" "
            "&& test -z \"$SANDBOX_ACCESS_TOKEN\"'"
        )
        result = subprocess.run(
            cmd,
            shell=True,
            env=inherited,
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(
            result.returncode,
            0,
            msg=result.stderr or result.stdout,
        )

    def test_wrap_command_in_proot_with_user_id(self) -> None:
        wrapped = wrap_command_in_proot("echo hi", ["fast-search"], user_id="alice")
        self.assertIn("-b /var/node/users/alice/files:/workspace", wrapped)
        self.assertIn("-b /var/node/tmp/alice:/tmp", wrapped)
        self.assertIn("HOME=/workspace", wrapped)
        self.assertIn("cd /workspace && echo hi", wrapped)
        self.assertIn("TMPDIR=/tmp", wrapped)
        self.assertIn("/bin/sh -c", wrapped)
        self.assertNotIn("/bin/sh -lc", wrapped)
        self.assertNotIn(" -b /tmp ", wrapped)
        self.assertIn(f"-b {DEFAULT_SKILLS_HIDE_MOUNT}:/app/skills", wrapped)
        self.assertIn("-b /app/skills/fast-search:/app/skills/fast-search", wrapped)

    def test_wrap_command_in_proot_maps_private_skill_by_owner_id(self) -> None:
        wrapped = wrap_command_in_proot(
            "ls /app/skills/fast-search",
            ["fast-search"],
            user_id="bob",
            private_skill_owners={"fast-search": "bob"},
        )
        self.assertIn(
            "-b /app/skills/bob_fast-search:/app/skills/fast-search",
            wrapped,
        )
        self.assertNotIn("/app/skills/bob_fast-search:/app/skills/bob_fast-search", wrapped)

    def test_build_proot_skill_bind_args(self) -> None:
        binds = build_proot_skill_bind_args(["fast-search", "other-skill"])
        self.assertIn(f"-b {DEFAULT_SKILLS_HIDE_MOUNT}:/app/skills", binds)
        self.assertIn("-b /app/skills/fast-search:/app/skills/fast-search", binds)
        self.assertIn("-b /app/skills/other-skill:/app/skills/other-skill", binds)

    def test_build_proot_skill_bind_args_private_owner_mapping(self) -> None:
        binds = build_proot_skill_bind_args(
            ["fast-search", "other-skill"],
            private_skill_owners={"fast-search": "bob"},
        )
        self.assertIn("-b /app/skills/bob_fast-search:/app/skills/fast-search", binds)
        self.assertIn("-b /app/skills/other-skill:/app/skills/other-skill", binds)

    def test_wrap_command_in_proot_without_user_id(self) -> None:
        wrapped = wrap_command_in_proot(
            "cd /app/skills && ls",
            ["fast-search"],
        )
        self.assertIn("env -u LD_PRELOAD", wrapped)
        self.assertIn("-u SANDBOX_USERS_ROOT", wrapped)
        self.assertIn("HOME=/var/node/users", wrapped)
        self.assertIn(f"-b {DEFAULT_PROC_HIDE_MOUNT}:/proc", wrapped)
        self.assertNotIn(" -b /proc ", wrapped)
        self.assertIn("-b /sys -b /tmp", wrapped)
        self.assertIn(f"-b {DEFAULT_SKILLS_HIDE_MOUNT}:/app/skills", wrapped)
        self.assertIn("-b /app/skills/fast-search:/app/skills/fast-search", wrapped)
        self.assertIn("cd /var/node/users && cd /app/skills && ls", wrapped)

    def test_local_command_sandbox_wrap_when_proot_disabled(self) -> None:
        backend = LocalCommandSandbox(enable_proot=False)
        self.assertEqual(backend._wrap_command("echo hi"), "echo hi")

    def test_local_command_sandbox_wrap_when_proot_enabled(self) -> None:
        backend = LocalCommandSandbox(
            enable_proot=True,
            visible_skills=["fast-search"],
        )
        wrapped = backend._wrap_command("ls /app/skills")
        self.assertIn("proot", wrapped)
        self.assertIn("-b /app/skills/fast-search:/app/skills/fast-search", wrapped)
        self.assertIn("ls /app/skills", wrapped)

    def test_per_call_visible_skills_override(self) -> None:
        backend = LocalCommandSandbox(
            enable_proot=True,
            visible_skills=["default-skill"],
        )
        wrapped = backend._wrap_command(
            "ls",
            visible_skills=["override-skill"],
        )
        self.assertIn("/app/skills/override-skill:/app/skills/override-skill", wrapped)
        self.assertNotIn("/app/skills/default-skill:/app/skills/default-skill", wrapped)

    def test_proot_glob_root_uses_ls_on_app_skills_and_workspace(self) -> None:
        backend = LsCapturingSandbox(enable_proot=True)
        backend.glob("**/*")

        self.assertIn("/app/skills", backend.ls_paths)
        self.assertIn("/workspace", backend.ls_paths)
        self.assertTrue(all("find " not in cmd or "-maxdepth 1" in cmd for cmd in backend.commands))

    def test_non_proot_glob_root_uses_ls_on_app_skills_and_workspace(self) -> None:
        backend = LsCapturingSandbox(enable_proot=False)
        backend.glob("**/*")

        self.assertIn("/app/skills", backend.ls_paths)
        self.assertIn("/workspace", backend.ls_paths)

    def test_glob_rejects_paths_outside_app_skills_and_workspace(self) -> None:
        backend = LsCapturingSandbox(enable_proot=False)
        result = backend.glob("**/*", "/tmp")
        self.assertIsNone(result.matches)
        assert result.error is not None
        self.assertIn("glob is limited to", result.error)
        self.assertIn("/app/skills", result.error)
        self.assertEqual(backend.ls_paths, [])

    def test_glob_skills_pattern_lists_narrowed_roots(self) -> None:
        backend = LsCapturingSandbox(enable_proot=False)
        backend.glob("**/skills/**")

        self.assertIn("/app/skills", backend.ls_paths)
        self.assertIn("/workspace/skills", backend.ls_paths)

    def test_glob_weather_pattern_lists_skills_weather_dir(self) -> None:
        backend = LsCapturingSandbox(enable_proot=False)
        backend.glob("**/weather/**")

        self.assertIn("/app/skills/weather", backend.ls_paths)
        self.assertIn("/workspace/weather", backend.ls_paths)

    def test_glob_wildcard_weather_name_lists_skills_tree(self) -> None:
        backend = LsCapturingSandbox(enable_proot=False)
        backend.glob("**/*weather*")

        self.assertIn("/app/skills", backend.ls_paths)
        self.assertIn("/workspace", backend.ls_paths)


if __name__ == "__main__":
    unittest.main()
