#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple
from urllib import error, parse, request


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _clean_base_url(raw: str) -> str:
    text = (raw or "").strip().rstrip("/")
    if not text:
        return "http://localhost:8000/api/v1"
    return text


def _http_get_json(
    url: str,
    *,
    tenant_id: str,
    auth_token: str,
    timeout_seconds: float,
) -> Dict[str, Any]:
    headers = {
        "Accept": "application/json",
        "X-Tenant-Id": tenant_id,
    }
    if auth_token:
        headers["Authorization"] = f"Bearer {auth_token}"
    req = request.Request(url=url, headers=headers, method="GET")
    try:
        with request.urlopen(req, timeout=timeout_seconds) as resp:
            content = resp.read().decode("utf-8")
    except error.HTTPError as exc:
        body = exc.read().decode("utf-8", errors="ignore") if exc.fp else ""
        raise RuntimeError(f"HTTP {exc.code} for {url}: {body}") from exc
    except Exception as exc:
        raise RuntimeError(f"request failed for {url}: {exc}") from exc

    if not content.strip():
        return {}
    try:
        payload = json.loads(content)
    except json.JSONDecodeError as exc:
        raise RuntimeError(f"invalid json from {url}: {exc}") from exc
    if not isinstance(payload, dict):
        raise RuntimeError(f"unexpected payload type from {url}: {type(payload).__name__}")
    return payload


def _build_url(base_url: str, path: str, params: Dict[str, Any]) -> str:
    query = {}
    for key, value in params.items():
        if value is None:
            continue
        if isinstance(value, str) and value.strip() == "":
            continue
        query[key] = value
    encoded = parse.urlencode(query)
    if encoded:
        return f"{base_url}{path}?{encoded}"
    return f"{base_url}{path}"


def _fetch_runtime_runs(
    *,
    base_url: str,
    tenant_id: str,
    auth_token: str,
    from_time: str,
    to_time: str,
    timeout_seconds: float,
    max_pages: int,
    page_size: int,
) -> List[Dict[str, Any]]:
    rows: List[Dict[str, Any]] = []
    for page in range(1, max_pages + 1):
        url = _build_url(
            base_url,
            "/platform/runtime/runs/",
            {
                "page": page,
                "page_size": page_size,
            },
        )
        payload = _http_get_json(url, tenant_id=tenant_id, auth_token=auth_token, timeout_seconds=timeout_seconds)
        batch = payload.get("results")
        if not isinstance(batch, list):
            batch = []
        if not batch:
            break
        rows.extend([x for x in batch if isinstance(x, dict)])
        if len(batch) < page_size:
            break

    def _in_window(item: Dict[str, Any]) -> bool:
        ts = str(item.get("started_at") or "")
        if from_time and ts and ts < from_time:
            return False
        if to_time and ts and ts > to_time:
            return False
        return True

    return [row for row in rows if _in_window(row)]


def _fetch_audit_events(
    *,
    base_url: str,
    tenant_id: str,
    auth_token: str,
    from_time: str,
    to_time: str,
    timeout_seconds: float,
    max_pages: int,
    page_size: int,
) -> List[Dict[str, Any]]:
    rows: List[Dict[str, Any]] = []
    for page in range(1, max_pages + 1):
        url = _build_url(
            base_url,
            "/platform/audit/events/",
            {
                "tenant_id": tenant_id,
                "from_time": from_time or None,
                "to_time": to_time or None,
                "page": page,
                "page_size": page_size,
            },
        )
        payload = _http_get_json(url, tenant_id=tenant_id, auth_token=auth_token, timeout_seconds=timeout_seconds)
        batch = payload.get("results")
        if not isinstance(batch, list):
            batch = []
        if not batch:
            break
        rows.extend([x for x in batch if isinstance(x, dict)])
        if len(batch) < page_size:
            break
    return rows


def _collect_runtime_ids(runs: List[Dict[str, Any]]) -> Tuple[set[str], set[str]]:
    run_ids: set[str] = set()
    trace_ids: set[str] = set()
    for row in runs:
        run_id = str(row.get("run_id") or "").strip()
        trace_id = str(row.get("trace_id") or "").strip()
        if run_id:
            run_ids.add(run_id)
        if trace_id:
            trace_ids.add(trace_id)
    return run_ids, trace_ids


def _collect_audit_ids(events: List[Dict[str, Any]]) -> Tuple[set[str], set[str], List[Dict[str, Any]]]:
    run_ids: set[str] = set()
    trace_ids: set[str] = set()
    events_with_lineage: List[Dict[str, Any]] = []
    for row in events:
        run_id = str(row.get("run_id") or "").strip()
        trace_id = str(row.get("trace_id") or "").strip()
        if run_id:
            run_ids.add(run_id)
        if trace_id:
            trace_ids.add(trace_id)
        if run_id or trace_id:
            events_with_lineage.append(row)
    return run_ids, trace_ids, events_with_lineage


def _as_percent(numerator: int, denominator: int) -> float:
    if denominator <= 0:
        return 0.0
    return round((numerator / denominator) * 100.0, 4)


def reconcile(
    *,
    base_url: str,
    tenant_id: str,
    auth_token: str,
    from_time: str,
    to_time: str,
    timeout_seconds: float,
    max_pages: int,
    page_size: int,
) -> Dict[str, Any]:
    runtime_runs = _fetch_runtime_runs(
        base_url=base_url,
        tenant_id=tenant_id,
        auth_token=auth_token,
        from_time=from_time,
        to_time=to_time,
        timeout_seconds=timeout_seconds,
        max_pages=max_pages,
        page_size=page_size,
    )
    audit_events = _fetch_audit_events(
        base_url=base_url,
        tenant_id=tenant_id,
        auth_token=auth_token,
        from_time=from_time,
        to_time=to_time,
        timeout_seconds=timeout_seconds,
        max_pages=max_pages,
        page_size=page_size,
    )

    runtime_run_ids, runtime_trace_ids = _collect_runtime_ids(runtime_runs)
    audit_run_ids, audit_trace_ids, audit_events_with_lineage = _collect_audit_ids(audit_events)

    runtime_only_run_ids = sorted(runtime_run_ids - audit_run_ids)
    audit_only_run_ids = sorted(audit_run_ids - runtime_run_ids)
    runtime_only_trace_ids = sorted(runtime_trace_ids - audit_trace_ids)
    audit_only_trace_ids = sorted(audit_trace_ids - runtime_trace_ids)

    run_id_den = max(len(runtime_run_ids), len(audit_run_ids), 1)
    trace_id_den = max(len(runtime_trace_ids), len(audit_trace_ids), 1)
    run_id_delta_ratio = round(
        ((len(runtime_only_run_ids) + len(audit_only_run_ids)) / run_id_den) * 100.0,
        4,
    )
    trace_id_delta_ratio = round(
        ((len(runtime_only_trace_ids) + len(audit_only_trace_ids)) / trace_id_den) * 100.0,
        4,
    )
    worst_delta_ratio = max(run_id_delta_ratio, trace_id_delta_ratio)

    return {
        "generated_at": _utc_now_iso(),
        "tenant_id": tenant_id,
        "base_url": base_url,
        "window": {
            "from_time": from_time or None,
            "to_time": to_time or None,
        },
        "counts": {
            "runtime_runs": len(runtime_runs),
            "runtime_run_ids": len(runtime_run_ids),
            "runtime_trace_ids": len(runtime_trace_ids),
            "audit_events": len(audit_events),
            "audit_events_with_lineage": len(audit_events_with_lineage),
            "audit_run_ids": len(audit_run_ids),
            "audit_trace_ids": len(audit_trace_ids),
        },
        "delta": {
            "runtime_only_run_ids": runtime_only_run_ids,
            "audit_only_run_ids": audit_only_run_ids,
            "runtime_only_trace_ids": runtime_only_trace_ids,
            "audit_only_trace_ids": audit_only_trace_ids,
            "runtime_only_run_ratio_pct": _as_percent(len(runtime_only_run_ids), len(runtime_run_ids) or 1),
            "audit_only_run_ratio_pct": _as_percent(len(audit_only_run_ids), len(audit_run_ids) or 1),
            "runtime_only_trace_ratio_pct": _as_percent(len(runtime_only_trace_ids), len(runtime_trace_ids) or 1),
            "audit_only_trace_ratio_pct": _as_percent(len(audit_only_trace_ids), len(audit_trace_ids) or 1),
            "run_id_delta_ratio_pct": run_id_delta_ratio,
            "trace_id_delta_ratio_pct": trace_id_delta_ratio,
            "worst_delta_ratio_pct": worst_delta_ratio,
        },
        "threshold": {
            "target_max_delta_ratio_pct": 0.1,
            "pass": worst_delta_ratio <= 0.1,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Reconcile runtime runs and audit lineage IDs.")
    parser.add_argument("--base-url", default="http://localhost:8000/api/v1", help="Gateway API base url")
    parser.add_argument("--tenant-id", required=True, help="Tenant id")
    parser.add_argument("--auth-token", default="", help="Bearer token without 'Bearer ' prefix")
    parser.add_argument("--from-time", default="", help="ISO8601 lower bound (optional)")
    parser.add_argument("--to-time", default="", help="ISO8601 upper bound (optional)")
    parser.add_argument("--timeout-seconds", type=float, default=10.0, help="HTTP timeout seconds")
    parser.add_argument("--max-pages", type=int, default=50, help="Max pages to fetch per endpoint")
    parser.add_argument("--page-size", type=int, default=200, help="Page size for endpoint pagination")
    parser.add_argument("--output", default="", help="Write full json report to file")
    args = parser.parse_args()

    try:
        report = reconcile(
            base_url=_clean_base_url(args.base_url),
            tenant_id=str(args.tenant_id).strip(),
            auth_token=str(args.auth_token).strip(),
            from_time=str(args.from_time).strip(),
            to_time=str(args.to_time).strip(),
            timeout_seconds=float(args.timeout_seconds),
            max_pages=max(1, int(args.max_pages)),
            page_size=max(1, min(int(args.page_size), 500)),
        )
    except Exception as exc:
        print(f"[audit-reconcile] FAILED: {exc}", file=sys.stderr)
        return 2

    print("[audit-reconcile] summary")
    print(json.dumps({"counts": report["counts"], "delta": report["delta"], "threshold": report["threshold"]}, ensure_ascii=False, indent=2))

    output = str(args.output).strip()
    if output:
        out_path = Path(output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[audit-reconcile] report written: {out_path}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
