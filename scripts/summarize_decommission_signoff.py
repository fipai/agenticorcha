#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _truthy(raw: str) -> bool:
    text = str(raw or "").strip().lower()
    return text in {"1", "true", "yes", "y", "on"}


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


def _load_json(path: str) -> Dict[str, Any]:
    if not str(path).strip():
        return {}
    p = Path(path)
    if not p.exists():
        raise RuntimeError(f"file not found: {p}")
    payload = json.loads(p.read_text(encoding="utf-8"))
    return payload if isinstance(payload, dict) else {}


def evaluate_signoff(
    *,
    stability_summary: Dict[str, Any],
    audit_summary: Dict[str, Any],
    nfr_summary: Dict[str, Any],
    console_no_middleware_calls: bool,
    lineage_chain_pass: bool,
    canary_stable_pass: bool,
    rollback_drill_done: bool,
) -> Dict[str, Any]:
    checks = {
        "console_no_middleware_calls": _as_bool(console_no_middleware_calls, default=False),
        "lineage_chain": _as_bool(lineage_chain_pass, default=False),
        "canary_100pct_stable_7d": _as_bool(canary_stable_pass, default=False),
        "rollback_drill": _as_bool(rollback_drill_done, default=False),
        "stability_watch": _as_bool(stability_summary.get("pass", False), default=False),
        "audit_reconciliation": _as_bool((audit_summary.get("threshold") or {}).get("pass", False), default=False),
        "nfr_drill": _as_bool((nfr_summary.get("summary") or {}).get("overall_pass", False), default=False),
    }
    failed = [name for name, ok in checks.items() if not ok]
    return {
        "pass": len(failed) == 0,
        "checks": checks,
        "failed_checks": failed,
        "stability": {
            "pass": _as_bool(stability_summary.get("pass", False), default=False),
            "clean_days": stability_summary.get("clean_days"),
            "required_days": stability_summary.get("required_days"),
        },
        "audit": {
            "pass": _as_bool((audit_summary.get("threshold") or {}).get("pass", False), default=False),
            "worst_delta_ratio_pct": (audit_summary.get("delta") or {}).get("worst_delta_ratio_pct"),
            "target_max_delta_ratio_pct": (audit_summary.get("threshold") or {}).get("target_max_delta_ratio_pct"),
        },
        "nfr": {
            "pass": _as_bool((nfr_summary.get("summary") or {}).get("overall_pass", False), default=False),
        },
    }


def _markdown(report: Dict[str, Any], approver: str) -> str:
    lines = [
        "# Decommission Final Sign-off",
        "",
        f"- generated_at: {utc_now_iso()}",
        f"- approver: {approver or 'TBD'}",
        f"- go_no_go: {'go' if report.get('pass') else 'no-go'}",
        "",
        "## Gate Checks",
        "",
        "| Check | Pass |",
        "|---|---|",
    ]
    for name, ok in (report.get("checks") or {}).items():
        lines.append(f"| {name} | {ok} |")
    lines.extend(
        [
            "",
            "## Failed Checks",
            "",
            f"- {', '.join(report.get('failed_checks', [])) if report.get('failed_checks') else 'none'}",
        ]
    )
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate middleware decommission final sign-off summary.")
    parser.add_argument("--stability-report", default="", help="Path to stability watch JSON report")
    parser.add_argument("--audit-report", default="", help="Path to audit reconcile JSON report")
    parser.add_argument("--nfr-report", default="", help="Path to NFR drill JSON report")
    parser.add_argument("--console-pass", default="false", help="Console workflow no middleware calls")
    parser.add_argument("--lineage-pass", default="false", help="Five-domain lineage chain pass")
    parser.add_argument("--canary-pass", default="false", help="100%% canary stable for 7 days")
    parser.add_argument("--rollback-pass", default="false", help="Rollback drill executed")
    parser.add_argument("--approver", default="", help="Approver name")
    parser.add_argument("--output-json", default="", help="Optional output JSON path")
    parser.add_argument("--output-md", default="", help="Optional output markdown path")
    args = parser.parse_args()

    try:
        stability_payload = _load_json(args.stability_report)
        stability_summary = stability_payload.get("summary") if isinstance(stability_payload.get("summary"), dict) else stability_payload
        audit_payload = _load_json(args.audit_report)
        nfr_payload = _load_json(args.nfr_report)
        report = evaluate_signoff(
            stability_summary=stability_summary if isinstance(stability_summary, dict) else {},
            audit_summary=audit_payload,
            nfr_summary=nfr_payload,
            console_no_middleware_calls=_truthy(args.console_pass),
            lineage_chain_pass=_truthy(args.lineage_pass),
            canary_stable_pass=_truthy(args.canary_pass),
            rollback_drill_done=_truthy(args.rollback_pass),
        )
    except Exception as exc:
        print(f"[decommission-signoff] FAILED: {exc}", file=sys.stderr)
        return 2

    print("[decommission-signoff] summary")
    print(json.dumps({"pass": report["pass"], "failed_checks": report["failed_checks"]}, ensure_ascii=False, indent=2))

    output_json = str(args.output_json).strip()
    if output_json:
        path = Path(output_json)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps({"generated_at": utc_now_iso(), "approver": args.approver, "result": report}, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[decommission-signoff] json report written: {path}")

    output_md = str(args.output_md).strip()
    if output_md:
        path = Path(output_md)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(_markdown(report, approver=args.approver), encoding="utf-8")
        print(f"[decommission-signoff] markdown report written: {path}")

    return 0 if report.get("pass") else 1


if __name__ == "__main__":
    raise SystemExit(main())
