#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Tuple


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _truthy(raw: str) -> bool:
    return str(raw or "").strip().lower() in {"1", "true", "yes", "y", "on"}


def _as_bool(raw: Any, *, default: bool = False) -> bool:
    if isinstance(raw, bool):
        return raw
    if isinstance(raw, (int, float)):
        return bool(raw)
    if isinstance(raw, str):
        value = raw.strip().lower()
        if value in {"1", "true", "yes", "y", "on"}:
            return True
        if value in {"0", "false", "no", "n", "off", ""}:
            return False
    return default


def build_report_paths(reports_dir: Path, env_name: str) -> Dict[str, Path]:
    suffix = env_name.strip().lower()
    return {
        "stability": reports_dir / f"stability_watch_{suffix}.json",
        "audit": reports_dir / f"audit_reconcile_{suffix}.json",
        "nfr": reports_dir / f"nfr_drill_{suffix}.json",
        "signoff": reports_dir / f"decommission_signoff_{suffix}.json",
    }


def _load_json(path: Path) -> Tuple[Dict[str, Any], bool]:
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return {}, False
    if not isinstance(payload, dict):
        return {}, False
    return payload, True


def _report_pass(kind: str, payload: Dict[str, Any]) -> bool:
    result = payload.get("result")
    if isinstance(result, dict) and "pass" in result:
        return _as_bool(result.get("pass"), default=False)
    if kind == "stability":
        summary = payload.get("summary")
        if isinstance(summary, dict):
            return _as_bool(summary.get("pass", False), default=False)
    if kind == "audit":
        threshold = payload.get("threshold")
        if isinstance(threshold, dict):
            return _as_bool(threshold.get("pass", False), default=False)
    if kind == "nfr":
        summary = payload.get("summary")
        if isinstance(summary, dict):
            return _as_bool(summary.get("overall_pass", False), default=False)
    return _as_bool(payload.get("pass", False), default=False)


def evaluate_gate(*, report_paths: Dict[str, Path], manual_flags: Dict[str, bool]) -> Dict[str, object]:
    required_manual_flags = ("console", "lineage", "canary", "rollback")
    normalized_manual_flags = {
        key: _as_bool(manual_flags.get(key), default=False) for key in required_manual_flags
    }
    missing = [str(path) for path in report_paths.values() if not path.exists()]

    stability_exists = report_paths["stability"].exists()
    stability_payload, stability_valid = ({}, False)
    if stability_exists:
        stability_payload, stability_valid = _load_json(report_paths["stability"])
    audit_exists = report_paths["audit"].exists()
    audit_payload, audit_valid = ({}, False)
    if audit_exists:
        audit_payload, audit_valid = _load_json(report_paths["audit"])
    nfr_exists = report_paths["nfr"].exists()
    nfr_payload, nfr_valid = ({}, False)
    if nfr_exists:
        nfr_payload, nfr_valid = _load_json(report_paths["nfr"])
    signoff_exists = report_paths["signoff"].exists()
    signoff_payload, signoff_valid = ({}, False)
    if signoff_exists:
        signoff_payload, signoff_valid = _load_json(report_paths["signoff"])

    stability_pass = _report_pass("stability", stability_payload)
    audit_pass = _report_pass("audit", audit_payload)
    nfr_pass = _report_pass("nfr", nfr_payload)
    signoff_pass = _report_pass("signoff", signoff_payload)

    invalid_reports = []
    if stability_exists and not stability_valid:
        invalid_reports.append("stability")
    if audit_exists and not audit_valid:
        invalid_reports.append("audit")
    if nfr_exists and not nfr_valid:
        invalid_reports.append("nfr")
    if signoff_exists and not signoff_valid:
        invalid_reports.append("signoff")

    if missing:
        return {
            "pass": False,
            "stage": "evidence",
            "missing_reports": missing,
            "invalid_reports": invalid_reports,
            "manual_flags": normalized_manual_flags,
        }
    manual_ok = all(normalized_manual_flags.values())
    failed_reports = []
    if not stability_pass:
        failed_reports.append("stability")
    if not audit_pass:
        failed_reports.append("audit")
    if not nfr_pass:
        failed_reports.append("nfr")
    if not signoff_pass:
        failed_reports.append("signoff")

    if failed_reports:
        return {
            "pass": False,
            "stage": "quality",
            "missing_reports": [],
            "failed_reports": failed_reports,
            "invalid_reports": invalid_reports,
            "manual_flags": normalized_manual_flags,
            "report_pass": {
                "stability": stability_pass,
                "audit": audit_pass,
                "nfr": nfr_pass,
                "signoff": signoff_pass,
            },
        }

    return {
        "pass": bool(manual_ok),
        "stage": "signoff",
        "missing_reports": [],
        "invalid_reports": invalid_reports,
        "manual_flags": normalized_manual_flags,
        "signoff_pass": signoff_pass,
        "report_pass": {
            "stability": stability_pass,
            "audit": audit_pass,
            "nfr": nfr_pass,
            "signoff": signoff_pass,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Run decommission gate for staging/prod evidence and signoff.")
    parser.add_argument("--env", required=True, help="Environment name")
    parser.add_argument("--reports-dir", default="reports", help="Reports directory")
    parser.add_argument("--console-pass", default="false", help="Manual console workflow confirmation")
    parser.add_argument("--lineage-pass", default="false", help="Manual lineage chain confirmation")
    parser.add_argument("--canary-pass", default="false", help="Manual canary stability confirmation")
    parser.add_argument("--rollback-pass", default="false", help="Manual rollback drill confirmation")
    parser.add_argument("--output", default="", help="Optional output JSON path")
    args = parser.parse_args()

    report_paths = build_report_paths(Path(args.reports_dir).resolve(), args.env)
    manual_flags = {
        "console": _truthy(args.console_pass),
        "lineage": _truthy(args.lineage_pass),
        "canary": _truthy(args.canary_pass),
        "rollback": _truthy(args.rollback_pass),
    }
    result = evaluate_gate(report_paths=report_paths, manual_flags=manual_flags)

    payload = {
        "generated_at": _utc_now_iso(),
        "env": args.env,
        "report_paths": {k: str(v) for k, v in report_paths.items()},
        "result": result,
    }

    print("[decommission-gate] summary")
    print(json.dumps({"env": args.env, **result}, ensure_ascii=False, indent=2))

    output = str(args.output).strip()
    if output:
        out_path = Path(output)
        if not out_path.is_absolute():
            out_path = Path.cwd() / out_path
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[decommission-gate] report written: {out_path}")

    return 0 if result.get("pass") else 1


if __name__ == "__main__":
    raise SystemExit(main())
