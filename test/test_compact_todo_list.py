"""Tests for compact write_todos tool results."""

from __future__ import annotations

import unittest

from compact_todo_list import format_todo_list_update, install_compact_write_todos


def _todo(content: str, status: str) -> dict[str, str]:
    return {"content": content, "status": status}


class FormatTodoListUpdateTests(unittest.TestCase):
    def test_initial_update_returns_full_list(self) -> None:
        todos = [_todo("step one", "in_progress"), _todo("step two", "pending")]
        message = format_todo_list_update(None, todos)
        self.assertEqual(
            message,
            "Updated todo list to [step one:in_progress, step two:pending]",
        )

    def test_unchanged_list(self) -> None:
        todos = [_todo("step one", "completed")]
        message = format_todo_list_update(todos, list(todos))
        self.assertEqual(message, "Todo list unchanged.")

    def test_single_item_change_collapses_unchanged(self) -> None:
        old = [
            _todo("query weather", "completed"),
            _todo("build chart", "completed"),
            _todo("upload report", "in_progress"),
        ]
        new = [
            _todo("query weather", "completed"),
            _todo("build chart", "completed"),
            _todo("upload report", "completed"),
        ]
        message = format_todo_list_update(old, new)
        self.assertEqual(
            message,
            "Updated todo list to [..., upload report:completed]",
        )

    def test_multiple_changes_keep_order(self) -> None:
        old = [
            _todo("a", "pending"),
            _todo("b", "pending"),
            _todo("c", "pending"),
        ]
        new = [
            _todo("a", "completed"),
            _todo("b", "in_progress"),
            _todo("c", "pending"),
        ]
        message = format_todo_list_update(old, new)
        self.assertEqual(
            message,
            "Updated todo list to [a:completed, b:in_progress, ...]",
        )

    def test_removed_item_is_reported(self) -> None:
        old = [_todo("keep", "completed"), _todo("drop", "pending")]
        new = [_todo("keep", "completed")]
        message = format_todo_list_update(old, new)
        self.assertEqual(
            message,
            "Updated todo list to [..., removed drop:pending]",
        )

    def test_added_item_is_reported(self) -> None:
        old = [_todo("keep", "completed")]
        new = [_todo("keep", "completed"), _todo("new step", "pending")]
        message = format_todo_list_update(old, new)
        self.assertEqual(
            message,
            "Updated todo list to [..., new step:pending]",
        )

    def test_write_todos_runtime_is_injected(self) -> None:
        install_compact_write_todos()
        from langchain.agents.middleware import TodoListMiddleware

        tool = TodoListMiddleware().tools[0]
        self.assertIn("runtime", tool._injected_args_keys)


if __name__ == "__main__":
    unittest.main()
