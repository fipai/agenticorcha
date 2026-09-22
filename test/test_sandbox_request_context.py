"""Per-request agent_request_scope drives proot visible_skills and user_id."""

from __future__ import annotations

import unittest

from local_command_sandbox import (
    LocalCommandSandbox,
    build_ensure_user_dirs_command,
)
from skill_access import agent_request_scope


class TestEnsureUserDirs(unittest.TestCase):
    def test_build_ensure_command_uses_mkdir_p_only(self) -> None:
        command = build_ensure_user_dirs_command("alice")
        self.assertTrue(command.startswith("mkdir -p "))
        self.assertIn("/var/node/users/alice/files", command)
        self.assertIn("/var/node/tmp/alice", command)
        self.assertNotIn("/var/empty", command)
        self.assertNotIn("rm ", command)


class TestSandboxRequestContext(unittest.TestCase):
    def test_wrap_uses_context_skills_and_user(self) -> None:
        backend = LocalCommandSandbox(enable_proot=True, visible_skills=["ignored"])
        with agent_request_scope(
            user_id="bob",
            owned_skills=["skill-a", "skill-b"],
            selected_skills=["skill-a"],
            private_skill_owners={"skill-b": "bob"},
        ):
            wrapped = backend._wrap_command("pwd")
        self.assertIn("/app/skills/skill-a:/app/skills/skill-a", wrapped)
        self.assertIn("/app/skills/bob_skill-b:/app/skills/skill-b", wrapped)
        self.assertIn("-b /var/empty/users:/var/node/users", wrapped)
        self.assertIn("-b /var/empty/skills:/app/skills", wrapped)
        self.assertNotIn("-b /var/empty:/var/node ", wrapped)
        self.assertIn("/var/node/users/bob/files:/workspace", wrapped)
        self.assertIn("/var/node/tmp/bob:/tmp", wrapped)
        self.assertIn("HOME=/workspace", wrapped)
        self.assertIn("cd /workspace && pwd", wrapped)
        self.assertIn("TMPDIR=/tmp", wrapped)

    def test_execute_resolve_without_set_visible_skills(self) -> None:
        backend = LocalCommandSandbox(enable_proot=True)
        with agent_request_scope(
            user_id="carol",
            owned_skills=["fast-search"],
            selected_skills=["fast-search"],
        ):
            skills = backend._resolve_visible_skills(None)
            user = backend._resolve_user_id(None)
        self.assertEqual(skills, ("fast-search",))
        self.assertEqual(user, "carol")


if __name__ == "__main__":
    unittest.main()
