# Post-Cutover Stability Watch Playbook (MB-013)

## Goal

Run a strict 7-day post-cutover watch and confirm:

- no `P0`/`P1` regression incidents
- daily NFR drill pass
- daily audit reconciliation pass
- middleware write traffic remains zero

## Input Format

Prepare a daily JSON file (array or `{ "days": [...] }`) with rows:

```json
[
  {
    "date": "2026-08-15",
    "p0_count": 0,
    "p1_count": 0,
    "nfr_pass": true,
    "audit_pass": true,
    "middleware_write_zero": true,
    "notes": "stage D day-1"
  }
]
```

Reference template:

- `docs/stability-watch-daily-template.json`

## Command

Run from repo root:

```bash
make stability-watch \
  IN=docs/stability-watch-daily-template.json \
  MIN_DAYS=7 \
  OUT_JSON=reports/stability_watch_<env>.json \
  OUT_MD=reports/stability_watch_<env>.md
```

## Pass Criteria

- observed days `>= MIN_DAYS`
- clean days `>= MIN_DAYS`
- no `regression_days` (`p0_count > 0` or `p1_count > 0`)
- no `failed_gate_days` (any of `nfr_pass/audit_pass/middleware_write_zero` is false)

Exit code:

- `0`: pass
- `1`: watch failed
- `2`: input/runtime error

## Evidence

Store both artifacts:

- JSON summary for machine verification
- Markdown summary for release sign-off / incident review
