#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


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


def normalize_day(raw: Dict[str, Any]) -> Dict[str, Any]:
    date = str(raw.get("date") or "").strip()
    p0_count = int(raw.get("p0_count", 0) or 0)
    p1_count = int(raw.get("p1_count", 0) or 0)
    return {
        "date": date,
        "p0_count": max(0, p0_count),
        "p1_count": max(0, p1_count),
        "nfr_pass": _as_bool(raw.get("nfr_pass", False), default=False),
        "audit_pass": _as_bool(raw.get("audit_pass", False), default=False),
        "middleware_write_zero": _as_bool(raw.get("middleware_write_zero", False), default=False),
        "notes": str(raw.get("notes") or "").strip(),
    }


def evaluate_watch_window(rows: List[Dict[str, Any]], *, min_days: int = 7) -> Dict[str, Any]:
    normalized = [normalize_day(row) for row in rows if isinstance(row, dict)]
    normalized = [row for row in normalized if row.get("date")]
    normalized.sort(key=lambda x: x["date"])

    clean_days = 0
    regression_days: List[str] = []
    failed_gate_days: List[str] = []
    for row in normalized:
        has_regression = row["p0_count"] > 0 or row["p1_count"] > 0
        gate_pass = bool(row["nfr_pass"] and row["audit_pass"] and row["middleware_write_zero"])
        if has_regression:
            regression_days.append(row["date"])
        if not gate_pass:
            failed_gate_days.append(row["date"])
        if (not has_regression) and gate_pass:
            clean_days += 1

    expected = max(1, int(min_days))
    passed = len(normalized) >= expected and clean_days >= expected and not regression_days and not failed_gate_days

    return {
        "window_days": len(normalized),
        "required_days": expected,
        "clean_days": clean_days,
        "regression_days": regression_days,
        "failed_gate_days": failed_gate_days,
        "pass": passed,
        "days": normalized,
    }


def _render_markdown(report: Dict[str, Any]) -> str:
    summary = report.get("summary", {})
    lines = [
        "# Post-Cutover 7-Day Stability Report",
        "",
        f"- generated_at: {report.get('generated_at')}",
        f"- required_days: {summary.get('required_days')}",
        f"- observed_days: {summary.get('window_days')}",
        f"- clean_days: {summary.get('clean_days')}",
        f"- pass: {summary.get('pass')}",
        "",
        "## Daily Records",
        "",
        "| Date | P0 | P1 | NFR | Audit | Write=0 |",
        "|---|---:|---:|---|---|---|",
    ]
    for day in summary.get("days", []):
        lines.append(
            f"| {day.get('date')} | {day.get('p0_count')} | {day.get('p1_count')} | {day.get('nfr_pass')} | {day.get('audit_pass')} | {day.get('middleware_write_zero')} |"
        )

    lines.extend(
        [
            "",
            "## Regression Summary",
            "",
            f"- regression_days: {', '.join(summary.get('regression_days', [])) or 'none'}",
            f"- failed_gate_days: {', '.join(summary.get('failed_gate_days', [])) or 'none'}",
        ]
    )
    return "\n".join(lines) + "\n"


def _load_input(path: Path) -> List[Dict[str, Any]]:
    payload = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(payload, dict):
        days = payload.get("days")
        if isinstance(days, list):
            return [row for row in days if isinstance(row, dict)]
        return []
    if isinstance(payload, list):
        return [row for row in payload if isinstance(row, dict)]
    return []


def main() -> int:
    parser = argparse.ArgumentParser(description="Summarize 7-day post-cutover stability watch report.")
    parser.add_argument("--input", required=True, help="Input JSON path (list of day rows or {'days': [...]})")
    parser.add_argument("--min-days", type=int, default=7, help="Required clean watch days")
    parser.add_argument("--output-json", default="", help="Optional output JSON report path")
    parser.add_argument("--output-md", default="", help="Optional output Markdown report path")
    args = parser.parse_args()

    input_path = Path(str(args.input).strip())
    if not input_path.exists():
        print(f"[stability-watch] FAILED: input file not found: {input_path}", file=sys.stderr)
        return 2

    try:
        rows = _load_input(input_path)
        summary = evaluate_watch_window(rows, min_days=max(1, int(args.min_days)))
        report = {
            "generated_at": utc_now_iso(),
            "input": str(input_path),
            "summary": summary,
        }
    except Exception as exc:
        print(f"[stability-watch] FAILED: {exc}", file=sys.stderr)
        return 2

    print("[stability-watch] summary")
    print(json.dumps({k: v for k, v in summary.items() if k != "days"}, ensure_ascii=False, indent=2))

    output_json = str(args.output_json).strip()
    if output_json:
        out_path = Path(output_json)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[stability-watch] json report written: {out_path}")

    output_md = str(args.output_md).strip()
    if output_md:
        out_path = Path(output_md)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(_render_markdown(report), encoding="utf-8")
        print(f"[stability-watch] markdown report written: {out_path}")

    return 0 if summary.get("pass") else 1


if __name__ == "__main__":
    raise SystemExit(main())
