# Step 2 Boundary Contract

> Archived migration note: this document records an old middleware-era boundary and is not the current production baseline.

## Goal

Enforce a single external API entry for Console:

- Console -> Gateway (`/api/v1/*`)
- Gateway -> Middleware (`/api/*` internal)

## Boundary Rules

1. Gateway owns channel routing decisions (`direct_llm`, `single_agent`, `multi_agent`).
2. Middleware owns platform domain execution (Agent/Workflow/Config/Auth data APIs).
3. Console must not call Middleware directly.

## Implemented in this step

1. Added Gateway BFF endpoints under `/api/v1/platform/*` for dashboard/agents/workflows/auth/config/contact.
2. Switched Console API client to use Gateway only.
3. Added initial OpenAPI contract at `packages/contracts/openapi/gateway-platform-v1.yaml`.
4. Added E2E verification checklist at `docs/archive/step2-e2e-checklist.md`.

## Non-goals in this step

1. No deep business logic refactor.
2. No auth model redesign.
3. No middleware API schema changes.
