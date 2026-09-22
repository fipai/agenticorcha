"""Tests for per-user skill catalog filtering."""

from __future__ import annotations

import unittest

from skill_catalog import create_default_skill_catalog, create_filtered_skill_catalog


class TestFilteredSkillCatalog(unittest.TestCase):
    def test_filters_list_skills(self) -> None:
        base = create_default_skill_catalog()
        all_skills, error = base.list_skills()
        self.assertIsNone(error)
        self.assertGreater(len(all_skills), 1)

        names = {skill["name"] for skill in all_skills}
        self.assertIn("generate-charts-skills", names)
        self.assertIn("fast-search", names)

        filtered = create_filtered_skill_catalog(["fast-search"])
        skills, filtered_error = filtered.list_skills()
        self.assertIsNone(filtered_error)
        filtered_names = {skill["name"] for skill in skills}
        self.assertEqual(filtered_names, {"fast-search"})

    def test_alice_owned_skills_subset(self) -> None:
        catalog = create_filtered_skill_catalog(
            ["generate-charts-skills", "upload"]
        )
        skills, _ = catalog.list_skills()
        names = {skill["name"] for skill in skills}
        self.assertEqual(names, {"generate-charts-skills", "upload"})
        for skill in skills:
            self.assertTrue(skill["path"].endswith("/SKILL.md"))
            self.assertIn(skill["name"], skill["path"])


if __name__ == "__main__":
    unittest.main()
