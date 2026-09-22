"""Validate per-request owned/selected skills against the live skill catalog."""

from __future__ import annotations

import json
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from agent.local_command_sandbox import LocalCommandSandbox

MAX_SELECTED_SKILLS = 5
SYSTEM_SKILL_PREFIX = "0_"


def list_skill_catalog(sandbox: LocalCommandSandbox) -> list[str]:
    """Skills available in the store (sandbox ``/app/skills`` directories)."""
    from agent.skill_catalog import list_sandbox_skill_names

    return list_sandbox_skill_names(sandbox)


def selection_key(owned_skills: list[str], selected_skills: list[str]) -> str:
    """Stable key for checkpoint skills_metadata invalidation."""
    payload = {
        "owned": sorted(owned_skills),
        "selected": sorted(selected_skills),
    }
    return json.dumps(payload, sort_keys=True)


def normalize_skill_name(name: str) -> str:
    """Normalize API skill names to host skill folder names.

    Upstream may send system skills as ``0_<skill-name>``. The ``0_`` marker is
    metadata, not part of the local skill folder name.
    """
    normalized = str(name).strip()
    if normalized.startswith(SYSTEM_SKILL_PREFIX):
        normalized = normalized[len(SYSTEM_SKILL_PREFIX) :].strip()
    return normalized


def resolve_skill_selection(
    *,
    catalog: list[str],
    owned: list[str],
    selected: list[str],
) -> tuple[list[str], list[str]]:
    """Validate ``owned`` and ``selected`` against the store catalog.

    Returns normalized lists (catalog order for owned, owned order for selected).
    """
    if not owned:
        msg = "owned_skills must contain at least one skill"
        raise ValueError(msg)
    if len(selected) > MAX_SELECTED_SKILLS:
        msg = f"selected_skills must contain at most {MAX_SELECTED_SKILLS} skills"
        raise ValueError(msg)

    normalized_owned = [normalize_skill_name(name) for name in owned]
    normalized_selected = [normalize_skill_name(name) for name in selected]
    normalized_owned = [name for name in normalized_owned if name]
    normalized_selected = [name for name in normalized_selected if name]
    if not normalized_owned:
        msg = "owned_skills must contain at least one skill"
        raise ValueError(msg)

    catalog_set = set(catalog)
    owned_set = set(normalized_owned)
    unknown_selected = [name for name in normalized_selected if name not in owned_set]
    if unknown_selected:
        msg = f"selected_skills must be subset of owned_skills: {unknown_selected}"
        raise ValueError(msg)

    owned_normalized = [name for name in catalog if name in owned_set]
    extra_owned = sorted(name for name in owned_set if name not in catalog_set)
    owned_normalized.extend(extra_owned)
    selected_normalized = [
        name for name in owned_normalized if name in set(normalized_selected)
    ]
    if normalized_selected and not selected_normalized:
        msg = "selected_skills must contain at least one owned skill"
        raise ValueError(msg)
    return owned_normalized, selected_normalized
