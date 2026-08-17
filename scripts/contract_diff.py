#!/usr/bin/env python3
from __future__ import annotations

import argparse
import sys
from pathlib import Path

import yaml


def _load(path: Path) -> dict:
    with path.open("r", encoding="utf-8") as f:
        data = yaml.safe_load(f)
    if not isinstance(data, dict):
        raise ValueError(f"invalid openapi document: {path}")
    return data


def _collect_ops(doc: dict) -> set[str]:
    paths = doc.get("paths") or {}
    ops: set[str] = set()
    for p, item in paths.items():
        if not isinstance(item, dict):
            continue
        for m in ("get", "post", "put", "patch", "delete", "options", "head"):
            if m in item:
                ops.add(f"{m.upper()} {p}")
    return ops


def main() -> int:
    parser = argparse.ArgumentParser(description="Check contract breaking changes")
    parser.add_argument("--base", required=True, help="base contract path")
    parser.add_argument("--head", required=True, help="head contract path")
    args = parser.parse_args()

    base_path = Path(args.base)
    head_path = Path(args.head)
    if not base_path.exists() or not head_path.exists():
        print("[contract-diff] base/head contract file not found", file=sys.stderr)
        return 1

    base = _load(base_path)
    head = _load(head_path)

    base_ops = _collect_ops(base)
    head_ops = _collect_ops(head)

    removed = sorted(base_ops - head_ops)
    if removed:
        print("[contract-diff] BREAKING: removed operations detected:", file=sys.stderr)
        for op in removed:
            print(f"  - {op}", file=sys.stderr)
        return 1

    print("[contract-diff] OK: no operation removal detected")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
