# AgenticOrcha (奥察) Platformization Boundaries v2

## Objective

Define stable ownership boundaries across Gateway, AppBuilder, RuntimeEngine, and Infrastructure for the current runtime-only baseline.

## Ownership

- Gateway:
  - Owns route decision policy.
  - Resolves tenant/scenario strategy and failover path.
  - Does not own execution logic implementation.
- AppBuilder:
  - Owns agent/skill/resource/workflow/trigger definitions and publishing lifecycle.
  - Provides internal spec/config APIs and pushes config updates to RuntimeEngine.
- Control Plane:
  - Owns agent/workflow configuration, publish lifecycle, snapshot APIs, and governance.
  - Exposes versioned control contracts to Console and Gateway.
- Runtime Plane:
  - Owns single-agent and multi-agent execution orchestration.
  - Owns run metadata (`run_id`, `parent_run_id`, `trace_id`) and execution lineage.
- Infrastructure:
  - Owns auth verify, audit, model gateway, and shared retrieval/storage primitives.
  - Serves as the only model invocation gateway for runtime/control services.
- Legacy Adapter (historical):
  - Reserved for migration history reference only.
  - No active traffic and no new feature work.

## API Boundary Rules

- Cross-service calls must use `contracts/control-runtime-openapi.yaml` paths and fields.
- Console-facing BFF paths are unified under gateway prefix: `/api/v1/platform/**`.
- Domain prefixes are unified as:
  - `/api/gateway/**`
  - `/api/appbuilder/**`
  - `/api/runtime/**`
  - `/api/infra/**`
  - `/api/v1/platform/**` (console BFF)
- Every public path must carry explicit service ownership (`x-service`).
- Channel values are constrained to `single_agent`, `multi_agent`, and `auto` for runtime contracts.
- `direct_llm` remains a Gateway local channel and must not leak into Runtime execute contract.
- Shared request context must carry `tenant_id`, `user_id`, `trace_id`, `run_id`, `parent_run_id`.

## Deprecation Scope (Legacy Adapter)

- Legacy route decision endpoints and keyword routing behavior are frozen.
- New feature work for orchestration and task execution moves to Runtime Plane.
- New config lifecycle and publish flows move to Control Plane.

## Migration Guardrails

- Gateway runtime routing is fixed to `platform-runtime` in the active baseline.
- Maintain backward-compatible response envelope (`content`, `channel`, `metadata`, `error`).
- Add parity tests between runtime/appbuilder/infra flows before production releases.

## Expected Outcome

- Gateway remains thin and policy-driven.
- Runtime evolves as the execution kernel.
- Control Plane evolves as the configuration and governance source of truth.
- AppBuilder and Infrastructure become stable reusable service domains.
- Legacy adapter remains archived and isolated from active architecture changes.
