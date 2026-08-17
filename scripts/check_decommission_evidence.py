#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, Iterable, List


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _is_valid_json(path: Path) -> bool:
    try:
        json.loads(path.read_text(encoding="utf-8"))
        return True
    except (OSError, json.JSONDecodeError):
        return False


def check_required_reports(paths: Iterable[Path]) -> Dict[str, object]:
    missing: List[str] = []
    existing: List[str] = []
    invalid: List[str] = []
    for path in paths:
        if path.exists():
            existing.append(str(path))
            if not _is_valid_json(path):
                invalid.append(str(path))
        else:
            missing.append(str(path))
    return {
        "pass": len(missing) == 0 and len(invalid) == 0,
        "existing": existing,
        "missing": missing,
        "invalid": invalid,
    }


def _build_required_paths(reports_dir: Path, env_name: str) -> List[Path]:
    suffix = env_name.strip().lower()
    return [
        reports_dir / f"stability_watch_{suffix}.json",
        reports_dir / f"audit_reconcile_{suffix}.json",
        reports_dir / f"nfr_drill_{suffix}.json",
        reports_dir / f"decommission_signoff_{suffix}.json",
    ]


def main() -> int:
    parser = argparse.ArgumentParser(description="Check decommission evidence bundle completeness.")
    parser.add_argument("--reports-dir", default="reports", help="Reports directory")
    parser.add_argument("--env", required=True, help="Environment name, e.g. staging/prod")
    parser.add_argument("--output", default="", help="Optional output JSON path")
    args = parser.parse_args()

    reports_dir = Path(args.reports_dir).resolve()
    required_paths = _build_required_paths(reports_dir, args.env)
    result = check_required_reports(required_paths)

    payload = {
        "generated_at": _utc_now_iso(),
        "env": args.env,
        "reports_dir": str(reports_dir),
        "required": [str(p) for p in required_paths],
        "result": result,
    }

    print("[decommission-evidence] summary")
    print(json.dumps({"env": args.env, **result}, ensure_ascii=False, indent=2))

    output = str(args.output).strip()
    if output:
        out_path = Path(output)
        if not out_path.is_absolute():
            out_path = Path.cwd() / out_path
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[decommission-evidence] report written: {out_path}")

    return 0 if result["pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
