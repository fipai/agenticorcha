# Decommission Sign-off Playbook (MB-016)

## Goal

Produce final go/no-go decision for middleware decommission based on automated reports and manual gates.

## Required Inputs

- Stability watch report (`MB-013`)
- Audit reconciliation report (`MB-010`)
- NFR drill report (`MB-011`)
- Manual confirmations:
  - console has no middleware dependency in active workflow
  - five-domain lineage chain passed
  - 100% canary stable for 7 days
  - rollback drill executed

## Command

```bash
make decommission-signoff \
  STABILITY_REPORT=reports/stability_watch_staging.json \
  AUDIT_REPORT=reports/audit_reconcile_staging.json \
  NFR_REPORT=reports/nfr_drill_staging.json \
  CONSOLE_PASS=true \
  LINEAGE_PASS=true \
  CANARY_PASS=true \
  ROLLBACK_PASS=true \
  APPROVER=<name> \
  OUT_JSON=reports/decommission_signoff_staging.json \
  OUT_MD=reports/decommission_signoff_staging.md
```

## Result Rules

`go` requires all checks true:

- `console_no_middleware_calls`
- `lineage_chain`
- `canary_100pct_stable_7d`
- `rollback_drill`
- `stability_watch`
- `audit_reconciliation`
- `nfr_drill`

Script exit code:

- `0`: go
- `1`: no-go
- `2`: input/runtime failure
