"""Compact ``write_todos`` tool results: show only changed items.

不要加 ``from __future__ import annotations``：注解一旦变成字符串，
langchain 读 ``_injected_args_keys`` 时认不出 ``ToolRuntime``，
打上补丁的 write_todos 就再也拿不到 runtime，一调用就 TypeError。
"""

from typing import Any

from langchain.agents.middleware.todo import Todo
from langchain_core.messages import ToolMessage
from langgraph.prebuilt.tool_node import ToolRuntime
from langgraph.types import Command

ELLIPSIS = "..."


def _format_todo_item(todo: Todo) -> str:
    return f"{todo['content']}:{todo['status']}"


def _format_todo_list(todos: list[Todo]) -> str:
    return "[" + ", ".join(_format_todo_item(todo) for todo in todos) + "]"


def format_todo_list_update(
    old_todos: list[Todo] | None,
    new_todos: list[Todo],
) -> str:
    """Format a todo update, collapsing unchanged items to ``...``."""
    if not old_todos:
        return f"Updated todo list to {_format_todo_list(new_todos)}"
    if old_todos == new_todos:
        return "Todo list unchanged."

    parts: list[str] = []
    max_len = max(len(old_todos), len(new_todos))
    for index in range(max_len):
        old_item = old_todos[index] if index < len(old_todos) else None
        new_item = new_todos[index] if index < len(new_todos) else None
        if (
            old_item is not None
            and new_item is not None
            and old_item == new_item
        ):
            parts.append(ELLIPSIS)
        elif new_item is not None and (
            old_item is None or old_item != new_item
        ):
            parts.append(_format_todo_item(new_item))
        elif old_item is not None and new_item is None:
            parts.append(f"removed {_format_todo_item(old_item)}")

    collapsed: list[str] = []
    for part in parts:
        if part == ELLIPSIS and collapsed and collapsed[-1] == ELLIPSIS:
            continue
        collapsed.append(part)

    return f"Updated todo list to [{', '.join(collapsed)}]"


def _compact_write_todos(
    runtime: ToolRuntime,
    todos: list[Todo],
) -> Command[Any]:
    state = runtime.state
    old_todos = state.get("todos") if isinstance(state, dict) else None
    message = format_todo_list_update(old_todos, todos)
    return Command(
        update={
            "todos": todos,
            "messages": [
                ToolMessage(message, tool_call_id=runtime.tool_call_id),
            ],
        }
    )


async def _acompact_write_todos(
    runtime: ToolRuntime,
    todos: list[Todo],
) -> Command[Any]:
    return _compact_write_todos(runtime, todos)


def install_compact_write_todos() -> None:
    """Patch langchain ``write_todos`` to emit compact diff-style results."""
    import langchain.agents.middleware.todo as todo_module

    if getattr(todo_module, "_compact_write_todos_installed", False):
        return

    todo_module._write_todos = _compact_write_todos
    todo_module._awrite_todos = _acompact_write_todos
    todo_module._compact_write_todos_installed = True
