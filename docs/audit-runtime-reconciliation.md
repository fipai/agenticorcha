# Audit vs Runtime Reconciliation

## Purpose

Provide a repeatable check for `MB-010`: reconcile runtime execution lineage with infrastructure audit lineage by:

- `run_id`
- `trace_id`

Target threshold in migration board:

- delta ratio `< 0.1%`

## Command

From repo root:

```bash
make audit-reconcile \
  TENANT_ID=1 \
  BASE_URL=http://localhost:8000/api/v1 \
  AUTH_TOKEN=<token> \
  FROM_TIME=2026-06-19T00:00:00Z \
  TO_TIME=2026-06-19T23:59:59Z \
  OUT=reports/audit_reconcile_tenant1_20260619.json
```

## Script

- `scripts/reconcile_audit_runtime.py`

It fetches:

- Runtime runs: `GET /platform/runtime/runs/`
- Audit events: `GET /platform/audit/events/`

Then computes:

- runtime-only run IDs
- audit-only run IDs
- runtime-only trace IDs
- audit-only trace IDs
- worst delta ratio percentage (run or trace)

## Output

- Console summary JSON.
- Full report JSON in `OUT` path.

Key fields:

- `counts.runtime_runs`
- `counts.audit_events_with_lineage`
- `delta.run_id_delta_ratio_pct`
- `delta.trace_id_delta_ratio_pct`
- `delta.worst_delta_ratio_pct`
- `threshold.pass`

## Pass/Fail Rule

- PASS when `threshold.pass == true`.
- FAIL when `threshold.pass == false`; investigate missing lineage propagation and audit ingest.

## Typical Follow-up

1. Inspect `runtime_only_*` IDs: likely missing audit ingest.
2. Inspect `audit_only_*` IDs: likely non-runtime events or stale windows.
3. Re-run after fixing propagation and re-check ratio.
