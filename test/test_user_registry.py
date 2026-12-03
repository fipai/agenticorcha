"""Tests for gateway user configuration loading."""

from __future__ import annotations

import json
import tempfile
import unittest
import unittest.mock
from pathlib import Path

from agent.user_registry import GatewayUser, get_user, load_users, resolve_user_registry, try_load_users


class TestGatewayUsers(unittest.TestCase):
    def test_load_default_config(self) -> None:
        from agent.user_registry import DEFAULT_USERS_PATH

        if not DEFAULT_USERS_PATH.is_file():
            self.skipTest("config/users.json not present")
        users = load_users()
        self.assertIn("alice", users)
        self.assertIn("bob", users)
        alice = users["alice"]
        self.assertIsInstance(alice, GatewayUser)
        self.assertIn("generate-charts-skills", alice.owned_skills)

    def test_try_load_missing_file_returns_none(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            missing = Path(tmp) / "missing.json"
            self.assertIsNone(try_load_users(missing))

    def test_resolve_user_registry_auto_without_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            missing = Path(tmp) / "users.json"
            with unittest.mock.patch(
                "agent.user_registry.DEFAULT_USERS_PATH",
                missing,
            ):
                registry, stateless = resolve_user_registry()
            self.assertIsNone(registry)
            self.assertTrue(stateless)

    def test_get_user_unknown_raises(self) -> None:
        from agent.user_registry import DEFAULT_USERS_PATH

        if not DEFAULT_USERS_PATH.is_file():
            self.skipTest("config/users.json not present")
        users = load_users()
        with self.assertRaises(KeyError):
            get_user("no-such-user", users)

    def test_validate_missing_skill_raises(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skills_dir = Path(tmp) / "skills"
            skills_dir.mkdir()
            (skills_dir / "only-skill").mkdir()
            config_path = Path(tmp) / "users.json"
            config_path.write_text(
                json.dumps(
                    {
                        "u1": {
                            "display_name": "U1",
                            "owned_skills": ["only-skill", "missing-skill"],
                        }
                    }
                ),
                encoding="utf-8",
            )
            with self.assertRaises(ValueError) as ctx:
                load_users(config_path, skills_dir=skills_dir)
            self.assertIn("missing-skill", str(ctx.exception))


if __name__ == "__main__":
    unittest.main()
