# AgenticOrcha Current Architecture Baseline

## Authoritative Service Topology

The active topology is five service domains:

- Console
- Gateway
- AppBuilder
- RuntimeEngine
- Infrastructure

Legacy adapter execution paths are not part of the active baseline.

## Runtime and Routing Baseline

- Gateway local handles `direct_llm`.
- Gateway forwards `single_agent` and `multi_agent` to RuntimeEngine.
- Gateway proxies build/governance resources to AppBuilder, Control, and Infrastructure.
- Runtime path is fixed to `platform-runtime` (no legacy backend switch).

## Auth and Audit Baseline

- Gateway verifies identity via Infrastructure auth endpoints.
- Audit read/export uses Infrastructure audit APIs.
- Control plane writes audit events to Infrastructure as source of truth.

## Documentation Policy

- Files prefixed with `step*` are migration history unless explicitly updated.
- Archived migration docs are stored under `docs/archive/`.
- For current boundaries and rollout, use:
  - `docs/platformization-boundaries-v2.md`
  - `docs/runtime-rollout-strategy.md`
  - `docs/aocha-deployment-runbook.md`
