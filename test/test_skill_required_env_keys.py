"""Phase P1-C: tests for skill-level ``required_env_keys`` filtering."""

from __future__ import annotations

import os
import unittest
from unittest.mock import patch

from agent.skill_selection import (
    DEFAULT_ALWAYS_ON_ENV_KEYS,
    narrow_envs_by_required_keys,
    required_env_keys_for_skill,
)


class RequiredEnvKeysFromMetadata(unittest.TestCase):
    def test_parses_json_list_under_metadata_required_env_keys(self) -> None:
        metadata = {
            "metadata": {
                "required_env_keys": '["DATAHUB_QUERY_URL","X_OPEN_RETRIEVE_API_KEY"]'
            }
        }
        self.assertEqual(
            required_env_keys_for_skill(metadata),
            ["DATAHUB_QUERY_URL", "X_OPEN_RETRIEVE_API_KEY"],
        )

    def test_returns_empty_when_key_absent(self) -> None:
        self.assertEqual(required_env_keys_for_skill({"metadata": {}}), [])
        self.assertEqual(required_env_keys_for_skill({}), [])
        self.assertEqual(required_env_keys_for_skill({"metadata": None}), [])

    def test_returns_empty_on_malformed_json(self) -> None:
        metadata = {"metadata": {"required_env_keys": "DATAHUB_QUERY_URL,X"}}
        self.assertEqual(required_env_keys_for_skill(metadata), [])
        metadata = {"metadata": {"required_env_keys": '"not-a-list"'}}
        self.assertEqual(required_env_keys_for_skill(metadata), [])

    def test_returns_empty_on_non_list_value(self) -> None:
        metadata = {"metadata": {"required_env_keys": '"a-single-string"'}}
        self.assertEqual(required_env_keys_for_skill(metadata), [])

    def test_skips_non_string_items_and_whitespace(self) -> None:
        metadata = {
            "metadata": {
                "required_env_keys": '["A", "", "  B  ", null, 42, "C"]'
            }
        }
        self.assertEqual(required_env_keys_for_skill(metadata), ["A", "B", "C"])


class NarrowEnvsByRequiredKeys(unittest.TestCase):
    def setUp(self) -> None:
        self.envs = {
            "MPLCONFIGDIR": "/tmp/matplotlib-cache",
            "PYTHONUNBUFFERED": "1",
            "DATAHUB_QUERY_URL": "https://datahub",
            "X_OPEN_RETRIEVE_API_KEY": "secret",
            "EXTRA_LEAKED": "should-not-pass",
        }

    def test_keeps_required_keys_and_always_on(self) -> None:
        narrowed = narrow_envs_by_required_keys(
            self.envs,
            ["DATAHUB_QUERY_URL", "X_OPEN_RETRIEVE_API_KEY"],
        )
        self.assertEqual(
            set(narrowed),
            {
                "MPLCONFIGDIR",
                "PYTHONUNBUFFERED",
                "DATAHUB_QUERY_URL",
                "X_OPEN_RETRIEVE_API_KEY",
            },
        )
        self.assertNotIn("EXTRA_LEAKED", narrowed)

    def test_empty_required_keys_returns_full_envs(self) -> None:
        self.assertEqual(
            narrow_envs_by_required_keys(self.envs, []),
            self.envs,
        )
        self.assertEqual(
            narrow_envs_by_required_keys(self.envs, None),
            self.envs,
        )

    def test_empty_envs_returns_empty(self) -> None:
        self.assertEqual(narrow_envs_by_required_keys({}, ["X"]), {})
        self.assertEqual(narrow_envs_by_required_keys(None, ["X"]), {})

    def test_drops_keys_not_required_when_required_set_is_nonempty(self) -> None:
        narrowed = narrow_envs_by_required_keys(self.envs, ["DATAHUB_QUERY_URL"])
        self.assertIn("DATAHUB_QUERY_URL", narrowed)
        self.assertIn("MPLCONFIGDIR", narrowed)
        self.assertIn("PYTHONUNBUFFERED", narrowed)
        self.assertNotIn("X_OPEN_RETRIEVE_API_KEY", narrowed)
        self.assertNotIn("EXTRA_LEAKED", narrowed)

    def test_default_always_on_keys_includes_mplconfigdir_and_pythonunbuffered(self) -> None:
        self.assertIn("MPLCONFIGDIR", DEFAULT_ALWAYS_ON_ENV_KEYS)
        self.assertIn("PYTHONUNBUFFERED", DEFAULT_ALWAYS_ON_ENV_KEYS)


class LocalCommandSandboxEnvNarrowing(unittest.TestCase):
    def test_set_skill_required_env_keys_strips_blanks_and_dedupes(self) -> None:
        from agent.local_command_sandbox import LocalCommandSandbox

        sandbox = LocalCommandSandbox()
        sandbox.set_skill_required_env_keys(["A", "B", "", "  ", "A"])
        self.assertEqual(
            sandbox._skill_required_env_keys,
            frozenset({"A", "B"}),
        )

    def test_default_skill_required_env_keys_is_empty(self) -> None:
        from agent.local_command_sandbox import LocalCommandSandbox

        sandbox = LocalCommandSandbox()
        self.assertEqual(sandbox._skill_required_env_keys, frozenset())

    def test_narrowing_happens_only_when_required_keys_set(self) -> None:
        """When no skill declares ``required_env_keys``, behavior is unchanged."""
        from agent.local_command_sandbox import LocalCommandSandbox

        sandbox = LocalCommandSandbox(
            envs={
                "MPLCONFIGDIR": "/tmp/matplotlib-cache",
                "PYTHONUNBUFFERED": "1",
                "EXTRA_LEAKED": "x",
            }
        )
        merged = sandbox._merge_envs(None)
        self.assertEqual(merged["EXTRA_LEAKED"], "x")


if __name__ == "__main__":
    unittest.main()
