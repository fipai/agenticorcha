"""Reconstruct runtime system prompts for session history replay."""

from __future__ import annotations

import json
from typing import Any

from deepagents.middleware._utils import append_to_system_message
from langchain_core.messages import BaseMessage, HumanMessage, SystemMessage

from agent.agent_identity import resolve_base_agent_prompt
from agent.filtered_skills_middleware import FilteredSkillsMiddleware
from prompt_log import format_llm_input_delta, format_llm_input_for_debug
from agent.skill_catalog import create_filtered_skill_catalog, list_skills_by_names
from agent.system_prompt_middleware import SystemPromptMiddleware, append_system_text
from agent.tool_description_middleware import rewrite_tool_system_prompt


def _system_message_text(message: SystemMessage) -> str:
    """Return text content from a SystemMessage without leaking content-block keys."""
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


def reconstruct_runtime_system_prompt(
    owned_skills: list[str] | None,
    *,
    language: str = "zh-CN",
    role_settings: str | None = None,
) -> str:
    """Rebuild the combined system prompt used at model-call time."""
    base = resolve_base_agent_prompt(role_settings=role_settings)
    owned = list(owned_skills or [])
    catalog = create_filtered_skill_catalog(owned)
    skills, errors = list_skills_by_names(
        catalog.backend(),
        catalog.source_path(),
        owned,
    )
    skills_middleware = FilteredSkillsMiddleware(
        backend=catalog.backend(),
        sources=[catalog.source_path()],
        allowed_skill_names=owned,
    )
    skills_section = skills_middleware.system_prompt_template.format(
        skills_locations=skills_middleware._format_skills_locations(),
        skills_load_warnings=skills_middleware._format_skills_load_warnings(errors),
        skills_list=skills_middleware._format_skills_list(skills),
    )
    with_skills_message = append_to_system_message(
        SystemMessage(content=base),
        skills_section,
    )
    with_skills = _system_message_text(with_skills_message)
    prompt_middleware = SystemPromptMiddleware()
    additions = prompt_middleware.build_additions_from_config(
        {"configurable": {"system_prompt_language": language}}
    )
    return rewrite_tool_system_prompt(append_system_text(with_skills, additions))


def build_history_llm_input_events(
    messages: list[BaseMessage],
    owned_skills: list[str] | None,
    *,
    language: str = "zh-CN",
    role_settings: str | None = None,
) -> list[dict[str, Any]]:
    """Build debug llm_input replay events for each user turn."""
    if not messages:
        return []

    system_prompt = reconstruct_runtime_system_prompt(
        owned_skills,
        language=language,
        role_settings=role_settings,
    )
    events: list[dict[str, Any]] = []
    previous: dict[str, Any] | None = None
    call_index = 0
    for message_index, message in enumerate(messages):
        if not isinstance(message, HumanMessage):
            continue
        call_index += 1
        batch: list[BaseMessage] = [
            SystemMessage(content=system_prompt),
            *messages[: message_index + 1],
        ]
        current = format_llm_input_for_debug(batch)
        payload = format_llm_input_delta(current, previous=previous)
        previous = current
        events.append(
            {
                "event": f"debug:llm_input#{call_index}",
                "payload": json.dumps(
                    payload,
                    ensure_ascii=False,
                    indent=2,
                    default=str,
                ),
                "message_index": message_index,
            }
        )
    return events
