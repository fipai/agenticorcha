"""Sandbox filesystem test double for skill paths under ``/app/skills``.

Background
--------
Production agents route skill file tools (``ls``, ``read_file``, ``glob``, ``grep``,
``download_files``, etc.) through ``LocalCommandSandbox`` → execd → container path
``/app/skills/``. Unit tests usually do **not** start execd/Docker.

This module provides ``SandboxSkillsFilesystemFake``: a stand-in that implements the
same *path convention* as the real sandbox while reading the repo's host ``skills/``
tree via ``GuardedFilesystemBackend``.

What it simulates
-----------------
- Absolute paths rooted at ``/app/skills`` (e.g. ``/app/skills/fast-search/SKILL.md``).
- ``CompositeBackend`` + ``ScopedSkillFilesystemBackend`` routing used in
  ``agent_factory.skill_catalog_routes()``.
- ``download_files`` used by ``FilteredSkillsMiddleware`` / ``list_skills_by_names``.

What it does **not** simulate
------------------------------
- HTTP calls to execd ``POST /command``.
- proot bind mounts or ``visible_skills`` whitelisting inside the container.
- Private-skill disk folders (``bob_fast-search``) vs logical names (``fast-search``);
  those cases are covered by host-backed ``create_scoped_skill_filesystem_backend``
  tests or integration tests with a live sandbox.

Typical test wiring::

    sandbox = SandboxSkillsFilesystemFake(PROJECT_ROOT / "skills")
    backend = CompositeBackend(
        default=sandbox,
        routes=skill_catalog_routes(sandbox),
    )

Consumers: ``test_scoped_skill_filesystem.py``, ``test_filtered_skills_middleware.py``,
``test_skills_discovery.py``.

**Not used in production** — ``agent_gateway`` and live chat always use
``LocalCommandSandbox``.
"""

from __future__ import annotations

from pathlib import Path

from deepagents.backends.protocol import (
    FileDownloadResponse,
    GlobResult,
    GrepResult,
    LsResult,
    ReadResult,
)

from guarded_filesystem import GuardedFilesystemBackend


class SandboxSkillsFilesystemFake:
    """Host ``skills/`` directory exposed with sandbox-style ``/app/skills`` paths.

    The inner ``GuardedFilesystemBackend`` uses ``virtual_mode=True``, so host paths
    look like ``/fast-search/SKILL.md``. Callers of this fake (and of
    ``ScopedSkillFilesystemBackend`` with ``skills_route_prefix``) use
    ``/app/skills/fast-search/SKILL.md`` instead. Path helpers translate between the
    two views.
    """

    def __init__(self, skills_dir: Path, *, skills_root: str = "/app/skills") -> None:
        """Bind a host skills directory to a virtual sandbox root.

        Args:
            skills_dir: Host path (usually ``<project>/skills``).
            skills_root: Virtual prefix returned in listings and expected on read/write
                calls after ``CompositeBackend`` strips and ``ScopedSkillFilesystemBackend``
                re-prefixes route paths.
        """
        self._skills_root = skills_root.rstrip("/")
        self._fs = GuardedFilesystemBackend(root_dir=skills_dir, virtual_mode=True)

    def _to_host_path(self, sandbox_path: str) -> str:
        """Map a sandbox path to the host virtual path the inner backend understands.

        Examples (``skills_root=/app/skills``):

        - ``/app/skills`` → ``/`` (skills catalog root)
        - ``/app/skills/fast-search/SKILL.md`` → ``/fast-search/SKILL.md``
        - ``/fast-search/SKILL.md`` → unchanged (already stripped by CompositeBackend)
        """
        root = self._skills_root
        if sandbox_path in {root, f"{root}/"}:
            return "/"
        prefix = f"{root}/"
        if sandbox_path.startswith(prefix):
            return sandbox_path[len(root) :]
        return sandbox_path

    def _to_sandbox_path(self, host_path: str) -> str:
        """Map inner backend paths back to sandbox-style paths for tool results.

        ``ls`` / ``glob`` / ``grep`` entries must use ``/app/skills/...`` so that
        ``CompositeBackend._remap_file_info_path`` produces the final agent-visible
        paths (it prepends the route prefix to stripped backend paths).
        """
        if host_path == "/":
            return self._skills_root
        suffix = host_path if host_path.startswith("/") else f"/{host_path}"
        return f"{self._skills_root}{suffix}"

    def ls(self, path: str) -> LsResult:
        result = self._fs.ls(self._to_host_path(path))
        if result.error:
            return result
        entries = []
        for entry in result.entries or []:
            entries.append(
                {
                    **entry,
                    "path": self._to_sandbox_path(str(entry.get("path", ""))),
                }
            )
        return LsResult(entries=entries)

    async def als(self, path: str) -> LsResult:
        return self.ls(path)

    def read(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        return self._fs.read(
            self._to_host_path(file_path),
            offset=offset,
            limit=limit,
        )

    async def aread(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        return self.read(file_path, offset=offset, limit=limit)

    def glob(self, pattern: str, path: str = "/") -> GlobResult:
        result = self._fs.glob(pattern, self._to_host_path(path))
        if result.error:
            return result
        matches = [
            {**entry, "path": self._to_sandbox_path(str(entry.get("path", "")))}
            for entry in (result.matches or [])
        ]
        return GlobResult(matches=matches, error=result.error)

    async def aglob(self, pattern: str, path: str = "/") -> GlobResult:
        return self.glob(pattern, path)

    def grep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        host_path = self._to_host_path(path) if path is not None else None
        result = self._fs.grep(pattern, host_path, glob)
        if result.error:
            return result
        matches = [
            {**match, "path": self._to_sandbox_path(str(match.get("path", "")))}
            for match in (result.matches or [])
        ]
        return GrepResult(matches=matches)

    async def agrep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        return self.grep(pattern, path, glob)

    def download_files(self, paths: list[str]) -> list[FileDownloadResponse]:
        """Batch-read files as bytes (skill metadata loading in middleware tests)."""
        responses: list[FileDownloadResponse] = []
        for path in paths:
            result = self.read(path)
            if result.error:
                responses.append(FileDownloadResponse(path=path, error=result.error))
            elif result.file_data is None:
                responses.append(FileDownloadResponse(path=path, error="empty file"))
            else:
                content = result.file_data["content"]
                if isinstance(content, str):
                    content = content.encode("utf-8")
                responses.append(FileDownloadResponse(path=path, content=content))
        return responses

    async def adownload_files(self, paths: list[str]) -> list[FileDownloadResponse]:
        return self.download_files(paths)
