#!/usr/bin/env python3
from __future__ import annotations

import argparse
import sys
from pathlib import Path

import yaml
from openapi_spec_validator import validate_spec


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate OpenAPI contract files")
    parser.add_argument("files", nargs="+", help="OpenAPI yaml/json files")
    args = parser.parse_args()

    ok = True
    for raw in args.files:
        path = Path(raw)
        if not path.exists():
            print(f"[contract-lint] missing file: {path}", file=sys.stderr)
            ok = False
            continue
        try:
            with path.open("r", encoding="utf-8") as f:
                doc = yaml.safe_load(f)
            validate_spec(doc)
            print(f"[contract-lint] OK: {path}")
        except Exception as exc:
            ok = False
            print(f"[contract-lint] FAIL: {path}: {exc}", file=sys.stderr)
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
