"""Filesystem backend that limits skill directory access to the active request scope."""

from __future__ import annotations

import os
from pathlib import Path
from typing import Any

from deepagents.backends.protocol import (
    EditResult,
    FileDownloadResponse,
    FileInfo,
    FileUploadResponse,
    GlobResult,
    GrepMatch,
    GrepResult,
    LsResult,
    ReadResult,
    WriteResult,
)

from agent.local_command_sandbox import (
    LocalCommandSandbox,
    deny_readonly_skills_write,
)
from agent.skill_access import AgentRequestScope, get_skill_access
from agent.skill_paths import logical_name_for_disk_folder


def scoped_skill_filesystem_enabled_from_environment() -> bool:
    """Return whether ``/app/skills/`` is routed through ``ScopedSkillFilesystemBackend``.

    Disabled by default. Skill metadata then loads from the host ``skills/`` catalog
    (see ``skill_catalog``) instead of the sandbox composite route.
    Set ``SANDBOX_SCOPED_SKILL_FILESYSTEM=1`` to restore the legacy routed backend.
    """
    raw = os.environ.get("SANDBOX_SCOPED_SKILL_FILESYSTEM", "")
    if not raw.strip():
        return False
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def _deny_skills_write(path: str, sandbox: object | None = None) -> str | None:
    if isinstance(sandbox, LocalCommandSandbox):
        return sandbox.deny_readonly_skills_write(path)
    return deny_readonly_skills_write(path)


def _allowed_skill_names() -> frozenset[str] | None:
    """Return allowed names, or ``None`` when no scope is set (e.g. unit tests)."""
    scope = get_skill_access()
    if scope is None:
        return None
    return scope.allowed_for_filesystem


def _skill_folder_segment_from_path(path: str) -> str | None:
    """Return the skill directory segment from a virtual skills path."""
    parts = [part for part in path.strip("/").split("/") if part]
    if not parts:
        return None
    if parts[-1] == "SKILL.md" and len(parts) >= 2:
        return parts[-2]
    if parts[0] == "app" and len(parts) >= 3 and parts[1] == "skills":
        return parts[2]
    if parts[0] == "skills" and len(parts) >= 2:
        return parts[1]
    if parts[-1] in {"skills", "app"}:
        return None
    return parts[0]


def _replace_skill_segment(path: str, old_segment: str, new_segment: str) -> str:
    if old_segment == new_segment:
        return path
    stripped = path.strip("/")
    if not stripped:
        return path
    parts = stripped.split("/")
    new_parts = [new_segment if part == old_segment else part for part in parts]
    rebuilt = "/".join(new_parts)
    if path.startswith("/"):
        rebuilt = f"/{rebuilt}"
    if path.endswith("/") and not rebuilt.endswith("/"):
        rebuilt = f"{rebuilt}/"
    return rebuilt


def _owned_disk_folders(scope: AgentRequestScope) -> frozenset[str]:
    return frozenset(scope.disk_folder_for(name) for name in scope.owned_skills)


def _logical_name_for_disk_folder(disk_name: str) -> str | None:
    scope = get_skill_access()
    if scope is None:
        return disk_name
    return logical_name_for_disk_folder(
        disk_name,
        scope.owned_skills,
        scope.private_skill_owner_map(),
    )


def _logical_name_from_path(path: str) -> str | None:
    segment = _skill_folder_segment_from_path(path)
    if segment is None:
        return None
    scope = get_skill_access()
    if scope is None:
        return segment
    logical = _logical_name_for_disk_folder(segment)
    if logical is not None:
        return logical
    if segment in scope.owned_skills:
        return segment
    return None


def _path_allowed(path: str) -> bool:
    allowed = _allowed_skill_names()
    if allowed is None:
        return True
    segment = _skill_folder_segment_from_path(path)
    if segment is None:
        return True
    scope = get_skill_access()
    if scope is None:
        return segment in allowed
    if segment in _owned_disk_folders(scope):
        return True
    return segment in allowed


def _deny_read(path: str) -> ReadResult:
    scope = get_skill_access()
    owned = list(scope.owned_skills) if scope else []
    return ReadResult(
        error=(
            f"Skill path not in owned_skills: {path}. "
            f"Allowed: {owned or '(none)'}"
        )
    )


def _deny_ls() -> LsResult:
    return LsResult(entries=[])


def _map_skill_path_to_disk(path: str) -> str:
    """Rewrite a logical skill path to the on-disk folder when needed."""
    segment = _skill_folder_segment_from_path(path)
    if segment is None:
        return path
    scope = get_skill_access()
    if scope is None:
        return path
    logical = _logical_name_from_path(path)
    if logical is None:
        return path
    disk_name = scope.disk_folder_for(logical)
    if disk_name == segment:
        return path
    return _replace_skill_segment(path, segment, disk_name)


def _map_skill_path_to_logical(path: str) -> str:
    """Rewrite a disk skill path to the logical folder name exposed to the agent."""
    segment = _skill_folder_segment_from_path(path)
    if segment is None:
        return path
    logical = _logical_name_for_disk_folder(segment)
    if logical is None or logical == segment:
        return path
    return _replace_skill_segment(path, segment, logical)


def _map_file_info_to_logical(entry: FileInfo) -> FileInfo:
    path = str(entry.get("path", ""))
    mapped_path = _map_skill_path_to_logical(path)
    if mapped_path == path:
        return entry
    return {**entry, "path": mapped_path}


def _map_grep_match_to_logical(match: GrepMatch) -> GrepMatch:
    path = str(match.get("path", ""))
    mapped_path = _map_skill_path_to_logical(path)
    if mapped_path == path:
        return match
    return {**match, "path": mapped_path}


def _ensure_leading_slash(path: str) -> str:
    """Normalize a route-relative path for ``CompositeBackend`` remapping."""
    if not path or path.startswith("/"):
        return path
    return f"/{path}"


class ScopedSkillFilesystemBackend:
    """Delegate to an inner backend but filter skill-folder paths by request scope.

    When ``skills_route_prefix`` is set (e.g. ``/app/skills``), paths are rewritten
    for a sandbox inner backend: CompositeBackend strips the route prefix before
    calling this wrapper, so stripped paths are expanded back to sandbox paths.
    Private skill disk folders are not rewritten here; proot bind mounts expose
    logical names inside the sandbox.
    """

    def __init__(
        self,
        inner: object,
        *,
        skills_route_prefix: str | None = None,
    ) -> None:
        self._inner = inner
        self._skills_route_prefix = (
            skills_route_prefix.rstrip("/") if skills_route_prefix else None
        )

    def _uses_sandbox_paths(self) -> bool:
        return self._skills_route_prefix is not None

    def _to_inner_path(self, path: str) -> str:
        if not self._uses_sandbox_paths():
            return _map_skill_path_to_disk(path)
        root = self._skills_route_prefix or ""
        if not path or path == "/":
            return root
        if path == root or path.startswith(f"{root}/"):
            return path
        suffix = path if path.startswith("/") else f"/{path}"
        return f"{root}{suffix}"

    def _deny_write(self, path: str) -> str | None:
        """Reject writes when the resolved sandbox path is under read-only skills."""
        return _deny_skills_write(self._to_inner_path(path), sandbox=self._inner)

    def _from_inner_path(self, path: str) -> str:
        if not self._uses_sandbox_paths():
            return path
        root = self._skills_route_prefix or ""
        if path == root:
            return "/"
        prefix = f"{root}/"
        if path.startswith(prefix):
            return _ensure_leading_slash(path[len(root) :])
        return _ensure_leading_slash(path)

    def _normalize_entry(self, entry: FileInfo) -> FileInfo:
        path = str(entry.get("path", ""))
        mapped = self._from_inner_path(path)
        if mapped == path:
            return entry
        return {**entry, "path": mapped}

    def _entry_allowed(self, entry: FileInfo) -> bool:
        allowed = _allowed_skill_names()
        if allowed is None:
            return True
        path = str(self._normalize_entry(entry).get("path", ""))
        segment = _skill_folder_segment_from_path(path)
        if segment is None:
            return False
        scope = get_skill_access()
        if scope is None:
            return segment in allowed
        return segment in _owned_disk_folders(scope)

    def _filter_file_infos(self, entries: list[FileInfo] | None) -> list[FileInfo]:
        if not entries:
            return []
        filtered: list[FileInfo] = []
        for entry in entries:
            normalized = self._normalize_entry(entry)
            if not self._entry_allowed(normalized):
                continue
            filtered.append(_map_file_info_to_logical(normalized))
        return filtered

    def _filter_grep_matches(self, matches: list[GrepMatch] | None) -> list[GrepMatch]:
        if not matches:
            return []
        filtered: list[GrepMatch] = []
        for match in matches:
            normalized = self._normalize_entry(match)  # type: ignore[arg-type]
            path = str(normalized.get("path", ""))
            segment = _skill_folder_segment_from_path(path)
            if segment is None:
                continue
            scope = get_skill_access()
            if scope is not None and segment not in _owned_disk_folders(scope):
                continue
            filtered.append(_map_grep_match_to_logical(normalized))
        return filtered

    def ls(self, path: str) -> LsResult:
        if not _path_allowed(path):
            return _deny_ls()
        result = self._inner.ls(self._to_inner_path(path))
        if result.error:
            return result
        return LsResult(entries=self._filter_file_infos(result.entries))

    async def als(self, path: str) -> LsResult:
        if not _path_allowed(path):
            return _deny_ls()
        result = await self._inner.als(self._to_inner_path(path))
        if result.error:
            return result
        return LsResult(entries=self._filter_file_infos(result.entries))

    def read(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        if not _path_allowed(file_path):
            return _deny_read(file_path)
        return self._inner.read(
            self._to_inner_path(file_path),
            offset=offset,
            limit=limit,
        )

    async def aread(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        if not _path_allowed(file_path):
            return _deny_read(file_path)
        return await self._inner.aread(
            self._to_inner_path(file_path),
            offset=offset,
            limit=limit,
        )

    def write(self, file_path: str, content: str) -> WriteResult:
        deny = self._deny_write(file_path)
        if deny:
            return WriteResult(error=deny)
        if not _path_allowed(file_path):
            return WriteResult(error=f"Skill path not in owned_skills: {file_path}")
        return self._inner.write(self._to_inner_path(file_path), content)

    async def awrite(self, file_path: str, content: str) -> WriteResult:
        deny = self._deny_write(file_path)
        if deny:
            return WriteResult(error=deny)
        if not _path_allowed(file_path):
            return WriteResult(error=f"Skill path not in owned_skills: {file_path}")
        return await self._inner.awrite(self._to_inner_path(file_path), content)

    def edit(
        self,
        file_path: str,
        old_string: str,
        new_string: str,
        *,
        replace_all: bool = False,
    ) -> EditResult:
        deny = self._deny_write(file_path)
        if deny:
            return EditResult(error=deny)
        if not _path_allowed(file_path):
            return EditResult(error=f"Skill path not in owned_skills: {file_path}")
        return self._inner.edit(
            self._to_inner_path(file_path),
            old_string,
            new_string,
            replace_all=replace_all,
        )

    async def aedit(
        self,
        file_path: str,
        old_string: str,
        new_string: str,
        *,
        replace_all: bool = False,
    ) -> EditResult:
        deny = self._deny_write(file_path)
        if deny:
            return EditResult(error=deny)
        if not _path_allowed(file_path):
            return EditResult(error=f"Skill path not in owned_skills: {file_path}")
        return await self._inner.aedit(
            self._to_inner_path(file_path),
            old_string,
            new_string,
            replace_all=replace_all,
        )

    def glob(self, pattern: str, path: str = "/") -> GlobResult:
        if not _path_allowed(path):
            return GlobResult(matches=[])
        result = self._inner.glob(pattern, self._to_inner_path(path))
        if result.error:
            return result
        return GlobResult(
            matches=self._filter_file_infos(result.matches),
            error=result.error,
        )

    async def aglob(self, pattern: str, path: str = "/") -> GlobResult:
        if not _path_allowed(path):
            return GlobResult(matches=[])
        result = await self._inner.aglob(pattern, self._to_inner_path(path))
        if result.error:
            return result
        return GlobResult(
            matches=self._filter_file_infos(result.matches),
            error=result.error,
        )

    def grep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        if path is not None and not _path_allowed(path):
            return GrepResult(matches=[])
        mapped_path = self._to_inner_path(path) if path is not None else None
        result = self._inner.grep(pattern, mapped_path, glob)
        if result.error:
            return result
        return GrepResult(matches=self._filter_grep_matches(result.matches))

    async def agrep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        if path is not None and not _path_allowed(path):
            return GrepResult(matches=[])
        mapped_path = self._to_inner_path(path) if path is not None else None
        result = await self._inner.agrep(pattern, mapped_path, glob)
        if result.error:
            return result
        return GrepResult(matches=self._filter_grep_matches(result.matches))

    def download_files(self, paths: list[str]) -> list[FileDownloadResponse]:
        responses: list[FileDownloadResponse | None] = [None] * len(paths)
        to_fetch: list[tuple[int, str]] = []
        for idx, path in enumerate(paths):
            if not _path_allowed(path):
                responses[idx] = FileDownloadResponse(
                    path=path,
                    error=f"Skill path not in owned_skills: {path}",
                )
                continue
            to_fetch.append((idx, self._to_inner_path(path)))
        if to_fetch:
            inner_responses = self._inner.download_files([p for _, p in to_fetch])
            for (idx, _), inner_response in zip(to_fetch, inner_responses, strict=True):
                responses[idx] = FileDownloadResponse(
                    path=paths[idx],
                    content=inner_response.content,
                    error=inner_response.error,
                )
        return [r for r in responses if r is not None]

    async def adownload_files(self, paths: list[str]) -> list[FileDownloadResponse]:
        responses: list[FileDownloadResponse | None] = [None] * len(paths)
        to_fetch: list[tuple[int, str]] = []
        for idx, path in enumerate(paths):
            if not _path_allowed(path):
                responses[idx] = FileDownloadResponse(
                    path=path,
                    error=f"Skill path not in owned_skills: {path}",
                )
                continue
            to_fetch.append((idx, self._to_inner_path(path)))
        if to_fetch:
            inner_responses = await self._inner.adownload_files([p for _, p in to_fetch])
            for (idx, _), inner_response in zip(to_fetch, inner_responses, strict=True):
                responses[idx] = FileDownloadResponse(
                    path=paths[idx],
                    content=inner_response.content,
                    error=inner_response.error,
                )
        return [r for r in responses if r is not None]

    def upload_files(self, files: list[tuple[str, bytes]]) -> list[FileUploadResponse]:
        responses: list[FileUploadResponse | None] = [None] * len(files)
        to_upload: list[tuple[int, str, bytes]] = []
        for idx, (path, content) in enumerate(files):
            deny = self._deny_write(path)
            if deny:
                responses[idx] = FileUploadResponse(path=path, error=deny)
                continue
            if not _path_allowed(path):
                responses[idx] = FileUploadResponse(
                    path=path,
                    error=f"Skill path not in owned_skills: {path}",
                )
                continue
            to_upload.append((idx, self._to_inner_path(path), content))
        if to_upload:
            inner_responses = self._inner.upload_files(
                [(p, content) for _, p, content in to_upload]
            )
            for (idx, _, _), inner_response in zip(to_upload, inner_responses, strict=True):
                responses[idx] = FileUploadResponse(
                    path=files[idx][0],
                    error=inner_response.error,
                )
        return [r for r in responses if r is not None]

    async def aupload_files(self, files: list[tuple[str, bytes]]) -> list[FileUploadResponse]:
        responses: list[FileUploadResponse | None] = [None] * len(files)
        to_upload: list[tuple[int, str, bytes]] = []
        for idx, (path, content) in enumerate(files):
            deny = self._deny_write(path)
            if deny:
                responses[idx] = FileUploadResponse(path=path, error=deny)
                continue
            if not _path_allowed(path):
                responses[idx] = FileUploadResponse(
                    path=path,
                    error=f"Skill path not in owned_skills: {path}",
                )
                continue
            to_upload.append((idx, self._to_inner_path(path), content))
        if to_upload:
            inner_responses = await self._inner.aupload_files(
                [(p, content) for _, p, content in to_upload]
            )
            for (idx, _, _), inner_response in zip(to_upload, inner_responses, strict=True):
                responses[idx] = FileUploadResponse(
                    path=files[idx][0],
                    error=inner_response.error,
                )
        return [r for r in responses if r is not None]

    def __getattr__(self, name: str) -> Any:
        return getattr(self._inner, name)


def create_scoped_skill_filesystem_backend(
    root_dir: Path,
    *,
    source_path: str = "/",
) -> ScopedSkillFilesystemBackend:
    """Build scoped backend over ``GuardedFilesystemBackend`` at ``root_dir``."""
    from agent.guarded_filesystem import GuardedFilesystemBackend

    inner = GuardedFilesystemBackend(root_dir=root_dir, virtual_mode=True)
    return ScopedSkillFilesystemBackend(inner)
