#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _load_json(path: Path) -> Dict[str, Any]:
    if not path.exists():
        return {}
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return {}
    return payload if isinstance(payload, dict) else {}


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


def _extract_pass(payload: Dict[str, Any]) -> bool:
    result = payload.get("result")
    if isinstance(result, dict):
        return _as_bool(result.get("pass", False), default=False)
    return _as_bool(payload.get("pass", False), default=False)


def build_env_status(env: str, reports_dir: Path) -> Dict[str, Any]:
    evidence_path = reports_dir / f"decommission_evidence_{env}.json"
    gate_path = reports_dir / f"decommission_gate_{env}.json"
    signoff_path = reports_dir / f"decommission_signoff_{env}.json"

    evidence = _load_json(evidence_path)
    gate = _load_json(gate_path)
    signoff = _load_json(signoff_path)

    evidence_pass = _extract_pass(evidence)
    gate_pass = _extract_pass(gate)
    signoff_pass = _extract_pass(signoff)

    return {
        "env": env,
        "evidence_path": str(evidence_path),
        "gate_path": str(gate_path),
        "signoff_path": str(signoff_path),
        "evidence_pass": evidence_pass,
        "gate_pass": gate_pass,
        "signoff_pass": signoff_pass,
        "ready": bool(evidence_pass and gate_pass and signoff_pass),
    }


def build_overview(reports_dir: Path) -> Dict[str, Any]:
    staging = build_env_status("staging", reports_dir)
    prod = build_env_status("prod", reports_dir)
    return {
        "generated_at": _utc_now_iso(),
        "reports_dir": str(reports_dir),
        "envs": {
            "staging": staging,
            "prod": prod,
        },
        "overall_pass": bool(staging["ready"] and prod["ready"]),
    }


def _markdown(payload: Dict[str, Any]) -> str:
    lines = [
        "# Decommission Overview",
        "",
        f"- generated_at: {payload.get('generated_at')}",
        f"- overall_pass: {payload.get('overall_pass')}",
        "",
        "| Env | Evidence | Gate | Signoff | Ready |",
        "|---|---|---|---|---|",
    ]
    for env in ("staging", "prod"):
        row = (payload.get("envs") or {}).get(env, {})
        lines.append(
            f"| {env} | {row.get('evidence_pass')} | {row.get('gate_pass')} | {row.get('signoff_pass')} | {row.get('ready')} |"
        )
    lines.append("")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Summarize staging/prod decommission readiness overview.")
    parser.add_argument("--reports-dir", default="reports", help="Reports directory")
    parser.add_argument("--output-json", default="", help="Optional output JSON path")
    parser.add_argument("--output-md", default="", help="Optional output markdown path")
    args = parser.parse_args()

    reports_dir = Path(args.reports_dir).resolve()
    payload = build_overview(reports_dir)

    print("[decommission-overview] summary")
    print(json.dumps({"overall_pass": payload["overall_pass"], "envs": payload["envs"]}, ensure_ascii=False, indent=2))

    if str(args.output_json).strip():
        out = Path(args.output_json)
        if not out.is_absolute():
            out = Path.cwd() / out
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[decommission-overview] json report written: {out}")

    if str(args.output_md).strip():
        out = Path(args.output_md)
        if not out.is_absolute():
            out = Path.cwd() / out
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(_markdown(payload), encoding="utf-8")
        print(f"[decommission-overview] markdown report written: {out}")

    return 0 if payload.get("overall_pass") else 1


if __name__ == "__main__":
    raise SystemExit(main())
