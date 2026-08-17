#!/usr/bin/env python3
from __future__ import annotations

import argparse
import re
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List

_INCLUDE_RE = re.compile(r"path\(\s*['\"]([^'\"]+)['\"]\s*,\s*include\(\s*['\"]fipai_middleware\.apps\.([a-z_]+)\.urls['\"]\s*\)")
_PATH_RE = re.compile(r"path\(\s*['\"]([^'\"]*)['\"]\s*,")
_ROUTER_RE = re.compile(r"router\.register\(\s*r?['\"]([^'\"]*)['\"]")


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _clean_join(prefix: str, suffix: str) -> str:
    left = "/" + prefix.strip("/") if prefix else ""
    right = "/" + suffix.strip("/") if suffix else ""
    route = (left + right) or "/"
    if not route.endswith("/"):
        route += "/"
    return route


def _discover_root_includes(root_urls_text: str) -> Dict[str, str]:
    mapping: Dict[str, str] = {}
    for prefix, app in _INCLUDE_RE.findall(root_urls_text):
        mapping[app] = prefix
    return mapping


def _collect_app_routes(app: str, prefix: str, app_urls_text: str) -> List[Dict[str, str]]:
    rows: List[Dict[str, str]] = []

    for segment in _PATH_RE.findall(app_urls_text):
        route = _clean_join(prefix, segment)
        rows.append({"app": app, "route": route, "kind": "path"})

    for segment in _ROUTER_RE.findall(app_urls_text):
        route = _clean_join(prefix, segment)
        route = route if route.endswith("*") else route + "*"
        rows.append({"app": app, "route": route, "kind": "router"})

    dedup = {(row["app"], row["route"], row["kind"]): row for row in rows}
    return list(dedup.values())


def collect_route_rows(repo_root: Path) -> List[Dict[str, str]]:
    middleware_root = repo_root / "services" / "middleware" / "fipai_middleware"
    root_urls = middleware_root / "urls.py"
    root_text = root_urls.read_text(encoding="utf-8")
    include_map = _discover_root_includes(root_text)

    all_rows: List[Dict[str, str]] = []
    for app, prefix in sorted(include_map.items()):
        app_urls = middleware_root / "apps" / app / "urls.py"
        if not app_urls.exists():
            continue
        app_text = app_urls.read_text(encoding="utf-8")
        all_rows.extend(_collect_app_routes(app, prefix, app_text))

    all_rows.sort(key=lambda x: (x["route"], x["app"], x["kind"]))
    return all_rows


def render_markdown(rows: List[Dict[str, str]]) -> str:
    lines = [
        "# Middleware Route Archive",
        "",
        "This snapshot is archived for decommission tracking.",
        "Middleware is read-only and no new route expansion is allowed.",
        "",
        "| App | Route | Kind |",
        "|---|---|---|",
    ]
    for row in rows:
        lines.append(f"| {row['app']} | `{row['route']}` | {row['kind']} |")
    lines.append("")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Archive middleware route inventory to markdown.")
    parser.add_argument("--repo-root", default=".", help="Repository root path")
    parser.add_argument(
        "--output",
        default="docs/archive/middleware-routes-archive.md",
        help="Output markdown path (relative to repo root unless absolute)",
    )
    args = parser.parse_args()

    repo_root = Path(args.repo_root).resolve()
    rows = collect_route_rows(repo_root)
    content = render_markdown(rows)
    content += f"\nGenerated at: `{_utc_now_iso()}`\n"

    output_path = Path(args.output)
    if not output_path.is_absolute():
        output_path = repo_root / output_path
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(content, encoding="utf-8")
    print(f"[middleware-archive] routes={len(rows)} output={output_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
