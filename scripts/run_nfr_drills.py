#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import math
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Iterable, List, Optional, Sequence
from urllib import error, parse, request


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def clean_base_url(raw: str) -> str:
    text = (raw or "").strip().rstrip("/")
    if not text:
        return "http://localhost:8000/api/v1"
    return text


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


def percentile_ms(values: Sequence[float], pct: float) -> float:
    if not values:
        return 0.0
    p = max(0.0, min(float(pct), 100.0))
    ordered = sorted(float(v) for v in values)
    rank = int(math.ceil((p / 100.0) * len(ordered))) - 1
    rank = max(0, min(rank, len(ordered) - 1))
    return round(ordered[rank], 4)


def evaluate_load_thresholds(
    *,
    total_requests: int,
    failed_requests: int,
    p95_latency_ms: float,
    max_error_rate_pct: float,
    max_p95_latency_ms: float,
) -> Dict[str, Any]:
    total = max(0, int(total_requests))
    failed = max(0, int(failed_requests))
    error_rate = round(((failed / total) * 100.0), 4) if total > 0 else 100.0
    error_rate_pass = error_rate <= max_error_rate_pct
    p95_pass = p95_latency_ms <= max_p95_latency_ms
    return {
        "error_rate_pct": error_rate,
        "error_rate_pass": error_rate_pass,
        "p95_latency_ms": round(float(p95_latency_ms), 4),
        "p95_pass": p95_pass,
        "pass": bool(error_rate_pass and p95_pass),
    }


def _build_headers(tenant_id: Optional[str], auth_token: str) -> Dict[str, str]:
    headers = {"Accept": "application/json"}
    if tenant_id:
        headers["X-Tenant-Id"] = str(tenant_id)
    token = (auth_token or "").strip()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return headers


def _http_request(
    *,
    method: str,
    url: str,
    headers: Dict[str, str],
    body: Optional[Dict[str, Any]],
    timeout_seconds: float,
) -> Dict[str, Any]:
    payload = None
    req_headers = dict(headers)
    if body is not None:
        payload = json.dumps(body, ensure_ascii=False).encode("utf-8")
        req_headers["Content-Type"] = "application/json"

    started = time.perf_counter()
    req = request.Request(url=url, data=payload, method=method.upper(), headers=req_headers)
    try:
        with request.urlopen(req, timeout=timeout_seconds) as resp:
            raw = resp.read().decode("utf-8", errors="ignore")
            latency_ms = round((time.perf_counter() - started) * 1000.0, 4)
            return {
                "ok": True,
                "status_code": int(resp.status),
                "latency_ms": latency_ms,
                "response_text": raw,
                "error": "",
            }
    except error.HTTPError as exc:
        raw = exc.read().decode("utf-8", errors="ignore") if exc.fp else ""
        latency_ms = round((time.perf_counter() - started) * 1000.0, 4)
        return {
            "ok": False,
            "status_code": int(exc.code),
            "latency_ms": latency_ms,
            "response_text": raw,
            "error": "",
        }
    except Exception as exc:
        latency_ms = round((time.perf_counter() - started) * 1000.0, 4)
        return {
            "ok": False,
            "status_code": 0,
            "latency_ms": latency_ms,
            "response_text": "",
            "error": str(exc),
        }


def _build_url(base_url: str, path: str, query: Optional[Dict[str, Any]] = None) -> str:
    safe_path = "/" + path.lstrip("/")
    url = f"{base_url}{safe_path}"
    if not query:
        return url
    clean: Dict[str, Any] = {}
    for key, value in query.items():
        if value is None:
            continue
        if isinstance(value, str) and not value.strip():
            continue
        clean[key] = value
    if not clean:
        return url
    return f"{url}?{parse.urlencode(clean)}"


def _run_checks(
    *,
    base_url: str,
    auth_token: str,
    timeout_seconds: float,
    checks: Iterable[Dict[str, Any]],
) -> List[Dict[str, Any]]:
    rows: List[Dict[str, Any]] = []
    for check in checks:
        tenant_id = check.get("tenant_id")
        headers = _build_headers(tenant_id=tenant_id, auth_token=auth_token)
        result = _http_request(
            method=str(check.get("method") or "GET"),
            url=_build_url(base_url, str(check.get("path") or "/"), check.get("query")),
            headers=headers,
            body=check.get("body"),
            timeout_seconds=timeout_seconds,
        )
        expected_statuses = [int(x) for x in check.get("expected_statuses", [])]
        passed = result["status_code"] in set(expected_statuses)
        rows.append(
            {
                "name": str(check.get("name") or ""),
                "method": str(check.get("method") or "GET").upper(),
                "path": str(check.get("path") or ""),
                "tenant_scope": bool(tenant_id),
                "expected_statuses": expected_statuses,
                "status_code": result["status_code"],
                "latency_ms": result["latency_ms"],
                "pass": passed,
                "error": result["error"],
            }
        )
    return rows


def run_nfr_drills(
    *,
    base_url: str,
    tenant_id: str,
    auth_token: str,
    timeout_seconds: float,
    load_iterations: int,
    max_error_rate_pct: float,
    max_p95_latency_ms: float,
) -> Dict[str, Any]:
    health_checks = [
        {"name": "gateway_health", "method": "GET", "path": "/health/", "tenant_id": tenant_id, "expected_statuses": [200]},
        {"name": "runtime_health", "method": "GET", "path": "/platform/runtime/health/", "tenant_id": tenant_id, "expected_statuses": [200]},
        {"name": "control_health", "method": "GET", "path": "/platform/control/health/", "tenant_id": tenant_id, "expected_statuses": [200]},
        {"name": "appbuilder_health", "method": "GET", "path": "/platform/appbuilder/health/", "tenant_id": tenant_id, "expected_statuses": [200]},
        {"name": "infra_health", "method": "GET", "path": "/platform/infra/health/", "tenant_id": tenant_id, "expected_statuses": [200]},
    ]
    health_rows = _run_checks(
        base_url=base_url,
        auth_token=auth_token,
        timeout_seconds=timeout_seconds,
        checks=health_checks,
    )

    load_latencies: List[float] = []
    load_failures = 0
    for idx in range(max(1, int(load_iterations))):
        target = "/platform/runtime/health/" if idx % 2 == 0 else "/platform/infra/health/"
        res = _http_request(
            method="GET",
            url=_build_url(base_url, target),
            headers=_build_headers(tenant_id=tenant_id, auth_token=auth_token),
            body=None,
            timeout_seconds=timeout_seconds,
        )
        load_latencies.append(float(res.get("latency_ms") or 0.0))
        if res.get("status_code") != 200:
            load_failures += 1

    load_summary = evaluate_load_thresholds(
        total_requests=len(load_latencies),
        failed_requests=load_failures,
        p95_latency_ms=percentile_ms(load_latencies, 95.0),
        max_error_rate_pct=max_error_rate_pct,
        max_p95_latency_ms=max_p95_latency_ms,
    )
    load_summary["total_requests"] = len(load_latencies)
    load_summary["failed_requests"] = load_failures
    load_summary["p50_latency_ms"] = percentile_ms(load_latencies, 50.0)
    load_summary["max_latency_ms"] = round(max(load_latencies) if load_latencies else 0.0, 4)

    failure_checks = [
        {
            "name": "tenant_guard_tasks",
            "method": "GET",
            "path": "/platform/tasks/",
            "tenant_id": None,
            "expected_statuses": [400],
        },
        {
            "name": "tenant_guard_dispatch",
            "method": "POST",
            "path": "/platform/runtime/dispatch-trigger/",
            "tenant_id": None,
            "body": {"event_type": "message_received"},
            "expected_statuses": [400],
        },
        {
            "name": "invalid_runtime_execute_payload",
            "method": "POST",
            "path": "/platform/runtime/execute/",
            "tenant_id": tenant_id,
            "body": {},
            "expected_statuses": [422],
        },
        {
            "name": "invalid_runtime_mode",
            "method": "POST",
            "path": "/platform/runtime/mode/",
            "tenant_id": tenant_id,
            "body": {"mode": "invalid"},
            "expected_statuses": [400],
        },
    ]
    failure_rows = _run_checks(
        base_url=base_url,
        auth_token=auth_token,
        timeout_seconds=timeout_seconds,
        checks=failure_checks,
    )

    health_pass = all(_as_bool(row.get("pass"), default=False) for row in health_rows)
    failure_pass = all(_as_bool(row.get("pass"), default=False) for row in failure_rows)
    load_pass = _as_bool(load_summary.get("pass"), default=False)
    overall_pass = bool(health_pass and load_pass and failure_pass)

    return {
        "generated_at": utc_now_iso(),
        "base_url": base_url,
        "tenant_id": tenant_id,
        "thresholds": {
            "max_error_rate_pct": max_error_rate_pct,
            "max_p95_latency_ms": max_p95_latency_ms,
        },
        "health_checks": health_rows,
        "load_drill": load_summary,
        "failure_drills": failure_rows,
        "summary": {
            "health_pass": health_pass,
            "load_pass": load_pass,
            "failure_pass": failure_pass,
            "overall_pass": overall_pass,
        },
    }


def _to_markdown(report: Dict[str, Any]) -> str:
    lines = [
        "# NFR Drill Report",
        "",
        f"- generated_at: {report.get('generated_at')}",
        f"- base_url: {report.get('base_url')}",
        f"- tenant_id: {report.get('tenant_id')}",
        f"- overall_pass: {report.get('summary', {}).get('overall_pass')}",
        "",
        "## Health Checks",
        "",
        "| Name | Status | Expected | Latency(ms) | Pass |",
        "|---|---:|---:|---:|---|",
    ]
    for row in report.get("health_checks", []):
        lines.append(
            f"| {row.get('name')} | {row.get('status_code')} | {','.join(str(x) for x in row.get('expected_statuses', []))} | {row.get('latency_ms')} | {row.get('pass')} |"
        )

    load = report.get("load_drill", {})
    lines.extend(
        [
            "",
            "## Load Drill",
            "",
            f"- total_requests: {load.get('total_requests')}",
            f"- failed_requests: {load.get('failed_requests')}",
            f"- error_rate_pct: {load.get('error_rate_pct')}",
            f"- p50_latency_ms: {load.get('p50_latency_ms')}",
            f"- p95_latency_ms: {load.get('p95_latency_ms')}",
            f"- max_latency_ms: {load.get('max_latency_ms')}",
            f"- pass: {load.get('pass')}",
            "",
            "## Failure Drills",
            "",
            "| Name | Status | Expected | Pass |",
            "|---|---:|---:|---|",
        ]
    )
    for row in report.get("failure_drills", []):
        lines.append(
            f"| {row.get('name')} | {row.get('status_code')} | {','.join(str(x) for x in row.get('expected_statuses', []))} | {row.get('pass')} |"
        )

    lines.extend(
        [
            "",
            "## Summary",
            "",
            f"- health_pass: {report.get('summary', {}).get('health_pass')}",
            f"- load_pass: {report.get('summary', {}).get('load_pass')}",
            f"- failure_pass: {report.get('summary', {}).get('failure_pass')}",
            f"- overall_pass: {report.get('summary', {}).get('overall_pass')}",
        ]
    )
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Run NFR load/failure drills for middleware decommission.")
    parser.add_argument("--base-url", default="http://localhost:8000/api/v1", help="Gateway API base url")
    parser.add_argument("--tenant-id", required=True, help="Tenant id")
    parser.add_argument("--auth-token", default="", help="Bearer token (without Bearer prefix)")
    parser.add_argument("--timeout-seconds", type=float, default=10.0, help="HTTP timeout seconds")
    parser.add_argument("--load-iterations", type=int, default=120, help="Load probe requests")
    parser.add_argument("--max-error-rate-pct", type=float, default=1.0, help="Max allowed load error rate")
    parser.add_argument("--max-p95-latency-ms", type=float, default=800.0, help="Max allowed P95 latency")
    parser.add_argument("--output-json", default="", help="Optional report JSON output path")
    parser.add_argument("--output-md", default="", help="Optional report Markdown output path")
    args = parser.parse_args()

    try:
        report = run_nfr_drills(
            base_url=clean_base_url(args.base_url),
            tenant_id=str(args.tenant_id).strip(),
            auth_token=str(args.auth_token).strip(),
            timeout_seconds=max(0.1, float(args.timeout_seconds)),
            load_iterations=max(1, int(args.load_iterations)),
            max_error_rate_pct=max(0.0, float(args.max_error_rate_pct)),
            max_p95_latency_ms=max(0.0, float(args.max_p95_latency_ms)),
        )
    except Exception as exc:
        print(f"[nfr-drill] FAILED: {exc}", file=sys.stderr)
        return 2

    print("[nfr-drill] summary")
    print(json.dumps(report.get("summary", {}), ensure_ascii=False, indent=2))
    print(json.dumps(report.get("load_drill", {}), ensure_ascii=False, indent=2))

    output_json = str(args.output_json).strip()
    if output_json:
        path = Path(output_json)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[nfr-drill] json report written: {path}")

    output_md = str(args.output_md).strip()
    if output_md:
        path = Path(output_md)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(_to_markdown(report), encoding="utf-8")
        print(f"[nfr-drill] markdown report written: {path}")

    return 0 if report.get("summary", {}).get("overall_pass") else 1


if __name__ == "__main__":
    raise SystemExit(main())
