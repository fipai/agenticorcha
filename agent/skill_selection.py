"""Validate per-request owned/selected skills against the live skill catalog."""

from __future__ import annotations

import json
from collections.abc import Iterable, Mapping
from typing import TYPE_CHECKING, TypedDict

if TYPE_CHECKING:
    from agent.local_command_sandbox import LocalCommandSandbox

MAX_SELECTED_SKILLS = 5
SYSTEM_SKILL_PREFIX = "0_"


class SkillRequiredEnvKeys(TypedDict):
    """Phase P1-C: declare the env vars a skill needs.

    Skill ``SKILL.md`` YAML frontmatter exposes this as the key
    ``metadata.required_env_keys`` (string-encoded JSON list, since the
    Agent Skills spec keeps ``metadata`` as ``dict[str, str]``).

    Example SKILL.md frontmatter::

        ---
        name: fast-search
        metadata:
          required_env_keys: '["DATAHUB_QUERY_URL","X_OPEN_RETRIEVE_API_KEY"]'
        ---
    """

    name: str
    required_env_keys: list[str]


# Env vars we always want inside the sandbox regardless of skill declarations.
# Kept narrow on purpose — adding to this list weakens the "minimum env"
# guarantee. See docs/execute-managed-execd.md.
DEFAULT_ALWAYS_ON_ENV_KEYS: frozenset[str] = frozenset(
    {"MPLCONFIGDIR", "PYTHONUNBUFFERED"}
)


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


def required_env_keys_for_skill(metadata: Mapping[str, object]) -> list[str]:
    """Phase P1-C: parse ``required_env_keys`` from a skill's metadata block.

    Accepts a JSON-encoded list string under ``metadata["metadata"][
    "required_env_keys"]``. Returns an empty list when the key is absent,
    malformed, or not a list — failing open so old skills stay executable.
    """
    block = metadata.get("metadata")
    if not isinstance(block, Mapping):
        return []
    raw = block.get("required_env_keys")
    if not isinstance(raw, str) or not raw.strip():
        return []
    try:
        parsed = json.loads(raw)
    except json.JSONDecodeError:
        return []
    if not isinstance(parsed, list):
        return []
    out: list[str] = []
    for item in parsed:
        if isinstance(item, str):
            cleaned = item.strip()
            if cleaned:
                out.append(cleaned)
    return out


def narrow_envs_by_required_keys(
    envs: Mapping[str, str] | None,
    required_keys: Iterable[str] | None,
    *,
    always_on_keys: Iterable[str] = DEFAULT_ALWAYS_ON_ENV_KEYS,
) -> dict[str, str]:
    """Phase P1-C: keep only env vars the current skill set actually needs.

    ``required_keys`` is the union of ``required_env_keys_for_skill`` across
    the visible skills. ``always_on_keys`` (default
    :data:`DEFAULT_ALWAYS_ON_ENV_KEYS`) is always preserved. When
    ``required_keys`` is ``None`` or empty the function is a no-op — the
    sandbox falls back to the existing "pass everything" behavior so legacy
    skills without declarations keep working.
    """
    if not envs:
        return {}
    required_set = {k for k in (required_keys or []) if k}
    if not required_set:
        return dict(envs)
    keep = set(always_on_keys) | required_set
    return {k: v for k, v in envs.items() if k in keep}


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

