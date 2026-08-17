# Middleware Decommission Migration Board

## Scope

- Target: fully decommission `services/middleware` and run production traffic only through:
  - `services/gateway`
  - `services/appbuilder`
  - `services/platform-control`
  - `services/platform-runtime`
  - `services/infrastructure`
  - `services/console`
- Start date: `2026-06-19`
- Recommended end date (steady track): `2026-08-28`

## Milestones

| Milestone | Date Range | Exit Criteria | Status |
|---|---|---|---|
| M0 Baseline Stabilization | 2026-06-22 ~ 2026-07-03 | CI green, lint green, e2e green, middleware feature-freeze | TODO |
| M1 Capability Completion | 2026-07-06 ~ 2026-07-24 | Runtime task loop implemented, BFF parity validated, console no middleware dependency | TODO |
| M2 Integration + Canary | 2026-07-27 ~ 2026-08-14 | 10%->30%->50%->100% canary passed, audit reconciliation passed | TODO |
| M3 Full Cutover | 2026-08-17 ~ 2026-08-21 | Middleware write traffic = 0, five-domain path fully active | TODO |
| M4 Decommission | 2026-08-24 ~ 2026-08-28 | Middleware routing removed, deployment removed, docs/runbook updated | TODO |

## Workstream Board

| ID | Milestone | Workstream | Task | Owner | Priority | Due Date | Status | Evidence |
|---|---|---|---|---|---|---|---|---|
| MB-001 | M0 | Quality Gate | Fix runtime lint `dict_row` F821 in `services/platform-runtime/app/runs_store.py` | codex | P0 | 2026-06-24 | DONE | `make lint` (passed on 2026-06-19) |
| MB-002 | M0 | E2E | Fix `tests/e2e/test_trigger_runtime_audit.py` control-audit trace assertion failure | codex | P0 | 2026-06-24 | DONE | `make test-e2e` (passed on 2026-06-19) |
| MB-003 | M0 | CI | Ensure `pr-minimal-checks` is fully green on PR and main | codex | P0 | 2026-06-25 | IN_PROGRESS | `make ci-pr-minimal` passed on 2026-06-19; pending GitHub PR/main run URL |
| MB-004 | M0 | Governance | Freeze middleware new features (bugfix only policy) | codex | P0 | 2026-06-25 | DONE | `docs/middleware-freeze-policy.md` |
| MB-005 | M1 | Runtime | Implement real `tasks list/detail/execute/dispatch` loop in runtime | codex | P0 | 2026-07-11 | DONE | `make test-runtime` + `make ci-pr-minimal` passed on 2026-06-19 |
| MB-006 | M1 | Gateway BFF | Validate `/api/v1/platform/**` parity and remove middleware fallthrough assumptions | codex | P0 | 2026-07-14 | DONE | `docs/gateway-bff-parity-checklist.md` + `make test-gateway` + `make contract-lint` |
| MB-007 | M1 | Console | Complete page-by-page API dependency audit; no middleware endpoints used | codex | P0 | 2026-07-17 | DONE | `docs/console-api-dependency-audit.md` |
| MB-008 | M1 | Control/AppBuilder | Fill missing fields for publish/governance/runtime config UIs | codex | P1 | 2026-07-18 | DONE | control `validation_errors` + appbuilder runtime schema metadata/validation + `make test-platform-control` + `make contract-lint` |
| MB-009 | M2 | Traffic | Canary rollout 10% -> 30% -> 50% -> 100% | codex | P0 | 2026-08-14 | IN_PROGRESS | `docs/canary-rollout-playbook.md`; awaiting staging/prod execution logs |
| MB-010 | M2 | Observability | Reconcile audit and run lineage by `trace_id/run_id` | codex | P0 | 2026-08-14 | IN_PROGRESS | `scripts/reconcile_audit_runtime.py` + `docs/audit-runtime-reconciliation.md`; pending staging/prod report output |
| MB-011 | M2 | NFR | Load/failure drills for gateway/runtime/infra critical paths | codex | P1 | 2026-08-14 | IN_PROGRESS | `scripts/run_nfr_drills.py` + `docs/nfr-drill-playbook.md` + local dry-run `reports/nfr_drill_local.*`; pending staging/prod report artifacts |
| MB-012 | M3 | Cutover | Set middleware write traffic to 0 and enforce read-only guard | codex | P0 | 2026-08-18 | IN_PROGRESS | `fipai_middleware/read_only_guard.py` + `tests/test_read_only_guard.py` + `docs/middleware-read-only-guard.md`; pending staging/prod traffic snapshot |
| MB-013 | M3 | Validation | 7-day post-cutover stability watch, no P0/P1 regression | codex | P0 | 2026-08-21 | IN_PROGRESS | `scripts/summarize_stability_watch.py` + `docs/stability-watch-playbook.md` + `docs/stability-watch-daily-template.json`; pending staging/prod daily logs |
| MB-014 | M4 | Infra Cleanup | Remove middleware service from deploy manifests and runtime routing | codex | P0 | 2026-08-26 | IN_PROGRESS | gateway settings/config cleanup + deploy env/compose cleanup + `docs/middleware-infra-cleanup.md`; pending staging/prod deploy diff |
| MB-015 | M4 | Repo Cleanup | Archive middleware docs/routes and mark code read-only | codex | P1 | 2026-08-27 | IN_PROGRESS | `scripts/archive_middleware_routes.py` + `docs/archive/middleware-routes-archive.md` + `services/middleware/READ_ONLY.md`; pending archived tag/docs link sign-off |
| MB-016 | M4 | Sign-off | Decommission acceptance review and final go/no-go | codex | P0 | 2026-08-28 | IN_PROGRESS | `scripts/summarize_decommission_signoff.py` + `scripts/check_decommission_evidence.py` + `scripts/run_decommission_gate.py` + `docs/decommission-signoff-playbook.md` + `docs/decommission-evidence-checklist.md`; pending staging/prod reports and sign-off records |

## Weekly Gate (Must Pass)

Run from repo root:

```bash
make lint
make contract-lint
make test-gateway
make test-middleware
make test-platform-control
make test-runtime
make test-e2e
make test-scripts
```

## Decommission Readiness Checklist

- [ ] Console full workflow works without middleware calls.
- [ ] Five-domain chain `auth -> route -> execute -> audit` passes in staging and production.
- [ ] 100% canary traffic stable for 7 consecutive days.
- [ ] Audit/run reconciliation delta `< 0.1%`.
- [ ] Rollback drill executed and documented.
- [ ] Middleware write traffic remains `0` for 7 consecutive days.

## Ownership Template

Use this template when assigning each board item:

```text
ID:
Owner:
Backup:
Start:
Due:
Current Status:
Blockers:
Next Action:
Evidence Link:
```

## Current Blockers (2026-07-04)

- P0: `scripts/finalize_middleware_decommission.sh` uses `docs/stability-watch-daily-template.json` as default for both staging/prod stability input, which can cause false-positive gate pass if env vars are not overridden.
- P0: `README.md` references `make test-appbuilder`, but `Makefile` has no `test-appbuilder` target, so the documented command fails directly.
- P0: `scripts/ci_pr_minimal.sh` does not run `services/appbuilder/tests`, leaving appbuilder regression risk outside minimal PR gate.
- P1: `scripts/cutover_middleware_off.sh` and `scripts/rollback_middleware_on.sh` rely on `rg`; environments without ripgrep may fail cutover/rollback scripts.

## Immediate Fix Order

- 1) Harden finalize script input policy: require explicit staging/prod stability files or reject template path in non-dry-run mode.
- 2) Align test docs and Makefile: add `test-appbuilder` target or update README command list.
- 3) Add appbuilder tests to `make ci-pr-minimal`.
- 4) Replace `rg` dependency in cutover/rollback scripts with `grep -x` or add dependency check/fallback.
