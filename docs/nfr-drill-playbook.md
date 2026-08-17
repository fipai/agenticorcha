# NFR Drill Playbook (MB-011)

## Goal

Run repeatable load/failure drills for middleware decommission critical paths:

- gateway health and routing
- runtime health path
- infrastructure health path
- tenant guard and invalid payload protection

## Command

Run from repo root:

```bash
make nfr-drill TENANT_ID=<tenant_id> \
  BASE_URL=http://localhost:8000/api/v1 \
  AUTH_TOKEN=<token_or_empty> \
  LOAD_ITERATIONS=120 \
  MAX_ERROR_RATE_PCT=1.0 \
  MAX_P95_LATENCY_MS=800 \
  OUT_JSON=reports/nfr_drill_<env>.json \
  OUT_MD=reports/nfr_drill_<env>.md
```

## Drill Contents

1. Health checks (must return 200)
   - `GET /health/`
   - `GET /platform/runtime/health/`
   - `GET /platform/control/health/`
   - `GET /platform/appbuilder/health/`
   - `GET /platform/infra/health/`
2. Load drill
   - round-robin `runtime/health` and `infra/health`
   - output `error_rate_pct`, `p50/p95/max latency`
3. Failure drills
   - missing-tenant guard checks (`/platform/tasks/`, `/platform/runtime/dispatch-trigger/`)
   - invalid payload check (`/platform/runtime/execute/`, `/platform/runtime/mode/`)

## Pass Criteria

- health checks all pass
- load error rate `<= MAX_ERROR_RATE_PCT`
- load P95 latency `<= MAX_P95_LATENCY_MS`
- failure drills return expected `4xx` status

Script exit code:

- `0`: all drills pass
- `1`: checks completed but threshold or assertion failed
- `2`: runtime/script error (connectivity, parsing, unexpected exception)

## Evidence Storage

Keep both artifacts per environment and run window:

- JSON: machine-readable source of truth
- Markdown: human-readable summary for board/sign-off

Recommended naming:

- `reports/nfr_drill_staging_<yyyymmdd>.json`
- `reports/nfr_drill_staging_<yyyymmdd>.md`
- `reports/nfr_drill_prod_<yyyymmdd>.json`
- `reports/nfr_drill_prod_<yyyymmdd>.md`
