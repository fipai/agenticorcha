# Runtime Rollout Strategy

## Goal

Keep runtime execution stable under the `new` baseline and remove old-path ambiguity.

## Backend Resolution

Gateway uses a single backend mode:

- Runtime-only path (`platform-runtime`)
- Tenant canary override for old compatibility routing is no longer active in baseline code.

## Scope

Runtime routing applies to:

- `POST /api/v1/platform/triggers/dispatch/`
- `GET /api/v1/platform/tasks/`
- `GET /api/v1/platform/tasks/{task_id}/`
- `POST /api/v1/platform/tasks/{task_id}/execute/`

## Example Config

```json
{
  "runtime_http_fallback_enabled": false
}
```

## Rollback

- Rollback by restoring previous runtime/control/appbuilder/infrastructure image tags.
- Verify health + smoke tests before switching traffic back.

## Config Refresh via MQ

Runtime supports MQ-driven config refresh through `agent.config.update` (RabbitMQ exchange/topic).

- Exchange/Topic: `agent.config.update`
- Typical message:

```json
{
  "type": "agent_published",
  "tenant_id": "t_123",
  "agent_id": "a_456",
  "version": 2,
  "timestamp": 1718000000
}
```

Processing flow:

1. Runtime consumer receives `agent.config.update`.
2. Runtime refreshes local cache entry (`tenant_id + agent_id + version`).
3. On cache miss at execution time, runtime fallback-pulls config from AppBuilder API.

This keeps runtime decoupled from synchronous appbuilder dependency while preserving service isolation.

## NFR Baselines (Rate Limit + Trace + Metrics)

- Gateway enables tenant+route rate limiting baseline (requests/min window) for `/api/**`.
- Runtime and Infrastructure expose Prometheus-style `/metrics` endpoints.
- Cross-service audit correlation carries `trace_id`, `run_id`, `parent_run_id` through headers:
  - `X-Trace-Id`
  - `X-Run-Id`
  - `X-Parent-Run-Id`
- Infrastructure audit ingest persists correlation IDs for later querying/export.

## Control Plane Access Pattern

Console should not call platform-control directly in browser.
Use Gateway BFF control proxy endpoints instead:

- `GET /api/v1/platform/control/agents/spec/`
- `POST /api/v1/platform/control/agents/spec/draft/`
- `POST /api/v1/platform/control/agents/spec/validate/`
- `POST /api/v1/platform/control/agents/spec/publish/`
- `POST /api/v1/platform/control/agents/spec/rollback/`

Gateway injects internal control bearer token (`control_api_token`) and forwards tenant scope.
