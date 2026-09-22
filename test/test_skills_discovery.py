"""Test local skill discovery (no sandbox, no LLM)."""

from __future__ import annotations

import sys

from agent_factory import (
    PROJECT_ROOT,
    SKILLS_ROUTE_PREFIX,
    create_default_skill_catalog_from_project,
    skill_catalog_routes,
)
from deepagents.backends.composite import CompositeBackend
from deepagents.middleware.skills import _list_skills_with_errors
from sandbox_skills_fake import SandboxSkillsFilesystemFake


def _sandbox_routed_backend() -> CompositeBackend:
    sandbox = SandboxSkillsFilesystemFake(PROJECT_ROOT / "skills")
    return CompositeBackend(
        default=sandbox,
        routes=skill_catalog_routes(sandbox, enabled=True),
    )


def main() -> int:
    catalog = create_default_skill_catalog_from_project()
    local_skills, local_error = catalog.list_skills()
    if local_error:
        print(f"[warn] local catalog: {local_error}", flush=True)

    print(f"local catalog ({catalog.root_dir}) discovered {len(local_skills)} skill(s):", flush=True)
    for skill in local_skills:
        desc = skill["description"]
        if len(desc) > 80:
            desc = desc[:80] + "..."
        print(
            f"  - name={skill['name']}\n"
            f"    path={skill['path']}\n"
            f"    description={desc}",
            flush=True,
        )

    backend = _sandbox_routed_backend()
    routed_skills, routed_error = _list_skills_with_errors(backend, SKILLS_ROUTE_PREFIX)
    if routed_error:
        print(f"[warn] routed catalog: {routed_error}", flush=True)
        return 1

    names = {skill["name"] for skill in routed_skills}
    if "generate-charts-skills" not in names:
        print("[fail] generate-charts-skills not discovered via agent backend", flush=True)
        return 1

    chart_skill = next(s for s in routed_skills if s["name"] == "generate-charts-skills")
    expected_path = "/app/skills/generate-charts-skills/SKILL.md"
    if chart_skill["path"] != expected_path:
        print(f"[fail] unexpected path: {chart_skill['path']} (expected {expected_path})", flush=True)
        return 1

    print("[ok] local skill catalog works for host metadata scan", flush=True)
    print(f"[ok] agent backend routes skills via sandbox at {SKILLS_ROUTE_PREFIX}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
