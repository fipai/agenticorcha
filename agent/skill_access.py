"""Per-request agent context: user_id, skills, and stream log."""

from __future__ import annotations

from contextlib import contextmanager
from contextvars import ContextVar, Token
from dataclasses import dataclass
from typing import TYPE_CHECKING

from agent.skill_paths import skill_disk_folder

if TYPE_CHECKING:
    from shared.stream_log import StreamLog


@dataclass(frozen=True)
class AgentRequestScope:
    """One chat request: identity, owned skills, selected skills, and logging."""

    owned_skills: tuple[str, ...]
    selected_skills: tuple[str, ...]
    user_id: str | None = None
    private_skill_owners: tuple[tuple[str, str], ...] = ()

    def private_skill_owner_map(self) -> dict[str, str]:
        return dict(self.private_skill_owners)

    def disk_folder_for(self, logical_name: str) -> str:
        """Resolve a logical skill name to its on-disk folder under ``skills/``."""
        return skill_disk_folder(logical_name, self.private_skill_owner_map())

    @property
    def allowed_for_filesystem(self) -> frozenset[str]:
        """Owned logical skill names for ls/read/glob/grep under skills paths."""
        return frozenset(self.owned_skills)

    def visible_skills_for_execute(self) -> tuple[str, ...]:
        """Proot whitelist for ``execute`` uses owned logical skill names."""
        return self.owned_skills


# Backward-compatible alias
SkillAccessScope = AgentRequestScope

_request_scope_var: ContextVar[AgentRequestScope | None] = ContextVar(
    "agent_request_scope",
    default=None,
)
_request_stream_log_var: ContextVar[StreamLog | None] = ContextVar(
    "agent_request_stream_log",
    default=None,
)


def get_agent_request_scope() -> AgentRequestScope | None:
    return _request_scope_var.get()


def get_skill_access() -> AgentRequestScope | None:
    """Alias for filesystem ACL helpers."""
    return get_agent_request_scope()


def get_request_stream_log() -> StreamLog | None:
    return _request_stream_log_var.get()


def _set_request_scope(scope: AgentRequestScope) -> Token:
    return _request_scope_var.set(scope)


def _reset_request_scope(token: Token) -> None:
    _request_scope_var.reset(token)


def _set_request_stream_log(log: StreamLog | None) -> Token:
    return _request_stream_log_var.set(log)


def _reset_request_stream_log(token: Token) -> None:
    _request_stream_log_var.reset(token)


@contextmanager
def agent_request_scope(
    *,
    owned_skills: list[str],
    selected_skills: list[str],
    user_id: str | None = None,
    private_skill_owners: dict[str, str] | None = None,
    stream_log: StreamLog | None = None,
):
    """Set per-request sandbox/filesystem context for the current asyncio task."""
    scope_token = _set_request_scope(
        AgentRequestScope(
            owned_skills=tuple(owned_skills),
            selected_skills=tuple(selected_skills),
            user_id=user_id,
            private_skill_owners=tuple(
                sorted((private_skill_owners or {}).items())
            ),
        )
    )
    log_token = _set_request_stream_log(stream_log)
    try:
        yield
    finally:
        _reset_request_stream_log(log_token)
        _reset_request_scope(scope_token)


@contextmanager
def skill_access_scope(
    *,
    owned_skills: list[str],
    selected_skills: list[str],
):
    """Backward-compatible scope without user_id / stream_log."""
    with agent_request_scope(
        owned_skills=owned_skills,
        selected_skills=selected_skills,
    ):
        yield
