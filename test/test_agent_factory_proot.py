"""Tests for per-user agent proot defaults."""

from __future__ import annotations

import os
import unittest
from unittest.mock import patch

from agent_factory import (
    create_sandbox_agent_for_user,
    create_sandbox_backend,
    proot_enabled_from_environment,
    skill_catalog_routes,
)
from scoped_skill_filesystem import scoped_skill_filesystem_enabled_from_environment


class TestAgentFactoryProot(unittest.TestCase):
    def test_create_sandbox_agent_for_user_enables_proot_by_default(self) -> None:
        _agent, sandbox = create_sandbox_agent_for_user(["fast-search"])
        self.assertTrue(sandbox.enable_proot)
        self.assertEqual(sandbox.visible_skills, ("fast-search",))

    def test_wrap_command_uses_proot_for_ls(self) -> None:
        _agent, sandbox = create_sandbox_agent_for_user(
            ["fast-search", "upload"],
            enable_proot=True,
        )
        wrapped = sandbox._wrap_command("ls /app/skills")
        self.assertIn("proot ", wrapped)
        self.assertIn("/app/skills/fast-search:/app/skills/fast-search", wrapped)
        self.assertIn("/app/skills/upload:/app/skills/upload", wrapped)
        self.assertIn("-b /var/empty/skills:/app/skills", wrapped)

    def test_create_sandbox_backend_uses_env_access_token(self) -> None:
        with patch.dict(os.environ, {"SANDBOX_ACCESS_TOKEN": "custom-token"}):
            sandbox = create_sandbox_backend(enable_proot=False)
        self.assertEqual(sandbox._access_token, "custom-token")

    def test_proot_enabled_from_environment_defaults_on(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "SANDBOX_ENABLE_PROOT"}
        with patch.dict(os.environ, env, clear=True):
            self.assertTrue(proot_enabled_from_environment())
            sandbox = create_sandbox_backend()
        self.assertTrue(sandbox.enable_proot)

    def test_proot_enabled_from_environment_can_disable(self) -> None:
        with patch.dict(os.environ, {"SANDBOX_ENABLE_PROOT": "0"}):
            self.assertFalse(proot_enabled_from_environment())
            sandbox = create_sandbox_backend()
        self.assertFalse(sandbox.enable_proot)

    def test_scoped_skill_filesystem_disabled_by_default(self) -> None:
        env = {
            k: v
            for k, v in os.environ.items()
            if k != "SANDBOX_SCOPED_SKILL_FILESYSTEM"
        }
        with patch.dict(os.environ, env, clear=True):
            self.assertFalse(scoped_skill_filesystem_enabled_from_environment())
        sandbox = create_sandbox_backend(enable_proot=False)
        self.assertEqual(skill_catalog_routes(sandbox), {})

    def test_scoped_skill_filesystem_can_enable_routes(self) -> None:
        with patch.dict(os.environ, {"SANDBOX_SCOPED_SKILL_FILESYSTEM": "1"}):
            self.assertTrue(scoped_skill_filesystem_enabled_from_environment())
            sandbox = create_sandbox_backend(enable_proot=False)
            routes = skill_catalog_routes(sandbox)
        self.assertIn("/app/skills/", routes)


if __name__ == "__main__":
    unittest.main()
