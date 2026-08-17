#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import re
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Iterable, List, Pattern


DEFAULT_SCAN_PATHS = (
    "services/gateway",
    "services/platform-runtime",
    "services/platform-control",
    "services/appbuilder",
    "services/infrastructure",
    "services/console",
)

CODE_SUFFIXES = {
    ".py",
    ".js",
    ".jsx",
    ".ts",
    ".tsx",
    ".vue",
    ".yaml",
    ".yml",
    ".json",
    ".toml",
    ".ini",
    ".sh",
    ".bash",
    ".zsh",
}
CODE_FILENAMES = {".env"}
IGNORED_DIR_NAMES = {".git", ".hg", ".svn", "node_modules", "dist", "build", "coverage", "__pycache__"}
IGNORED_FILE_PATTERNS: tuple[Pattern[str], ...] = (
    re.compile(r"^hermes_conversation_\d+.*\.json$"),
)

FORBIDDEN_PATTERNS: Dict[str, Pattern[str]] = {
    "middleware_port_url": re.compile(r"https?://[a-zA-Z0-9_.-]+:8001\b"),
    "middleware_base_env": re.compile(r"\bMIDDLEWARE_BASE_URL\b"),
    "middleware_django_module": re.compile(r"\bfipai_middleware\b"),
}


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _is_scannable_file(path: Path) -> bool:
    name = path.name
    if any(pattern.match(name) for pattern in IGNORED_FILE_PATTERNS):
        return False
    if name in CODE_FILENAMES or name.startswith(".env."):
        return True
    return path.suffix.lower() in CODE_SUFFIXES


def _iter_code_files(paths: Iterable[Path]) -> Iterable[Path]:
    for root in paths:
        if not root.exists():
            continue
        if root.is_file():
            if _is_scannable_file(root):
                yield root
            continue
        for path in root.rglob("*"):
            if not path.is_file():
                continue
            if not _is_scannable_file(path):
                continue
            if any(part in IGNORED_DIR_NAMES for part in path.parts):
                continue
            yield path


def audit_paths(paths: Iterable[Path]) -> Dict[str, Any]:
    violations: List[Dict[str, Any]] = []
    scanned_files = 0
    for file_path in _iter_code_files(paths):
        scanned_files += 1
        try:
            lines = file_path.read_text(encoding="utf-8").splitlines()
        except (OSError, UnicodeDecodeError):
            continue
        for lineno, line in enumerate(lines, start=1):
            for rule, pattern in FORBIDDEN_PATTERNS.items():
                if pattern.search(line):
                    violations.append(
                        {
                            "path": str(file_path),
                            "line": lineno,
                            "rule": rule,
                            "text": line.strip(),
                        }
                    )
    return {
        "pass": len(violations) == 0,
        "scanned_files": scanned_files,
        "violations": violations,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Audit source code for direct middleware dependency references.")
    parser.add_argument("--paths", nargs="+", default=list(DEFAULT_SCAN_PATHS), help="Directories/files to scan")
    parser.add_argument("--output", default="", help="Optional output JSON path")
    args = parser.parse_args()

    scan_paths = [Path(p).resolve() for p in args.paths]
    result = audit_paths(scan_paths)
    payload = {
        "generated_at": _utc_now_iso(),
        "paths": [str(p) for p in scan_paths],
        "result": result,
    }

    print("[middleware-dependency-audit] summary")
    print(json.dumps({"pass": result["pass"], "scanned_files": result["scanned_files"], "violations": result["violations"]}, ensure_ascii=False, indent=2))

    output = str(args.output).strip()
    if output:
        out_path = Path(output)
        if not out_path.is_absolute():
            out_path = Path.cwd() / out_path
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[middleware-dependency-audit] report written: {out_path}")

    return 0 if result["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
