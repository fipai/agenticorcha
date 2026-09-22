"""Tests for logical-to-disk skill folder mapping."""

from __future__ import annotations

import unittest

from skill_paths import (
    logical_name_for_disk_folder,
    private_skill_disk_folder,
    skill_disk_folder,
    skill_disk_folders,
)


class TestSkillPaths(unittest.TestCase):
    def test_public_skill_uses_logical_name(self) -> None:
        self.assertEqual(skill_disk_folder("fast-search"), "fast-search")

    def test_private_skill_uses_owner_prefix(self) -> None:
        self.assertEqual(
            skill_disk_folder("my-skill", {"my-skill": "241212"}),
            "241212_my-skill",
        )

    def test_skill_disk_folders_only_returns_differences(self) -> None:
        self.assertEqual(
            skill_disk_folders(
                ["fast-search", "my-skill"],
                {"my-skill": "241212"},
            ),
            {"my-skill": "241212_my-skill"},
        )

    def test_private_skill_disk_folder(self) -> None:
        self.assertEqual(
            private_skill_disk_folder("fast-search", "bob"),
            "bob_fast-search",
        )


    def test_logical_name_for_disk_folder(self) -> None:
        self.assertEqual(
            logical_name_for_disk_folder(
                "241212_my-skill",
                ["fast-search", "my-skill"],
                {"my-skill": "241212"},
            ),
            "my-skill",
        )
        self.assertIsNone(
            logical_name_for_disk_folder(
                "bob_fast-search",
                ["fast-search"],
                {"fast-search": "alice"},
            ),
        )


if __name__ == "__main__":
    unittest.main()
