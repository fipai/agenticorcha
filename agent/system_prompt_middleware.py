"""Middleware for transient system prompt additions."""

from __future__ import annotations

from contextlib import contextmanager
from contextvars import ContextVar, Token
from collections.abc import Awaitable, Callable
from typing import Annotated
from typing import Any

from langchain.agents.middleware.types import (
    AgentMiddleware,
    AgentState,
    ModelRequest,
    ModelResponse,
    PrivateStateAttr,
)
from langchain_core.messages import AIMessage, SystemMessage
from langchain_core.runnables import RunnableConfig
from langgraph.runtime import Runtime
from typing_extensions import NotRequired, TypedDict

from agent.token_usage import (
    add_token_usage,
    empty_token_usage,
    extract_token_usage,
    has_token_usage,
    token_usage_message_key,
)
from agent.agent_identity import resolve_base_agent_prompt

DEFAULT_LANGUAGE = "zh-CN"
FILE_PATH_POLICY_PROMPTS = {
    "zh-CN": "\n".join(
        [
            "## 文件路径策略",
            "",
            "生成或写入长期保留的文件时，必须写入 /workspace 下的路径，例如 /workspace/report.json。",
            "临时脚本、中间产物、缓存或可丢弃文件必须写入 /tmp 下的路径。",
            "不要把生成文件直接写到文件系统根目录，例如不要使用 /report.json。",
            "如无必要，不必查看脚本文件的内容，避免暴露敏感信息。",
        ]
    ),
    "en-US": "\n".join(
        [
            "## File Path Policy",
            "",
            "Write durable files under /workspace, for example /workspace/report.json.",
            "Write temporary scripts, intermediate artifacts, caches, or disposable files under /tmp.",
            "Do not write generated files directly under the filesystem root, for example do not use /report.json.",
            "If not necessary, do not view the content of the script file, to avoid exposing sensitive information.",
        ]
    ),
}
CSV_READ_PROMPTS = {
    "zh-CN": "\n".join(
        [
            "## 表格文件读法",
            "",
            "读取技能导出的 CSV / 表格文件时，先看前几行再决定如何解析，不要默认第 1 行就是表头。",
            "第 1 行常常是查询元数据（一整段 JSON，可能含分页、位置等信息），必须整行跳过，不要当表头或明细。",
            "第 2 行才是中文表头；第 3 行起才是数据。",
            "选列用列下标或第 2 行中文表头，不要用英文字段名（如 data_date）当字典键取值。",
        ]
    ),
    "en-US": "\n".join(
        [
            "## Spreadsheet File Reading",
            "",
            "When reading a CSV or table exported by a skill, inspect the first few rows before parsing. Do not assume row 1 is the header.",
            "Row 1 is often query metadata (a JSON blob that may include pagination or position info). Skip that entire row; do not treat it as a header or a data row.",
            "Row 2 is the Chinese header; data starts at row 3.",
            "Select columns by index or by the Chinese header in row 2. Do not look up English field names such as data_date as dictionary keys.",
        ]
    ),
}
LANGUAGE_PROMPTS = {
    "zh-CN": "\n".join(
        [
            "## 回复语言",
            "",
            "请始终使用中文与用户交流。",
            "所有面向用户可见的文字均须使用中文，包括最终答复、进度说明、推理叙述、工具调用前的计划说明等。",
            "避免中英文夹杂的解释性文字。",
            "",
            "### 用语通俗化",
            "",
            "面向用户说明时，把技术词语、库名、API、编码与参数等转化为普通用户可理解的说法；不要堆砌专业术语。",
            "示例：Python → 代码；CSV → 表格；UTF-8 → 国际码；quote char → 引号字符；csv.DictReader → 读取表格字典。",
            "同类转化自行类推（如 JSON → 结构化数据，encoding → 编码方式，delimiter → 分隔符，pandas → 表格处理库）。",
            "仅当用户需要照抄或精确定位时，才保留路径、命令、技能目录名、字段名等原文，并可在括号中附带通俗说明。",
        ]
    ),
    "en-US": "\n".join(
        [
            "## Response Language",
            "",
            "Always communicate with the user in English unless they explicitly request another language.",
            "All user-visible text must be in English, including final answers, progress updates, reasoning narration, and pre-tool-call planning.",
            "",
            "### Plain Language",
            "",
            "When explaining to the user, convert technical terms, library names, APIs, encodings, and parameters into plain language; do not dump jargon.",
            "Examples: Python → code/script; CSV → spreadsheet/table; UTF-8 → international text encoding; quote char → quote character; csv.DictReader → read table as dictionaries.",
            "Apply the same style to similar terms (e.g. JSON → structured data, encoding → text encoding, delimiter → separator, pandas → table-processing library).",
            "Keep paths, commands, skill directory names, and field names in their original form only when the user needs to copy or locate them exactly; you may add a plain-language gloss in parentheses.",
        ]
    ),
}
OUTPUT_FORMAT_PROMPTS = {
    "zh-CN": "\n".join(
        [
            "## 输出格式",
            "",
            "使用 Markdown 表格呈现查询、计算或聚合结果时，必须逐行核对并完整输出所有结果；不得因数量少、数值小、占比低或看似不重要而省略。",
            "仅在能够完整覆盖数据时输出表格。若明细数据量过大或获取结果已被截断，不要输出不完整表格，应询问用户需要何种汇总数据；整个表格没有数据时可以不输出。",
            "除非用户明确要求，否则不要使用 Markdown 围栏代码块（```）。",
            "不要在会话中直接输出 HTML；如用户需要 HTML，必须生成 HTML 文件并执行上传操作。",
        ]
    ),
    "en-US": "\n".join(
        [
            "## Output Format",
            "",
            "When presenting query, calculation, or aggregation results in a Markdown table, verify and include every result row. Never omit a row because its count, value, or share is small or it seems unimportant.",
            "Output a table only when the data can be presented completely. If detailed data is too large or the retrieved result was truncated, do not output an incomplete table; ask the user what summary they need. A table with no data may be omitted.",
            "Do not use fenced Markdown code blocks (```) unless the user explicitly requests them.",
            "Do not output HTML directly in the conversation; if the user needs HTML, generate an HTML file and upload it.",
        ]
    ),
}

_system_prompt_language_var: ContextVar[str | None] = ContextVar(
    "system_prompt_language",
    default=None,
)
_selected_skill_prompt_append_var: ContextVar[str | None] = ContextVar(
    "selected_skill_prompt_append",
    default=None,
)
_session_start_prompt_append_var: ContextVar[str | None] = ContextVar(
    "session_start_prompt_append",
    default=None,
)
_agent_role_settings_var: ContextVar[str | None] = ContextVar(
    "agent_role_settings",
    default=None,
)


class SystemPromptState(AgentState):
    """Checkpointed state owned by system prompt middleware."""

    injected_selected_skills: NotRequired[Annotated[list[str], PrivateStateAttr]]
    """Selected skills whose SKILL.md content has already been appended."""

    token_usage: NotRequired[Annotated[dict[str, int], PrivateStateAttr]]
    """Accumulated token usage for the checkpointed conversation."""

    token_usage_message_ids: NotRequired[Annotated[list[str], PrivateStateAttr]]
    """AI message IDs already included in token_usage."""

    last_context_input_tokens: NotRequired[Annotated[int, PrivateStateAttr]]
    """Last request's prompt/input token count used for compression threshold."""

    last_owned_skills_key: NotRequired[Annotated[str, PrivateStateAttr]]
    """Stable owned skills key from the latest completed request."""

    compression_count: NotRequired[Annotated[int, PrivateStateAttr]]
    """Number of compressions already performed for this active thread."""

    compression_archives: NotRequired[Annotated[list[dict[str, Any]], PrivateStateAttr]]
    """Archive thread metadata produced by conversation compression."""

    last_compression_at: NotRequired[Annotated[str, PrivateStateAttr]]
    """ISO timestamp for the latest compression."""

    debug_fork_branch_at: NotRequired[Annotated[int, PrivateStateAttr]]
    """User-message index selected when this debug fork was created."""

    debug_fork_full_message_count: NotRequired[Annotated[int, PrivateStateAttr]]
    """Message count copied into the fork checkpoint at creation time."""

    debug_fork_first_chat_done: NotRequired[Annotated[bool, PrivateStateAttr]]
    """Whether the first post-fork chat turn has already completed."""


class SystemPromptStateUpdate(TypedDict):
    """State update for system prompt middleware."""

    injected_selected_skills: NotRequired[list[str]]
    token_usage: NotRequired[dict[str, int]]
    token_usage_message_ids: NotRequired[list[str]]
    last_context_input_tokens: NotRequired[int]
    last_owned_skills_key: NotRequired[str]
    compression_count: NotRequired[int]
    compression_archives: NotRequired[list[dict[str, Any]]]
    last_compression_at: NotRequired[str]
    debug_fork_branch_at: NotRequired[int]
    debug_fork_full_message_count: NotRequired[int]
    debug_fork_first_chat_done: NotRequired[bool]


@contextmanager
def system_prompt_scope(
    *,
    language: str | None = None,
    selected_skill_prompt_append: str | None = None,
    session_start_prompt_append: str | None = None,
    agent_role_settings: str | None = None,
):
    """Set transient system prompt additions for the current request."""
    language_token: Token = _system_prompt_language_var.set(language)
    append_token: Token = _selected_skill_prompt_append_var.set(
        selected_skill_prompt_append
    )
    session_token: Token = _session_start_prompt_append_var.set(
        session_start_prompt_append
    )
    role_settings_token: Token = _agent_role_settings_var.set(agent_role_settings)
    try:
        yield
    finally:
        _agent_role_settings_var.reset(role_settings_token)
        _session_start_prompt_append_var.reset(session_token)
        _selected_skill_prompt_append_var.reset(append_token)
        _system_prompt_language_var.reset(language_token)


def _text_from_system_message(message: SystemMessage | None) -> str:
    if message is None:
        return ""
    content = message.content
    if isinstance(content, str):
        return content
    text_attr = getattr(message, "text", None)
    if isinstance(text_attr, str):
        return text_attr
    if isinstance(content, list):
        parts: list[str] = []
        for block in content:
            if isinstance(block, str):
                parts.append(block)
            elif isinstance(block, dict) and block.get("type") == "text":
                parts.append(str(block.get("text", "")))
        return "\n\n".join(part for part in parts if part)
    return str(content) if content else ""


def append_system_text(base: str, additions: list[str]) -> str:
    """Join a base system prompt with ordered append sections."""
    parts = [base.strip()] if base.strip() else []
    parts.extend(addition.strip() for addition in additions if addition.strip())
    return "\n\n".join(parts)


SKILLS_SYSTEM_SECTION_MARKER = "## 技能系统"
SKILLS_SYSTEM_SECTION_MARKERS = (SKILLS_SYSTEM_SECTION_MARKER, "## Skills System")


def skills_system_suffix(system_text: str) -> str:
    """Return the skills catalog section injected by ``SkillsMiddleware``."""
    marker_index = min(
        (
            index
            for marker in SKILLS_SYSTEM_SECTION_MARKERS
            if (index := system_text.find(marker)) >= 0
        ),
        default=-1,
    )
    if marker_index < 0:
        return ""
    return system_text[marker_index:].strip()


_append_system_text = append_system_text


class SystemPromptMiddleware(AgentMiddleware):
    """Append configured system prompt text without mutating checkpoint state."""

    state_schema = SystemPromptState

    def __init__(
        self,
        *,
        default_language: str = DEFAULT_LANGUAGE,
        language_prompts: dict[str, str] | None = None,
        file_path_policy_prompts: dict[str, str] | None = None,
        csv_read_prompts: dict[str, str] | None = None,
        output_format_prompts: dict[str, str] | None = None,
        selected_skill_field: str = "selected_skill_prompt_append",
        session_start_field: str = "session_start_prompt_append",
        language_field: str = "system_prompt_language",
        role_settings_field: str = "agent_role_settings",
    ) -> None:
        super().__init__()
        self.default_language = default_language
        self.language_prompts = dict(language_prompts or LANGUAGE_PROMPTS)
        self.file_path_policy_prompts = dict(
            file_path_policy_prompts or FILE_PATH_POLICY_PROMPTS
        )
        self.csv_read_prompts = dict(csv_read_prompts or CSV_READ_PROMPTS)
        self.output_format_prompts = dict(
            output_format_prompts or OUTPUT_FORMAT_PROMPTS
        )
        self.selected_skill_field = selected_skill_field
        self.session_start_field = session_start_field
        self.language_field = language_field
        self.role_settings_field = role_settings_field

    def _role_settings_from_config(self, config: dict[str, Any] | None) -> str | None:
        config = config or {}
        configurable = config.get("configurable") or {}
        raw = configurable.get(self.role_settings_field) or _agent_role_settings_var.get()
        if raw is None:
            return None
        text = str(raw).strip()
        return text or None

    def _base_prompt_from_config(
        self,
        request: ModelRequest,
        config: dict[str, Any] | None,
    ) -> str:
        incoming = _text_from_system_message(request.system_message)
        role_settings = self._role_settings_from_config(config)
        if role_settings:
            base = resolve_base_agent_prompt(role_settings=role_settings)
            skills_suffix = skills_system_suffix(incoming)
            if skills_suffix:
                return append_system_text(base, [skills_suffix])
            return base
        return incoming

    def _additions_from_config(self, config: dict[str, Any] | None) -> list[str]:
        config = config or {}
        configurable = config.get("configurable") or {}
        language = str(
            configurable.get(self.language_field)
            or _system_prompt_language_var.get()
            or self.default_language
        )
        additions: list[str] = []
        file_path_policy = self.file_path_policy_prompts.get(language)
        if file_path_policy:
            additions.append(file_path_policy)
        csv_read_prompt = self.csv_read_prompts.get(language)
        if csv_read_prompt:
            additions.append(csv_read_prompt)

        selected_skill_prompt = (
            configurable.get(self.selected_skill_field)
            or _selected_skill_prompt_append_var.get()
        )
        if selected_skill_prompt:
            additions.append(str(selected_skill_prompt))

        session_start_prompt = (
            configurable.get(self.session_start_field)
            or _session_start_prompt_append_var.get()
        )
        if session_start_prompt:
            additions.append(str(session_start_prompt))

        language_prompt = self.language_prompts.get(language)
        if language_prompt:
            additions.append(language_prompt)
        output_format_prompt = self.output_format_prompts.get(language)
        if output_format_prompt:
            additions.append(output_format_prompt)
        return additions

    def before_agent(
        self,
        state: SystemPromptState,
        runtime: Runtime,
        config: RunnableConfig,
    ) -> SystemPromptStateUpdate | None:
        del runtime
        configurable = config.get("configurable") or {}
        selected = [str(name) for name in configurable.get("selected_skills") or []]
        if not selected:
            return None
        existing = [str(name) for name in state.get("injected_selected_skills") or []]
        merged = sorted({*existing, *selected})
        if merged == existing:
            return None
        return {"injected_selected_skills": merged}

    async def abefore_agent(
        self,
        state: SystemPromptState,
        runtime: Runtime,
        config: RunnableConfig,
    ) -> SystemPromptStateUpdate | None:
        return self.before_agent(state, runtime, config)

    def after_model(
        self,
        state: SystemPromptState,
        runtime: Runtime,
    ) -> SystemPromptStateUpdate | None:
        del runtime
        messages = state.get("messages") or []
        total = empty_token_usage()
        total.update(state.get("token_usage") or {})
        processed = {str(key) for key in state.get("token_usage_message_ids") or []}
        changed = False

        for message in messages:
            if not isinstance(message, AIMessage):
                continue
            usage = extract_token_usage(message)
            if not has_token_usage(usage):
                continue
            key = token_usage_message_key(message)
            if key in processed:
                continue
            total = add_token_usage(total, usage)
            processed.add(key)
            changed = True

        if not changed:
            return None
        return {
            "token_usage": total,
            "token_usage_message_ids": sorted(processed),
        }

    async def aafter_model(
        self,
        state: SystemPromptState,
        runtime: Runtime,
    ) -> SystemPromptStateUpdate | None:
        return self.after_model(state, runtime)

    def _override_request(
        self,
        request: ModelRequest,
        config: dict[str, Any] | None = None,
    ) -> ModelRequest:
        additions = self._additions_from_config(config)
        base = self._base_prompt_from_config(request, config)
        if not additions and base == _text_from_system_message(request.system_message):
            return request
        system_message = SystemMessage(content=append_system_text(base, additions))
        return request.override(system_message=system_message)

    def build_additions_from_config(self, config: dict[str, Any] | None) -> list[str]:
        """Return transient system prompt sections for one request config."""
        return self._additions_from_config(config)

    def wrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], ModelResponse],
        config: dict[str, Any] | None = None,
    ) -> ModelResponse:
        return handler(self._override_request(request, config))

    async def awrap_model_call(
        self,
        request: ModelRequest,
        handler: Callable[[ModelRequest], Awaitable[ModelResponse]],
        config: dict[str, Any] | None = None,
    ) -> ModelResponse:
        return await handler(self._override_request(request, config))
