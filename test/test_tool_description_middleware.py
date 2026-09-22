"""Tests for Chinese tool description middleware."""

from __future__ import annotations

import unittest

from deepagents.middleware.filesystem import FILESYSTEM_SYSTEM_PROMPT
from langchain.agents.middleware.types import ModelRequest, ModelResponse
from langchain.agents.middleware.todo import WRITE_TODOS_SYSTEM_PROMPT
from langchain_core.messages import HumanMessage, SystemMessage
from langchain_core.tools import StructuredTool

from tool_description_middleware import (
    TOOL_SYSTEM_PROMPT_ZH,
    ToolDescriptionMiddleware,
    rewrite_tool_system_prompt,
)


def _demo_tool(file_path: str) -> str:
    return file_path


class TestToolDescriptionMiddleware(unittest.TestCase):
    def test_rewrites_tool_descriptions_to_chinese(self) -> None:
        tool = StructuredTool.from_function(
            name="read_file",
            description="Reads a file from the filesystem.",
            func=_demo_tool,
        )
        middleware = ToolDescriptionMiddleware()
        captured: dict[str, str] = {}
        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
            tools=[tool],
        )

        def handler(req: ModelRequest) -> ModelResponse:
            captured["description"] = req.tools[0].description  # type: ignore[attr-defined]
            return ModelResponse(result=[])

        middleware.wrap_model_call(request, handler)

        self.assertIn("读取文件内容", captured["description"])
        self.assertNotIn("Reads a file", captured["description"])

    def test_rewrites_english_tool_system_prompt(self) -> None:
        prompt = "\n\n".join(
            [
                "Base prompt",
                FILESYSTEM_SYSTEM_PROMPT,
                WRITE_TODOS_SYSTEM_PROMPT,
            ]
        )

        rewritten = rewrite_tool_system_prompt(prompt)

        self.assertIn(TOOL_SYSTEM_PROMPT_ZH, rewritten)
        self.assertIn("### 文件工具", rewritten)
        self.assertNotIn("You have access to a filesystem", rewritten)
        self.assertNotIn("You have access to the `write_todos` tool", rewritten)

    def test_adds_chinese_tool_system_prompt_when_missing(self) -> None:
        rewritten = rewrite_tool_system_prompt("Base prompt")

        self.assertIn("Base prompt", rewritten)
        self.assertIn("## 工具使用说明", rewritten)


if __name__ == "__main__":
    unittest.main()
