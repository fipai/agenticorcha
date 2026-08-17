# Canary Rollout Playbook (M2)

## Goal

Roll traffic from legacy middleware path to five-domain platform path safely:

- `gateway`
- `appbuilder`
- `platform-control`
- `platform-runtime`
- `infrastructure`
- `console`

## Preconditions

- `make ci-pr-minimal` is green on target release commit.
- Runtime task loop is available (`/runtime/tasks*`, `/runtime/dispatch-trigger`).
- Control and audit path is healthy.
- Rollback images/tags are prepared and verified.

## Traffic Stages

1. Stage A: 10%
2. Stage B: 30%
3. Stage C: 50%
4. Stage D: 100%

## Per-Stage Checklist

At each stage, execute:

1. Health checks
   - `GET /api/v1/health/`
   - `GET /api/v1/platform/runtime/health/`
   - `GET /api/v1/platform/control/health/`
   - `GET /api/v1/platform/appbuilder/health/`
   - `GET /api/v1/platform/infra/health/`
2. Functional checks
   - Trigger dispatch -> task list/detail -> task execute.
   - Runtime execute -> run list/detail.
   - Control spec validate/publish/rollback.
3. Audit checks
   - Trace propagation for `trace_id/run_id/parent_run_id`.
   - Control audit visibility in console.
4. Error budget checks
   - 5xx rate does not exceed baseline + 0.5%.
   - P95 latency does not exceed baseline + 20%.
5. NFR drill checks
   - Run `make nfr-drill TENANT_ID=<tenant_id> BASE_URL=<gateway_api_base>`.
   - Keep JSON and Markdown reports in `reports/` for stage evidence.

## Hold Duration

- 10%: >= 2 hours
- 30%: >= 4 hours
- 50%: >= 8 hours
- 100%: >= 24 hours (then enter 7-day stability watch)

## Rollback Triggers

Immediately rollback to previous stable tags if any condition is met:

- Continuous P0/P1 incidents in current stage.
- Audit reconciliation delta > 0.1%.
- Error budget exceeded for 15 minutes.
- Runtime core paths unavailable (`/runtime/execute` or `/runtime/tasks`).

## Rollback Steps

1. Restore previous deployment image tags.
2. Confirm traffic routes back to previous stable path.
3. Run smoke tests again.
4. Record incident window and `trace_id/run_id` range for postmortem.

## Sign-off Record Template

```text
Stage:
Start:
End:
Traffic:
SLO result:
Audit reconciliation result:
Incidents:
Decision: promote / hold / rollback
Approver:
```
