# Decommission Evidence Checklist

## Goal

Before final `MB-016` approval, verify required staging/prod evidence bundles are complete.

## Required Report Files (per env)

- `reports/stability_watch_<env>.json`
- `reports/audit_reconcile_<env>.json`
- `reports/nfr_drill_<env>.json`
- `reports/decommission_signoff_<env>.json`

## Command

```bash
make decommission-evidence ENV=staging
make decommission-evidence ENV=prod
make decommission-gate ENV=staging
make decommission-gate ENV=prod
make decommission-overview
```

## Expected Result

- exit code `0` when all required files exist
- exit code `1` when any required file is missing
- output report at:
  - `reports/decommission_evidence_staging.json`
  - `reports/decommission_evidence_prod.json`
  - `reports/decommission_gate_staging.json`
  - `reports/decommission_gate_prod.json`
  - `reports/decommission_overview.json`

## Usage in MB-016

Attach both evidence reports to final sign-off record and keep matching source reports in the same release folder.
