"""Tests for FilteredSkillsMiddleware selected/owned configurable."""

from __future__ import annotations

import unittest
from unittest.mock import MagicMock, patch

from filtered_skills_middleware import FilteredSkillsMiddleware


class TestFilteredSkillsSelected(unittest.TestCase):
    def test_active_skill_names_uses_owned_not_selected(self) -> None:
        middleware = FilteredSkillsMiddleware(
            allowed_skill_names=["a", "b", "c"],
            backend=MagicMock(),
            sources=["/app/skills/"],
        )
        with patch.object(
            middleware,
            "_catalog_skill_names",
            return_value=frozenset({"a", "b", "c"}),
        ):
            config = {
                "configurable": {
                    "owned_skills": ["a", "b", "c"],
                    "selected_skills": ["b"],
                }
            }
            self.assertEqual(middleware._active_skill_names(config), ("a", "b", "c"))

    @patch("filtered_skills_middleware.list_skills_by_names")
    def test_before_agent_uses_owned_skills(self, mock_list: MagicMock) -> None:
        mock_list.return_value = ([], [])
        middleware = FilteredSkillsMiddleware(
            allowed_skill_names=["a", "b", "c"],
            backend=MagicMock(),
            sources=["/app/skills/"],
        )
        config = {
            "configurable": {
                "owned_skills": ["a", "b"],
                "selected_skills": ["b"],
            }
        }
        with patch.object(
            middleware,
            "_catalog_skill_names",
            return_value=frozenset({"a", "b", "c"}),
        ):
            middleware.before_agent({}, MagicMock(), config)
        mock_list.assert_called_once()
        self.assertEqual(mock_list.call_args[0][2], ("a", "b"))

    @patch("filtered_skills_middleware.list_skills_by_names")
    def test_does_not_reload_when_only_selected_changes(self, mock_list: MagicMock) -> None:
        mock_list.return_value = ([], [])
        middleware = FilteredSkillsMiddleware(
            backend=MagicMock(),
            sources=["/app/skills/"],
        )
        state = {
            "skills_metadata": [{"name": "old"}],
            "skills_selection_key": '{"owned": ["a", "b"], "selected": []}',
        }
        config = {
            "configurable": {
                "owned_skills": ["a", "b"],
                "selected_skills": ["b"],
            }
        }
        with patch.object(
            middleware,
            "_catalog_skill_names",
            return_value=frozenset({"a", "b"}),
        ):
            result = middleware.before_agent(state, MagicMock(), config)
        self.assertIsNone(result)


if __name__ == "__main__":
    unittest.main()
