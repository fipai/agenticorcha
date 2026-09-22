"""Skill catalog abstraction decoupled from sandbox execution.

Skill discovery reads from a local catalog source today. Execution still happens
in the sandbox via ``LocalCommandSandbox``; later this module can swap in other
catalog providers without tying discovery to sandbox availability.
"""

from __future__ import annotations

from abc import ABC, abstractmethod
from pathlib import Path
from typing import TYPE_CHECKING

from collections.abc import Mapping

from deepagents.backends.filesystem import FilesystemBackend
from deepagents.middleware.skills import (
    SkillMetadata,
    _list_skills_with_errors,
    _skill_metadata_from_response,
)

from agent.guarded_filesystem import GuardedFilesystemBackend
from agent.skill_paths import skill_disk_folder

if TYPE_CHECKING:
    from deepagents.backends.protocol import BackendProtocol
    from agent.local_command_sandbox import LocalCommandSandbox

PROJECT_ROOT = Path(__file__).resolve().parent
DEFAULT_SKILLS_DIR = PROJECT_ROOT / "skills"


class SandboxSkillCatalogError(RuntimeError):
    """Failed to list skill folder names from sandbox ``ls /app/skills``."""


def parse_ls_skill_names(output: str) -> list[str]:
    """Parse ``ls -1`` lines into sorted skill folder names."""
    names: list[str] = []
    for line in output.splitlines():
        name = line.strip()
        if name and not name.startswith("."):
            names.append(name)
    return sorted(names)


def list_sandbox_skill_names(sandbox: LocalCommandSandbox) -> list[str]:
    """Return skill folder names visible in the sandbox at ``/app/skills``."""
    from agent.local_command_sandbox import DEFAULT_SKILLS_ROOT, SANDBOX_UNAVAILABLE_EXIT_CODE

    result = sandbox.execute(f"ls -1 {DEFAULT_SKILLS_ROOT}", stream=False)
    if result.exit_code == SANDBOX_UNAVAILABLE_EXIT_CODE:
        detail = result.output.strip() or "sandbox unavailable"
        raise SandboxSkillCatalogError(detail)
    if result.exit_code != 0:
        detail = result.output.strip() or f"exit code {result.exit_code}"
        raise SandboxSkillCatalogError(f"ls {DEFAULT_SKILLS_ROOT} failed: {detail}")
    return parse_ls_skill_names(result.output)


def list_available_skill_names(skills_dir: Path | None = None) -> list[str]:
    """Return skill folder names under the host ``skills/`` directory (live scan)."""
    root = (skills_dir or DEFAULT_SKILLS_DIR).resolve()
    if not root.is_dir():
        return []
    return sorted(
        path.name
        for path in root.iterdir()
        if path.is_dir() and not path.name.startswith(".")
    )


class SkillCatalog(ABC):
    """Interface for discovering skills without depending on sandbox state."""

    @abstractmethod
    def backend(self) -> BackendProtocol:
        """Return the backend used to read skill files for this catalog."""

    @abstractmethod
    def source_path(self) -> str:
        """Return the virtual source path passed to ``SkillsMiddleware``."""

    def list_skills(self) -> tuple[list[SkillMetadata], str | None]:
        """List skills and an optional source-level loading error."""
        return _list_skills_with_errors(self.backend(), self.source_path())


class LocalFilesystemSkillCatalog(SkillCatalog):
    """Discover skills from a local directory on the host filesystem."""

    def __init__(
        self,
        root_dir: Path,
        *,
        source_path: str = "/",
    ) -> None:
        self._root_dir = root_dir.resolve()
        self._source_path = source_path if source_path.endswith("/") else f"{source_path}/"
        self._backend = GuardedFilesystemBackend(
            root_dir=self._root_dir,
            virtual_mode=True,
        )

    @property
    def root_dir(self) -> Path:
        return self._root_dir

    def backend(self) -> BackendProtocol:
        return self._backend

    def source_path(self) -> str:
        return self._source_path


def skill_md_path(source_path: str, skill_name: str) -> str:
    """Build the backend path to a skill's ``SKILL.md`` under ``source_path``."""
    base = source_path if source_path.endswith("/") else f"{source_path}/"
    return f"{base}{skill_name}/SKILL.md"


def skill_dir_path(source_path: str, skill_name: str) -> str:
    """Build the backend path to a skill directory under ``source_path``."""
    base = source_path if source_path.endswith("/") else f"{source_path}/"
    return f"{base}{skill_name}".rstrip("/")


def _catalog_folder_name(
    source_path: str,
    logical_name: str,
    private_skill_owners: Mapping[str, str] | None,
) -> str:
    """Return the folder to download from for this catalog source."""
    if source_path.rstrip("/") in {"", "/"}:
        return skill_disk_folder(logical_name, private_skill_owners)
    return logical_name


def list_skills_by_names(
    backend: BackendProtocol,
    source_path: str,
    skill_names: list[str] | set[str],
    *,
    private_skill_owners: Mapping[str, str] | None = None,
) -> tuple[list[SkillMetadata], list[str]]:
    """Load ``SKILL.md`` metadata only for the given logical skill names.

    Skips ``backend.ls`` on the skills root so discovery stays scoped to
    ``skill_names`` (per-user ``owned_skills``). Local catalogs download private
    skills from disk folders such as ``{owner_id}_{name}``, while metadata exposed
    to the model keeps logical names and logical paths.
    """
    if not skill_names:
        return [], []

    paths: list[tuple[str, str, str, str]] = []
    for name in skill_names:
        download_name = _catalog_folder_name(source_path, name, private_skill_owners)
        dir_path = skill_dir_path(source_path, name)
        md_path = skill_md_path(source_path, name)
        download_path = skill_md_path(source_path, download_name)
        paths.append((name, dir_path, md_path, download_path))

    responses = backend.download_files([download_path for *_, download_path in paths])
    skills: list[SkillMetadata] = []
    errors: list[str] = []

    for (logical_name, dir_path, md_path, download_path), response in zip(
        paths,
        responses,
        strict=True,
    ):
        metadata = _skill_metadata_from_response(response, dir_path, md_path)
        if metadata is not None:
            skills.append({**metadata, "name": logical_name})
        elif response.error:
            errors.append(
                f"Cannot load skill '{logical_name}' from '{download_path}': {response.error}"
            )

    return skills, errors


async def alist_skills_by_names(
    backend: BackendProtocol,
    source_path: str,
    skill_names: list[str] | set[str],
    *,
    private_skill_owners: Mapping[str, str] | None = None,
) -> tuple[list[SkillMetadata], list[str]]:
    """Async variant of ``list_skills_by_names``."""
    if not skill_names:
        return [], []

    paths: list[tuple[str, str, str, str]] = []
    for name in skill_names:
        download_name = _catalog_folder_name(source_path, name, private_skill_owners)
        dir_path = skill_dir_path(source_path, name)
        md_path = skill_md_path(source_path, name)
        download_path = skill_md_path(source_path, download_name)
        paths.append((name, dir_path, md_path, download_path))

    responses = await backend.adownload_files([download_path for *_, download_path in paths])
    skills: list[SkillMetadata] = []
    errors: list[str] = []

    for (logical_name, dir_path, md_path, download_path), response in zip(
        paths,
        responses,
        strict=True,
    ):
        metadata = _skill_metadata_from_response(response, dir_path, md_path)
        if metadata is not None:
            skills.append({**metadata, "name": logical_name})
        elif response.error:
            errors.append(
                f"Cannot load skill '{logical_name}' from '{download_path}': {response.error}"
            )

    return skills, errors


def create_default_skill_catalog(project_root: Path | None = None) -> LocalFilesystemSkillCatalog:
    """Create the default local skill catalog rooted at ``<project>/skills/``."""
    root = (project_root or Path(__file__).resolve().parent) / "skills"
    return LocalFilesystemSkillCatalog(root_dir=root, source_path="/")


class FilteredSkillCatalog(SkillCatalog):
    """Skill catalog that only lists skills in ``allowed_names``."""

    def __init__(
        self,
        base: LocalFilesystemSkillCatalog,
        allowed_names: list[str] | set[str],
    ) -> None:
        self._base = base
        self._allowed = frozenset(allowed_names)

    @property
    def root_dir(self) -> Path:
        return self._base.root_dir

    def backend(self) -> BackendProtocol:
        return self._base.backend()

    def source_path(self) -> str:
        return self._base.source_path()

    def list_skills(self) -> tuple[list[SkillMetadata], str | None]:
        skills, errors = list_skills_by_names(
            self._base.backend(),
            self._base.source_path(),
            sorted(self._allowed),
        )
        source_error = errors[0] if errors else None
        return skills, source_error


def create_filtered_skill_catalog(
    allowed_names: list[str],
    project_root: Path | None = None,
) -> FilteredSkillCatalog:
    """Create a catalog that only exposes the given skill folder names."""
    base = create_default_skill_catalog(project_root)
    return FilteredSkillCatalog(base, allowed_names)
