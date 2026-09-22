"""Middleware for Chinese tool descriptions and tool usage guidance."""

from __future__ import annotations

from collections.abc import Awaitable, Callable
from typing import Any, cast

from deepagents.middleware.filesystem import (
    EXECUTION_SYSTEM_PROMPT,
    FILESYSTEM_SYSTEM_PROMPT,
)
from deepagents.middleware.subagents import TASK_SYSTEM_PROMPT
from langchain.agents.middleware.todo import WRITE_TODOS_SYSTEM_PROMPT
from langchain.agents.middleware.types import (
    AgentMiddleware,
    AgentState,
    ModelRequest,
    ModelResponse,
)
from langchain_core.messages import SystemMessage
from langchain_core.tools import BaseTool

TOOL_DESCRIPTIONS_ZH: dict[str, str] = {
    "ls": (
        "列出指定目录下的文件和子目录。适合在读取或编辑文件前确认目录结构。"
        "路径必须是绝对路径。"
    ),
    "read_file": (
        "读取文件内容。默认最多读取 100 行；读取大文件时应使用 offset 和 limit 分页。"
        "编辑文件前必须先读取目标文件。图片、音视频和 PDF 等多模态文件会以内容块返回。"
    ),
    "write_file": (
        "创建新文件并写入文本内容。优先编辑已有文件；只有确实需要新增文件时才使用。"
        "file_path 必须是绝对路径。"
    ),
    "edit_file": (
        "对已有文件做精确字符串替换。使用前必须先读取文件；old_string 必须精确匹配原文，"
        "并保留原有缩进。默认只替换唯一匹配项。"
    ),
    "glob": (
        "按 glob 模式查找文件，例如 `**/*.py` 或 `/subdir/**/*.md`。"
        "返回匹配到的绝对路径列表。"
    ),
    "grep": (
        "在文件中搜索字面文本模式，并按 output_mode 返回匹配文件、匹配内容或计数。"
        "括号、管道符等特殊字符按普通文本处理，不作为正则表达式。"
    ),
    "execute": (
        "在隔离沙箱中执行 shell 命令，返回 stdout/stderr 与退出码。"
        "创建目录或文件前先确认父目录存在；包含空格的路径必须加双引号。"
        "搜索文件优先使用 glob/grep 工具，读取文件优先使用 read_file，避免用 find、cat、head、tail。"
    ),
    "write_todos": (
        "为复杂多步骤任务创建和更新待办列表。每次模型调用最多调用一次；"
        "任务完成后应立即把对应待办标记为 completed，不要把最终答复写在待办工具结果里。"
    ),
    "task": (
        "启动一个临时子代理处理复杂、独立、可隔离的任务。"
        "调用时必须提供 subagent_type 和足够详细的 description；子代理完成后只返回一次结果。"
    ),
}

TOOL_SYSTEM_PROMPT_ZH = """## 工具使用说明

你可以通过工具完成文件读写、搜索、命令执行、任务拆分和待办管理。

### 文件工具 `ls`、`read_file`、`write_file`、`edit_file`、`glob`、`grep`

- 所有文件路径必须使用绝对路径。
- 编辑前先读取文件，理解现有内容后再修改。
- 遵循现有代码风格、命名和结构。
- 读取大文件时使用 `offset`/`limit` 分页。
- 大型工具结果可能被保存到 `/large_tool_results/<tool_call_id>`，需要时用 `read_file` 分块查看，或在 `/large_tool_results/` 下用 `grep` 搜索。

### 命令工具 `execute`

- 在沙箱中执行 shell 命令、脚本、测试或构建。
- 创建目录或文件前，先确认父目录存在且位置正确。
- 路径包含空格时必须使用双引号。
- 搜索文件优先使用 `glob`/`grep`，读取文件优先使用 `read_file`，避免用 `find`、`cat`、`head`、`tail`。

### 待办工具 `write_todos`

- 仅在复杂、多步骤任务中使用；简单任务直接完成即可。
- 每轮最多调用一次，不要并行调用。
- 完成某一步后立即更新对应状态；最终答复必须单独发给用户，不要只更新待办。

### 子代理工具 `task`（MultiAgent 协作入口）

- 适合复杂、独立、可并行或需要隔离上下文的任务。
- 调用时明确 `subagent_type`，并在 `description` 中写清上下文、目标和期望输出。
- 子代理结果对用户不可见，拿到结果后需要由主代理汇总给用户。
- 注：`task` 是平台当前唯一的 MultiAgent 协作机制（由 deepagents 内置提供）。平台尚未实现独立的多代理编排引擎。"""

_SYSTEM_PROMPT_REPLACEMENTS: tuple[tuple[str, str], ...] = (
    (FILESYSTEM_SYSTEM_PROMPT, TOOL_SYSTEM_PROMPT_ZH),
    (EXECUTION_SYSTEM_PROMPT, ""),
    (WRITE_TODOS_SYSTEM_PROMPT, ""),
    (TASK_SYSTEM_PROMPT, ""),
    ("Available subagent types:", "可用子代理类型："),
)


def tool_name(tool: BaseTool | dict[str, Any]) -> str | None:
    """Return a tool name from a BaseTool or OpenAI-style dict."""
    if isinstance(tool, dict):
        name = tool.get("name")
        return name if isinstance(name, str) else None
    name = getattr(tool, "name", None)
    return name if isinstance(name, str) else None


def rewrite_tool_description(tool: BaseTool | dict[str, Any]) -> BaseTool | dict[str, Any]:
    """Return a copy of ``tool`` with a Chinese description when available."""
    name = tool_name(tool)
    override = TOOL_DESCRIPTIONS_ZH.get(name or "")
    if override is None:
        return tool
    if isinstance(tool, dict):
        rewritten = dict(tool)
        rewritten["description"] = override
        return rewritten
    return tool.model_copy(update={"description": override})


def rewrite_tool_descriptions(
    tools: list[BaseTool | dict[str, Any]],
) -> list[BaseTool | dict[str, Any]]:
    """Rewrite known tool descriptions without mutating the original list."""
    return [rewrite_tool_description(tool) for tool in tools]


def _system_text(message: SystemMessage | None) -> str:
    if message is None:
        return ""
    content = message.content
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts: list[str] = []
        for block in content:
            if isinstance(block, str):
                parts.append(block)
            elif isinstance(block, dict) and block.get("type") == "text":
                parts.append(str(block.get("text", "")))
        return "\n\n".join(part for part in parts if part)
    return str(content) if content else ""


def rewrite_tool_system_prompt(system_text: str) -> str:
    """Replace known English tool guidance sections with the Chinese middleware text."""
    text = system_text
    inserted = TOOL_SYSTEM_PROMPT_ZH in text
    for old, new in _SYSTEM_PROMPT_REPLACEMENTS:
        if not old:
            continue
        replacement = new
        if old == FILESYSTEM_SYSTEM_PROMPT:
            if old not in text:
                replacement = old
            elif inserted:
                replacement = ""
            else:
                inserted = True
        text = text.replace(old, replacement)
    if not inserted:
        text = f"{text}\n\n{TOOL_SYSTEM_PROMPT_ZH}" if text.strip() else TOOL_SYSTEM_PROMPT_ZH
    return "\n\n".join(part.strip() for part in text.split("\n\n") if part.strip())


class ToolDescriptionMiddleware(AgentMiddleware):
    """Inject Chinese descriptions for model-facing tools."""

    state_schema = AgentState

    def _override_request(self, request: ModelRequest) -> ModelRequest:
        tools = cast("list[BaseTool | dict[str, Any]]", request.tools)
        system_text = rewrite_tool_system_prompt(_system_text(request.system_message))
        return request.override(
            tools=rewrite_tool_descriptions(tools),
            system_message=SystemMessage(content=system_text) if system_text else None,
        )

    def wrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], ModelResponse],
    ) -> ModelResponse:
        return handler(self._override_request(request))

    async def awrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], Awaitable[ModelResponse]],
    ) -> ModelResponse:
        return await handler(self._override_request(request))
