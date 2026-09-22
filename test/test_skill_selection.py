"""Tests for owned/selected skill resolution."""

from __future__ import annotations

import unittest

from skill_selection import resolve_skill_selection, selection_key


class TestDemoSkills(unittest.TestCase):
    def test_resolve_preserves_catalog_order(self) -> None:
        catalog = ["a", "b", "c"]
        owned, selected = resolve_skill_selection(
            catalog=catalog,
            owned=["c", "a"],
            selected=["a"],
        )
        self.assertEqual(owned, ["a", "c"])
        self.assertEqual(selected, ["a"])

    def test_selected_must_be_subset_of_owned(self) -> None:
        with self.assertRaises(ValueError):
            resolve_skill_selection(
                catalog=["a", "b"],
                owned=["a"],
                selected=["b"],
            )

    def test_selected_can_be_empty(self) -> None:
        owned, selected = resolve_skill_selection(
            catalog=["a", "b"],
            owned=["b", "a"],
            selected=[],
        )
        self.assertEqual(owned, ["a", "b"])
        self.assertEqual(selected, [])

    def test_system_skill_prefix_is_removed(self) -> None:
        owned, selected = resolve_skill_selection(
            catalog=["fast-search", "weather"],
            owned=["0_fast-search", "weather"],
            selected=["0_fast-search"],
        )
        self.assertEqual(owned, ["fast-search", "weather"])
        self.assertEqual(selected, ["fast-search"])

    def test_extra_owned_not_in_catalog_allowed(self) -> None:
        owned, selected = resolve_skill_selection(
            catalog=["a"],
            owned=["missing", "a"],
            selected=["missing", "a"],
        )
        self.assertEqual(owned, ["a", "missing"])
        self.assertEqual(selected, ["a", "missing"])

    def test_selected_skills_limited_to_five(self) -> None:
        with self.assertRaisesRegex(ValueError, "at most 5"):
            resolve_skill_selection(
                catalog=["a", "b", "c", "d", "e", "f"],
                owned=["a", "b", "c", "d", "e", "f"],
                selected=["a", "b", "c", "d", "e", "f"],
            )

    def test_selection_key_stable(self) -> None:
        k1 = selection_key(["b", "a"], ["a"])
        k2 = selection_key(["a", "b"], ["a"])
        self.assertEqual(k1, k2)


if __name__ == "__main__":
    unittest.main()
