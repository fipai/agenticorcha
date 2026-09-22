"""Filesystem skill ACL: ls/read/glob/grep respect owned_skills per request."""

from __future__ import annotations

import os
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch

from agent_factory import (
    PROJECT_ROOT,
    SKILLS_ROUTE_PREFIX,
    SandboxCompositeBackend,
    skill_catalog_routes,
)
from deepagents.backends.composite import CompositeBackend
from deepagents.backends.protocol import GlobResult
from sandbox_skills_fake import SandboxSkillsFilesystemFake
from scoped_skill_filesystem import ScopedSkillFilesystemBackend, create_scoped_skill_filesystem_backend
from skill_access import agent_request_scope, skill_access_scope
from skill_catalog import list_available_skill_names


def _skill_folder_from_entry_path(path: str) -> str:
    """Skill folder name from composite ls/glob paths (e.g. ``/app/skills/foo/``)."""
    parts = [p for p in path.strip("/").split("/") if p]
    if not parts:
        return ""
    if parts[-1] == "SKILL.md" and len(parts) >= 2:
        return parts[-2]
    if parts[-1] in {"skills", "app"}:
        return ""
    return parts[-1]


class _GlobPathStubInner:
    """Inner backend that returns fixed glob matches (for path remap tests)."""

    def __init__(self, match_paths: list[str]) -> None:
        self._match_paths = match_paths

    def glob(self, pattern: str, path: str | None = "/") -> GlobResult:
        _ = pattern, path
        return GlobResult(
            matches=[{"path": match_path, "is_dir": True} for match_path in self._match_paths]
        )

    async def aglob(self, pattern: str, path: str | None = "/") -> GlobResult:
        return self.glob(pattern, path)


class TestScopedSkillFilesystem(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.catalog_names = list_available_skill_names()
        if len(cls.catalog_names) < 2:
            raise unittest.SkipTest("need at least two skill folders under skills/")

    def _composite_backend(self) -> SandboxCompositeBackend:
        sandbox = SandboxSkillsFilesystemFake(PROJECT_ROOT / "skills")
        return SandboxCompositeBackend(
            default=sandbox,
            routes=skill_catalog_routes(sandbox, enabled=True),
        )

    def test_ls_app_skills_filtered_by_owned(self) -> None:
        selected = self.catalog_names[:1]
        owned = self.catalog_names[:2]
        backend = self._composite_backend()
        with skill_access_scope(owned_skills=owned, selected_skills=selected):
            result = backend.ls(f"{SKILLS_ROUTE_PREFIX.rstrip('/')}")
        self.assertIsNone(result.error)
        names = {
            _skill_folder_from_entry_path(str(entry["path"]))
            for entry in (result.entries or [])
            if entry.get("path")
        }
        self.assertIn(selected[0], names)
        self.assertIn(owned[1], names)
        for other in self.catalog_names[2:]:
            self.assertNotIn(other, names)

    def test_read_allowed_for_owned_unselected_skill(self) -> None:
        selected = self.catalog_names[:1]
        unselected_owned = self.catalog_names[1]
        backend = self._composite_backend()
        path = f"{SKILLS_ROUTE_PREFIX}{unselected_owned}/SKILL.md"
        with skill_access_scope(
            owned_skills=[selected[0], unselected_owned],
            selected_skills=selected,
        ):
            result = backend.read(path)
        self.assertIsNone(result.error)
        self.assertTrue(result.file_data["content"])

    def test_glob_skills_filtered_by_owned(self) -> None:
        selected = self.catalog_names[:1]
        owned = self.catalog_names[:2]
        backend = self._composite_backend()
        with skill_access_scope(owned_skills=owned, selected_skills=selected):
            result = backend.glob("**/*", f"{SKILLS_ROUTE_PREFIX}")
        self.assertIsNone(result.error)
        for match in result.matches or []:
            path = str(match["path"])
            self.assertTrue(
                any(f"/{name}/" in path or path.rstrip("/").endswith(f"/{name}")
                for name in owned),
                msg=f"unexpected path outside owned skills: {path}",
            )
            for other in self.catalog_names:
                if other in owned:
                    continue
                self.assertNotIn(f"/{other}/", path, msg=f"leaked unowned skill: {path}")

    def test_agent_backend_ls_without_scope_lists_all(self) -> None:
        backend = self._composite_backend()
        result = backend.ls(f"{SKILLS_ROUTE_PREFIX.rstrip('/')}")
        self.assertIsNone(result.error)
        names = {
            _skill_folder_from_entry_path(str(entry["path"]))
            for entry in (result.entries or [])
            if entry.get("path")
        }
        self.assertTrue(set(self.catalog_names).issubset(names))

    def test_ls_private_skill_uses_owner_disk_folder(self) -> None:
        if "bob_fast-search" not in self.catalog_names:
            self.skipTest("bob_fast-search skill folder required")
        backend = create_scoped_skill_filesystem_backend(PROJECT_ROOT / "skills")
        with agent_request_scope(
            owned_skills=["fast-search"],
            selected_skills=[],
            private_skill_owners={"fast-search": "bob"},
        ):
            root = backend.ls("/")
            skill_dir = backend.ls("/fast-search")
            skill_md = backend.read("/fast-search/SKILL.md")

        root_names = {
            _skill_folder_from_entry_path(str(entry["path"]))
            for entry in (root.entries or [])
            if entry.get("path")
        }
        self.assertEqual(root_names, {"fast-search"})
        self.assertNotIn("bob_fast-search", root_names)
        self.assertIsNone(skill_dir.error)
        paths = [str(entry["path"]) for entry in (skill_dir.entries or [])]
        self.assertTrue(paths)
        self.assertTrue(all("/fast-search/" in path for path in paths))
        self.assertTrue(all("bob_fast-search" not in path for path in paths))
        self.assertIsNone(skill_md.error)
        self.assertIn("name: fast-search-2", skill_md.file_data["content"])

    def test_glob_root_dedupes_default_and_routed_matches(self) -> None:
        target = "/app/skills/guangdong-pig-price-guide/scripts/daily_guide.py"
        inner = _GlobPathStubInner([target])
        backend = SandboxCompositeBackend(
            default=inner,
            routes=skill_catalog_routes(inner, enabled=True),
        )
        with skill_access_scope(
            owned_skills=["guangdong-pig-price-guide"],
            selected_skills=["guangdong-pig-price-guide"],
        ):
            result = backend.glob("**/daily_guide.py")
        self.assertIsNone(result.error)
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, [target])

    def test_grep_root_dedupes_default_and_routed_matches(self) -> None:
        match = {
            "path": "/app/skills/guangdong-pig-price-guide/scripts/daily_guide.py",
            "line": 1,
            "text": "daily_guide",
        }

        class _GrepStubInner:
            def grep(
                self,
                pattern: str,
                path: str | None = None,
                glob: str | None = None,
            ):
                _ = pattern, path, glob
                from deepagents.backends.protocol import GrepResult

                return GrepResult(matches=[match])

            async def agrep(
                self,
                pattern: str,
                path: str | None = None,
                glob: str | None = None,
            ):
                return self.grep(pattern, path, glob)

        inner = _GrepStubInner()
        backend = SandboxCompositeBackend(
            default=inner,
            routes=skill_catalog_routes(inner, enabled=True),
        )
        with skill_access_scope(
            owned_skills=["guangdong-pig-price-guide"],
            selected_skills=["guangdong-pig-price-guide"],
        ):
            result = backend.grep("daily_guide")
        self.assertIsNone(result.error)
        paths = [str(item["path"]) for item in (result.matches or [])]
        self.assertEqual(paths, [match["path"]])

    def test_glob_composite_removes_missing_slash_between_route_and_skill(self) -> None:
        """Bare relative inner paths must not glue to ``/app/skills`` in Composite remap."""
        inner = _GlobPathStubInner(["attendance-query"])
        scoped = ScopedSkillFilesystemBackend(inner, skills_route_prefix="/app/skills")
        composite = CompositeBackend(
            default=_GlobPathStubInner([]),
            routes={SKILLS_ROUTE_PREFIX: scoped},
        )
        result = composite.glob("*", SKILLS_ROUTE_PREFIX)
        self.assertIsNone(result.error)
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, ["/app/skills/attendance-query"])
        self.assertNotIn("/app/skillsattendance-query", paths)

    def test_glob_composite_keeps_absolute_sandbox_paths(self) -> None:
        inner = _GlobPathStubInner(["/app/skills/attendance-query"])
        scoped = ScopedSkillFilesystemBackend(inner, skills_route_prefix="/app/skills")
        composite = CompositeBackend(
            default=_GlobPathStubInner([]),
            routes={SKILLS_ROUTE_PREFIX: scoped},
        )
        result = composite.glob("*", SKILLS_ROUTE_PREFIX)
        paths = [str(match["path"]) for match in (result.matches or [])]
        self.assertEqual(paths, ["/app/skills/attendance-query"])

    def test_write_platform_skills_rejected_when_readonly(self) -> None:
        inner = MagicMock()
        backend = ScopedSkillFilesystemBackend(inner, skills_route_prefix="/app/skills")
        owned = self.catalog_names[:1]
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            with skill_access_scope(owned_skills=owned, selected_skills=owned):
                result = backend.write(
                    f"/app/skills/{owned[0]}/SKILL.md",
                    "# updated",
                )
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIn("Read-only file system", result.error)
        self.assertIn(f"/app/skills/{owned[0]}/SKILL.md", result.error)
        inner.write.assert_not_called()

    def test_edit_platform_skills_rejected_when_readonly(self) -> None:
        inner = MagicMock()
        backend = ScopedSkillFilesystemBackend(inner, skills_route_prefix="/app/skills")
        owned = self.catalog_names[:1]
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            with skill_access_scope(owned_skills=owned, selected_skills=owned):
                result = backend.edit(
                    f"/app/skills/{owned[0]}/SKILL.md",
                    "old",
                    "new",
                )
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIn("Read-only file system", result.error)
        self.assertIn(f"/app/skills/{owned[0]}/SKILL.md", result.error)
        inner.edit.assert_not_called()

    def test_edit_stripped_route_path_rejected_when_readonly(self) -> None:
        """CompositeBackend strips ``/app/skills`` before calling the route backend."""
        inner = MagicMock()
        backend = ScopedSkillFilesystemBackend(inner, skills_route_prefix="/app/skills")
        owned = self.catalog_names[:1]
        stripped = f"/{owned[0]}/SKILL.md"
        with patch.dict(os.environ, {"SANDBOX_SKILLS_READONLY": "1"}, clear=False):
            with skill_access_scope(owned_skills=owned, selected_skills=owned):
                result = backend.edit(stripped, "old", "new")
        self.assertIsNotNone(result.error)
        assert result.error is not None
        self.assertIn("Read-only file system", result.error)
        self.assertIn(f"/app/skills/{owned[0]}/SKILL.md", result.error)
        inner.edit.assert_not_called()


if __name__ == "__main__":
    unittest.main()
