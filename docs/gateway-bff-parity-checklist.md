# Gateway BFF Parity Checklist

## Objective

Verify Gateway BFF paths are fully aligned to runtime/appbuilder/control/infrastructure ownership, with no middleware fallback assumptions in active routes.

## Scope

- Gateway BFF routes under `/api/v1/platform/**`
- Internal upstream routes under:
  - `/runtime/**`
  - `/api/appbuilder/**`
  - `/control/**`
  - `/api/infra/**`

## Runtime Task Paths (Validated)

| Gateway BFF | Upstream | Method | Tenant Required |
|---|---|---|---|
| `/api/v1/platform/tasks/` | `/runtime/tasks` | GET | Yes (`X-Tenant-Id`) |
| `/api/v1/platform/tasks/{task_id}/` | `/runtime/tasks/{task_id}` | GET | Yes (`X-Tenant-Id`) |
| `/api/v1/platform/tasks/{task_id}/execute/` | `/runtime/tasks/{task_id}/execute` | POST | Yes (`X-Tenant-Id`) |
| `/api/v1/platform/runtime/dispatch-trigger/` | `/runtime/dispatch-trigger` | POST | Yes (`X-Tenant-Id`) |

## Evidence

- Test coverage:
  - `services/gateway/tests/test_platform_bff.py`
- Contract coverage:
  - `contracts/aocha-platform-openapi.yaml` includes runtime task BFF/internal paths.
- Gate result:
  - `make test-gateway`
  - `make contract-lint`

## Middleware Dependency Rule

- Active BFF routing must target runtime/appbuilder/control/infrastructure only.
- No new `services/middleware` proxy route is allowed in Gateway.
