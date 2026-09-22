"""Shared factory for sandbox-backed single agents with skills enabled."""

from __future__ import annotations

import json
import os
from pathlib import Path

from agent import filesystem_limits  # noqa: F401 - patch deepagents read_file defaults before agent creation

from deepagents import create_deep_agent
from deepagents.backends.composite import CompositeBackend
from deepagents.backends.protocol import FileInfo, GlobResult, GrepMatch, GrepResult
from langchain_core.runnables import RunnableConfig
from langgraph.checkpoint.base import BaseCheckpointSaver

from agent.compact_todo_list import install_compact_write_todos
from agent.filtered_skills_middleware import FilteredSkillsMiddleware
from agent.local_command_sandbox import LocalCommandSandbox
from agent.model_config import ModelConfig
from agent.local_model import create_chat_model_from_config, create_local_model
from agent.scoped_skill_filesystem import (
    ScopedSkillFilesystemBackend,
    scoped_skill_filesystem_enabled_from_environment,
)
from agent.skill_catalog import (
    LocalFilesystemSkillCatalog,
    SkillCatalog,
    create_default_skill_catalog,
    create_filtered_skill_catalog,
    list_available_skill_names,
)
from agent.agent_identity import apply_agent_identity_prompt
from shared.stream_log import StreamLog
from agent.system_prompt_middleware import SystemPromptMiddleware
from agent.tool_description_middleware import ToolDescriptionMiddleware
from agent.tool_time_footer_middleware import ToolTimeFooterMiddleware

apply_agent_identity_prompt()

DEFAULT_SANDBOX_BASE_URL = os.environ.get("SANDBOX_BASE_URL", "http://localhost:44772")
DEFAULT_SANDBOX_ACCESS_TOKEN = os.environ.get("SANDBOX_ACCESS_TOKEN", "dev")
PROJECT_ROOT = Path(__file__).resolve().parent
LOCAL_SKILLS_DIR = PROJECT_ROOT / "skills"
SKILLS_ROUTE_PREFIX = "/app/skills/"

install_compact_write_todos()


def _dedupe_file_infos_by_path(entries: list[FileInfo] | None) -> list[FileInfo]:
    if not entries:
        return []
    seen: set[str] = set()
    deduped: list[FileInfo] = []
    for entry in entries:
        path = str(entry.get("path", ""))
        if not path or path in seen:
            continue
        seen.add(path)
        deduped.append(entry)
    return deduped


def _dedupe_grep_matches(matches: list[GrepMatch] | None) -> list[GrepMatch]:
    if not matches:
        return []
    seen: set[tuple[str, int, str]] = set()
    deduped: list[GrepMatch] = []
    for match in matches:
        path = str(match.get("path", ""))
        line = int(match.get("line", 0) or 0)
        text = str(match.get("text", ""))
        key = (path, line, text)
        if not path or key in seen:
            continue
        seen.add(key)
        deduped.append(match)
    return deduped


class SandboxCompositeBackend(CompositeBackend):
    """Composite backend that dedupes merged glob/grep results.

    Root-level globs query both the default sandbox and routed ``/app/skills/``
    backend, which share the same inner sandbox and can return duplicate paths.
    """

    def glob(self, pattern: str, path: str | None = None) -> GlobResult:
        result = super().glob(pattern, path=path)
        if result.error or not result.matches:
            return result
        return GlobResult(
            matches=_dedupe_file_infos_by_path(result.matches),
            error=result.error,
        )

    async def aglob(self, pattern: str, path: str | None = None) -> GlobResult:
        result = await super().aglob(pattern, path=path)
        if result.error or not result.matches:
            return result
        return GlobResult(
            matches=_dedupe_file_infos_by_path(result.matches),
            error=result.error,
        )

    def grep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        result = super().grep(pattern, path=path, glob=glob)
        if result.error or not result.matches:
            return result
        return GrepResult(
            matches=_dedupe_grep_matches(result.matches),
            error=result.error,
        )

    async def agrep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        result = await super().agrep(pattern, path=path, glob=glob)
        if result.error or not result.matches:
            return result
        return GrepResult(
            matches=_dedupe_grep_matches(result.matches),
            error=result.error,
        )


def scoped_skill_sandbox_backend(sandbox: LocalCommandSandbox) -> ScopedSkillFilesystemBackend:
    """Skill paths via sandbox; ACL filtered per request via ``skill_access``."""
    return ScopedSkillFilesystemBackend(
        sandbox,
        skills_route_prefix=SKILLS_ROUTE_PREFIX.rstrip("/"),
    )


def skill_catalog_routes(
    sandbox: LocalCommandSandbox | object,
    *,
    enabled: bool | None = None,
) -> dict[str, ScopedSkillFilesystemBackend]:
    """Route ``/app/skills/`` to the scoped sandbox backend when enabled."""
    if enabled is None:
        enabled = scoped_skill_filesystem_enabled_from_environment()
    if not enabled:
        return {}
    scoped = scoped_skill_sandbox_backend(sandbox)
    return {
        SKILLS_ROUTE_PREFIX: scoped,
    }


def skill_discovery_backend_and_sources(
    *,
    catalog: SkillCatalog,
    agent_backend: SandboxCompositeBackend,
) -> tuple[object, list[str]]:
    """Return backend + source paths for loading ``SKILL.md`` metadata."""
    if scoped_skill_filesystem_enabled_from_environment():
        return agent_backend, [SKILLS_ROUTE_PREFIX]
    return catalog.backend(), [catalog.source_path()]

DEFAULT_SANDBOX_ENVS: dict[str, str] = {
    "MPLCONFIGDIR": "/tmp/matplotlib-cache",
    "PYTHONUNBUFFERED": "1",
}

# Agent 进程环境 → 沙盒 /command envs 透传（非空才注入）。
# TODO: 按技能元数据（required_env_keys 等）过滤可见项，见 docs/skill-governance.md。
# 勿改回写在 execd 进程环境上。
SANDBOX_PASSTHROUGH_ENV_NAMES: tuple[str, ...] = (
    "SKILL_CREATE_CALLBACK_URL",
    "X_OPEN_RETRIEVE_API_KEY",
    "DATAHUB_QUERY_URL",
)


def load_sandbox_envs_from_environment() -> dict[str, str]:
    """Load extra sandbox env vars from ``SANDBOX_ENVS`` JSON object."""
    raw = os.environ.get("SANDBOX_ENVS")
    if not raw:
        return {}
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as exc:
        msg = f"SANDBOX_ENVS must be a JSON object, got invalid JSON: {exc}"
        raise ValueError(msg) from exc
    if not isinstance(data, dict):
        msg = "SANDBOX_ENVS must be a JSON object mapping env names to strings"
        raise ValueError(msg)
    return {str(key): str(value) for key, value in data.items()}


def load_passthrough_sandbox_envs() -> dict[str, str]:
    """Copy named agent env vars into sandbox command envs when non-empty."""
    out: dict[str, str] = {}
    for name in SANDBOX_PASSTHROUGH_ENV_NAMES:
        value = os.environ.get(name, "").strip()
        if value:
            out[name] = value
    return out


def proot_enabled_from_environment() -> bool:
    """Return whether proot wrapping is enabled via ``SANDBOX_ENABLE_PROOT``.

    Enabled by default when unset. Set ``0``, ``false``, ``no``, or ``off`` to disable.
    """
    raw = os.environ.get("SANDBOX_ENABLE_PROOT")
    if raw is None or not raw.strip():
        return True
    return raw.strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def load_visible_skills_from_environment() -> list[str]:
    """Load skill folder names from comma-separated ``SANDBOX_VISIBLE_SKILLS``."""
    raw = os.environ.get("SANDBOX_VISIBLE_SKILLS", "")
    if not raw.strip():
        return []
    return [part.strip() for part in raw.split(",") if part.strip()]


def sandbox_access_token_from_environment() -> str:
    """Return the token used by the execd ``X-EXECD-ACCESS-TOKEN`` header."""
    return os.environ.get("SANDBOX_ACCESS_TOKEN", DEFAULT_SANDBOX_ACCESS_TOKEN)


def skills_deploy_base_url_from_environment() -> str:
    """Return the skills deploy execd URL (falls back to ``SANDBOX_BASE_URL``)."""
    raw = os.environ.get("SANDBOX_SKILLS_DEPLOY_BASE_URL", "").strip()
    if raw:
        return raw
    return DEFAULT_SANDBOX_BASE_URL


def resolve_sandbox_envs(
    sandbox_envs: dict[str, str] | None = None,
    *,
    include_defaults: bool = True,
) -> dict[str, str]:
    """Merge default, environment, and caller-provided sandbox env vars."""
    merged: dict[str, str] = {}
    if include_defaults:
        merged.update(DEFAULT_SANDBOX_ENVS)
    merged.update(load_sandbox_envs_from_environment())
    merged.update(load_passthrough_sandbox_envs())
    if sandbox_envs:
        merged.update(sandbox_envs)
    return merged


def create_default_skill_catalog_from_project() -> LocalFilesystemSkillCatalog:
    """Return the project-local skill catalog under ``skills/``."""
    return create_default_skill_catalog(PROJECT_ROOT)


def create_sandbox_backend(
    *,
    stream_output: bool = False,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
    enable_proot: bool | None = None,
    visible_skills: list[str] | None = None,
) -> LocalCommandSandbox:
    """Create the local command sandbox backend."""
    log = stream_log or StreamLog()
    proot_enabled = (
        proot_enabled_from_environment()
        if enable_proot is None
        else enable_proot
    )
    skills = (
        load_visible_skills_from_environment()
        if visible_skills is None
        else visible_skills
    )
    return LocalCommandSandbox(
        base_url=DEFAULT_SANDBOX_BASE_URL,
        access_token=sandbox_access_token_from_environment(),
        stream_output=stream_output,
        output_writer=(lambda text: log.chunk("stdout", text)) if stream_output else None,
        stderr_writer=(lambda text: log.chunk("stderr", text)) if stream_output else None,
        stream_log=log,
        envs=resolve_sandbox_envs(
            sandbox_envs,
            include_defaults=include_default_envs,
        ),
        enable_proot=proot_enabled,
        visible_skills=skills,
    )


def create_skills_deploy_sandbox_backend(
    *,
    stream_output: bool = False,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
) -> LocalCommandSandbox:
    """Create a sandbox client for platform skill deploy (``POST /files`` under configured prefixes)."""
    log = stream_log or StreamLog()
    return LocalCommandSandbox(
        base_url=skills_deploy_base_url_from_environment(),
        access_token=sandbox_access_token_from_environment(),
        stream_output=stream_output,
        output_writer=(lambda text: log.chunk("stdout", text)) if stream_output else None,
        stderr_writer=(lambda text: log.chunk("stderr", text)) if stream_output else None,
        stream_log=log,
        envs=resolve_sandbox_envs(
            sandbox_envs,
            include_defaults=include_default_envs,
        ),
        enable_proot=False,
        visible_skills=[],
    )


def create_agent_backend(
    *,
    stream_output: bool = False,
    skill_catalog: SkillCatalog | None = None,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
    enable_proot: bool | None = None,
    visible_skills: list[str] | None = None,
) -> SandboxCompositeBackend:
    """Create a composite backend: sandbox execution + sandbox skill file routes."""
    catalog = skill_catalog or create_default_skill_catalog_from_project()
    _ = catalog  # catalog retained for callers; skill files are read in sandbox
    sandbox = create_sandbox_backend(
        stream_output=stream_output,
        sandbox_envs=sandbox_envs,
        include_default_envs=include_default_envs,
        stream_log=stream_log,
        enable_proot=enable_proot,
        visible_skills=visible_skills,
    )
    return SandboxCompositeBackend(
        default=sandbox,
        routes=skill_catalog_routes(sandbox),
    )


def create_sandbox_agent(
    *,
    stream_output: bool = False,
    skill_catalog: SkillCatalog | None = None,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
    enable_proot: bool | None = None,
    visible_skills: list[str] | None = None,
    checkpointer: BaseCheckpointSaver | None = None,
    owned_skill_names: list[str] | None = None,
    model_config: ModelConfig | None = None,
):
    """Create a single agent with local skill discovery and sandbox execution.

    Returns:
        Tuple of ``(agent, sandbox_backend)``.
    """
    catalog = skill_catalog or create_default_skill_catalog_from_project()
    sandbox = create_sandbox_backend(
        stream_output=stream_output,
        sandbox_envs=sandbox_envs,
        include_default_envs=include_default_envs,
        stream_log=stream_log,
        enable_proot=enable_proot,
        visible_skills=visible_skills,
    )
    backend = SandboxCompositeBackend(
        default=sandbox,
        routes=skill_catalog_routes(sandbox),
    )
    skills_backend, skills_sources = skill_discovery_backend_and_sources(
        catalog=catalog,
        agent_backend=backend,
    )
    chat_model = (
        create_chat_model_from_config(model_config)
        if model_config is not None
        else create_local_model()
    )
    if owned_skill_names is not None:
        system_prompt_middleware = SystemPromptMiddleware()
        tool_description_middleware = ToolDescriptionMiddleware()
        tool_time_footer_middleware = ToolTimeFooterMiddleware()
        skills_middleware = FilteredSkillsMiddleware(
            backend=skills_backend,
            sources=skills_sources,
            allowed_skill_names=owned_skill_names,
        )
        agent = create_deep_agent(
            model=chat_model,
            backend=backend,
            skills=None,
            middleware=[
                skills_middleware,
                system_prompt_middleware,
                tool_description_middleware,
                tool_time_footer_middleware,
            ],
            checkpointer=checkpointer,
        )
    elif scoped_skill_filesystem_enabled_from_environment():
        system_prompt_middleware = SystemPromptMiddleware()
        tool_description_middleware = ToolDescriptionMiddleware()
        tool_time_footer_middleware = ToolTimeFooterMiddleware()
        skills_middleware = FilteredSkillsMiddleware(
            backend=skills_backend,
            sources=skills_sources,
            allowed_skill_names=list_available_skill_names(),
        )
        agent = create_deep_agent(
            model=chat_model,
            backend=backend,
            skills=None,
            middleware=[
                skills_middleware,
                system_prompt_middleware,
                tool_description_middleware,
                tool_time_footer_middleware,
            ],
            checkpointer=checkpointer,
        )
    else:
        system_prompt_middleware = SystemPromptMiddleware()
        tool_description_middleware = ToolDescriptionMiddleware()
        tool_time_footer_middleware = ToolTimeFooterMiddleware()
        skills_middleware = FilteredSkillsMiddleware(
            backend=skills_backend,
            sources=skills_sources,
            allowed_skill_names=list_available_skill_names(),
        )
        agent = create_deep_agent(
            model=chat_model,
            backend=backend,
            skills=None,
            middleware=[
                skills_middleware,
                system_prompt_middleware,
                tool_description_middleware,
                tool_time_footer_middleware,
            ],
            checkpointer=checkpointer,
        )
    return agent, sandbox


def create_sandbox_agent_for_user(
    owned_skills: list[str],
    *,
    stream_output: bool = False,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
    enable_proot: bool | None = None,
    checkpointer: BaseCheckpointSaver | None = None,
    model_config: ModelConfig | None = None,
):
    """Create an agent scoped to a user's owned skills (listing + execute whitelist).

    When ``enable_proot`` is omitted, proot is enabled if ``SANDBOX_ENABLE_PROOT`` is
    set or ``owned_skills`` is non-empty (so ``ls /app/skills`` and ``execute`` see
    only whitelisted folders inside the sandbox).
    """
    if enable_proot is None:
        enable_proot = proot_enabled_from_environment() or bool(owned_skills)
    catalog = create_filtered_skill_catalog(owned_skills)
    return create_sandbox_agent(
        stream_output=stream_output,
        skill_catalog=catalog,
        sandbox_envs=sandbox_envs,
        include_default_envs=include_default_envs,
        stream_log=stream_log,
        enable_proot=enable_proot,
        visible_skills=list(owned_skills),
        checkpointer=checkpointer,
        owned_skill_names=list(owned_skills),
        model_config=model_config,
    )


def create_shared_sandbox_agent(
    *,
    stream_output: bool = False,
    sandbox_envs: dict[str, str] | None = None,
    include_default_envs: bool = True,
    stream_log: StreamLog | None = None,
    checkpointer: BaseCheckpointSaver | None = None,
    model_config: ModelConfig | None = None,
):
    """Create one demo agent per model; skill sets come from request configurable.

    Skill folder names are resolved from disk at runtime (see
    ``FilteredSkillsMiddleware``). ``visible_skills`` on the sandbox are set per
    request in the gateway.
    """
    catalog = create_default_skill_catalog_from_project()
    catalog_names = list_available_skill_names()
    return create_sandbox_agent(
        stream_output=stream_output,
        skill_catalog=catalog,
        sandbox_envs=sandbox_envs,
        include_default_envs=include_default_envs,
        stream_log=stream_log,
        enable_proot=proot_enabled_from_environment(),
        visible_skills=[],
        checkpointer=checkpointer,
        owned_skill_names=catalog_names,
        model_config=model_config,
    )


async def agent(config: RunnableConfig):
    """LangGraph-compatible agent factory entrypoint."""
    _ = config
    agent_instance, _sandbox = create_sandbox_agent()
    return agent_instance
