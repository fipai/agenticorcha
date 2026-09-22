"""Tests for scoped skill metadata loading."""

from __future__ import annotations

import os
import unittest
from unittest.mock import MagicMock, patch

from agent_factory import (
    PROJECT_ROOT,
    create_sandbox_agent,
    SKILLS_ROUTE_PREFIX,
    create_sandbox_agent_for_user,
    skill_catalog_routes,
)
from deepagents.backends.composite import CompositeBackend
from deepagents.backends.protocol import FileDownloadResponse
from deepagents.middleware.skills import _list_skills_with_errors
from filtered_skills_middleware import FilteredSkillsMiddleware
from langchain.agents.middleware.types import ModelRequest, ModelResponse
from langchain_core.messages import HumanMessage, SystemMessage
from sandbox_skills_fake import SandboxSkillsFilesystemFake
from skill_catalog import (
    create_default_skill_catalog,
    create_filtered_skill_catalog,
    list_skills_by_names,
)
from tool_description_middleware import ToolDescriptionMiddleware


def _sandbox_routed_backend() -> CompositeBackend:
    sandbox = SandboxSkillsFilesystemFake(PROJECT_ROOT / "skills")
    return CompositeBackend(
        default=sandbox,
        routes=skill_catalog_routes(sandbox, enabled=True),
    )


class TestListSkillsByNames(unittest.TestCase):
    def test_only_loads_named_skills(self) -> None:
        catalog = create_filtered_skill_catalog(["fast-search"])
        skills, errors = list_skills_by_names(
            catalog.backend(),
            catalog.source_path(),
            ["fast-search"],
        )
        self.assertEqual(errors, [])
        self.assertEqual({s["name"] for s in skills}, {"fast-search"})

    def test_uses_logical_paths_for_private_skills(self) -> None:
        """Metadata load must request logical paths; proot maps disk folders in sandbox."""

        class _RecordingBackend:
            def __init__(self) -> None:
                self.requested_paths: list[str] = []

            def download_files(self, paths: list[str]) -> list[FileDownloadResponse]:
                self.requested_paths.extend(paths)
                return [
                    FileDownloadResponse(path=path, content=None, error="file_not_found")
                    for path in paths
                ]

        backend = _RecordingBackend()
        list_skills_by_names(
            backend,
            "/app/skills/",
            ["get-production-team"],
            private_skill_owners={"get-production-team": "1787394"},
        )
        self.assertEqual(
            backend.requested_paths,
            ["/app/skills/get-production-team/SKILL.md"],
        )

    def test_local_catalog_reads_private_disk_folder_without_warning(self) -> None:
        class _RecordingBackend:
            def __init__(self) -> None:
                self.requested_paths: list[str] = []

            def download_files(self, paths: list[str]) -> list[FileDownloadResponse]:
                self.requested_paths.extend(paths)
                return [
                    FileDownloadResponse(
                        path=path,
                        content="\n".join(
                            [
                                "---",
                                "name: query-work-task",
                                "description: 查询工作任务",
                                "---",
                                "",
                                "# 查询工作任务",
                            ]
                        ).encode("utf-8"),
                        error=None,
                    )
                    for path in paths
                ]

        backend = _RecordingBackend()
        skills, errors = list_skills_by_names(
            backend,
            "/",
            ["query-work-task"],
            private_skill_owners={"query-work-task": "1787394"},
        )

        self.assertEqual(errors, [])
        self.assertEqual(
            backend.requested_paths,
            ["/1787394_query-work-task/SKILL.md"],
        )
        self.assertEqual(skills[0]["name"], "query-work-task")
        self.assertEqual(skills[0]["path"], "/query-work-task/SKILL.md")

    def test_routed_backend_scoped_to_owned(self) -> None:
        backend = _sandbox_routed_backend()
        scoped, _ = list_skills_by_names(
            backend,
            SKILLS_ROUTE_PREFIX,
            ["generate-charts-skills"],
        )
        full, _ = _list_skills_with_errors(backend, SKILLS_ROUTE_PREFIX)
        self.assertEqual({s["name"] for s in scoped}, {"generate-charts-skills"})
        self.assertGreater(len(full), len(scoped))


class TestFilteredSkillsMiddleware(unittest.TestCase):
    def test_before_agent_does_not_call_ls(self) -> None:
        backend = _sandbox_routed_backend()
        middleware = FilteredSkillsMiddleware(
            backend=backend,
            sources=[SKILLS_ROUTE_PREFIX],
            allowed_skill_names=["fast-search"],
        )
        state: dict = {}
        runtime = MagicMock()
        runtime.context = None
        runtime.stream_writer = None
        runtime.store = None
        config: dict = {}

        with patch.object(backend, "ls", wraps=backend.ls) as ls_mock:
            update = middleware.before_agent(state, runtime, config)

        ls_mock.assert_not_called()
        self.assertIsNotNone(update)
        names = {s["name"] for s in update["skills_metadata"]}  # type: ignore[index]
        self.assertEqual(names, {"fast-search"})

    def test_before_agent_exposes_sandbox_skill_paths(self) -> None:
        catalog = create_filtered_skill_catalog(["fast-search"])
        middleware = FilteredSkillsMiddleware(
            backend=catalog.backend(),
            sources=[catalog.source_path()],
            allowed_skill_names=["fast-search"],
        )
        runtime = MagicMock()
        runtime.context = None
        runtime.stream_writer = None
        runtime.store = None

        update = middleware.before_agent({}, runtime, {})

        self.assertIsNotNone(update)
        skills = update["skills_metadata"]  # type: ignore[index]
        self.assertEqual(skills[0]["path"], "/app/skills/fast-search/SKILL.md")

    def test_system_prompt_uses_chinese_guidance_and_sandbox_paths(self) -> None:
        middleware = FilteredSkillsMiddleware(
            backend=object(),
            sources=["/"],
        )
        captured: dict[str, str] = {}
        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
            state={
                "messages": [],
                "skills_metadata": [
                    {
                        "name": "guangdong-pig-price-guide",
                        "description": "广东猪价查询与分析",
                        "path": "/guangdong-pig-price-guide/SKILL.md",
                        "allowed_tools": [],
                        "metadata": {},
                    }
                ],
            },
        )

        def handler(req: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = req.system_prompt or ""
            return ModelResponse(result=[])

        middleware.wrap_model_call(request, handler)

        system_prompt = captured["system_prompt"]
        self.assertIn("**可用技能：**", system_prompt)
        self.assertIn("读取 `/app/skills/guangdong-pig-price-guide/SKILL.md`", system_prompt)
        self.assertIn("不要使用 `/<skill-name>/SKILL.md`", system_prompt)
        self.assertNotIn("Read `/guangdong-pig-price-guide/SKILL.md`", system_prompt)

    def test_per_user_agent_uses_filtered_middleware(self) -> None:
        with patch("agent_factory.create_deep_agent") as mock_create:
            mock_create.return_value = MagicMock()
            create_sandbox_agent_for_user(["fast-search"])
        kwargs = mock_create.call_args.kwargs
        self.assertIsNone(kwargs.get("skills"))
        middleware = kwargs.get("middleware") or []
        filtered = [m for m in middleware if isinstance(m, FilteredSkillsMiddleware)]
        self.assertEqual(len(filtered), 1, "expected FilteredSkillsMiddleware in create_deep_agent middleware")
        tool_descriptions = [
            m for m in middleware if isinstance(m, ToolDescriptionMiddleware)
        ]
        self.assertEqual(len(tool_descriptions), 1)
        catalog = create_default_skill_catalog()
        self.assertEqual(filtered[0].sources, [catalog.source_path()])

    def test_per_user_agent_uses_scoped_route_when_enabled(self) -> None:
        with patch.dict(os.environ, {"SANDBOX_SCOPED_SKILL_FILESYSTEM": "1"}):
            with patch("agent_factory.create_deep_agent") as mock_create:
                mock_create.return_value = MagicMock()
                create_sandbox_agent_for_user(["fast-search"])
        kwargs = mock_create.call_args.kwargs
        middleware = kwargs.get("middleware") or []
        filtered = [m for m in middleware if isinstance(m, FilteredSkillsMiddleware)]
        self.assertEqual(filtered[0].sources, [SKILLS_ROUTE_PREFIX])
        tool_descriptions = [
            m for m in middleware if isinstance(m, ToolDescriptionMiddleware)
        ]
        self.assertEqual(len(tool_descriptions), 1)

    def test_scoped_default_agent_uses_filtered_middleware(self) -> None:
        with patch.dict(os.environ, {"SANDBOX_SCOPED_SKILL_FILESYSTEM": "1"}):
            with patch("agent_factory.create_deep_agent") as mock_create:
                mock_create.return_value = MagicMock()
                create_sandbox_agent()

        kwargs = mock_create.call_args.kwargs
        self.assertIsNone(kwargs.get("skills"))
        middleware = kwargs.get("middleware") or []
        filtered = [m for m in middleware if isinstance(m, FilteredSkillsMiddleware)]
        self.assertEqual(len(filtered), 1)
        self.assertEqual(filtered[0].sources, [SKILLS_ROUTE_PREFIX])
        tool_descriptions = [
            m for m in middleware if isinstance(m, ToolDescriptionMiddleware)
        ]
        self.assertEqual(len(tool_descriptions), 1)


if __name__ == "__main__":
    unittest.main()
