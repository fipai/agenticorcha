# Middleware Feature Freeze Policy

## Effective Date

- Effective from: `2026-06-19`
- Scope: `services/middleware/**`

## Policy

- `services/middleware` is now in **feature freeze** mode.
- New business features must be implemented in:
  - `services/gateway`
  - `services/appbuilder`
  - `services/platform-control`
  - `services/platform-runtime`
  - `services/infrastructure`

## Allowed Changes in Middleware

- P0/P1 production bug fixes.
- Security patching.
- Compatibility hotfixes strictly required for migration continuity.
- Observability additions needed for cutover risk control.

## Disallowed Changes in Middleware

- New API features.
- New data model capabilities not required for migration rollback safety.
- New UI/product features coupled to middleware endpoints.
- Any net-new dependency introduced only for middleware feature expansion.

## Exception Process

- Exception requires explicit approval from:
  - Platform owner
  - Runtime owner
  - Release manager
- Required fields in exception record:
  - business impact
  - rollback impact
  - planned removal date
  - migration dependency linkage (`MB-*` id)

## Enforcement

- PR touching `services/middleware/**` must include one of:
  - `type:bugfix`
  - `type:security`
  - `type:migration-compat`
- Any other change type is blocked until explicit exception approval.

## Exit Criteria

- Policy remains active until M4 sign-off in:
  - `docs/middleware-decommission-board.md`
