# Runtime Execution Graph

## Goal

Use one execution graph model for both single-agent and multi-agent runtime flows.

## Unified Graph Model

- Node types:
  - `planner`
  - `worker`
  - `tool`
  - `reviewer`
- Edge types:
  - `next`
  - `handoff`
  - `retry`

Single-agent is treated as a one-role graph with one worker path.

## Trace and Lineage

Runtime execution metadata now carries:

- `run_id`: deterministic execution id.
- `parent_run_id`: upstream parent execution id when present.
- `trace_id`: cross-node trace identifier.

Propagation rules:

- If upstream context provides ids, reuse them.
- Otherwise generate deterministic `run_id` from tenant/session/channel/message seed.
- Default `trace_id` to `run_id`.

## Compatibility

- Existing response envelope stays unchanged:
  - `content`
  - `channel`
  - `metadata`
  - `error`
- New lineage fields are injected into `metadata`, preserving backward compatibility.

## External Adapter Layer

Runtime now exposes standardized adapter interfaces for three categories:

- `data_platform` adapter: sync query (`/api/data/query`) for structured enterprise data.
- `ops_brain` adapter: metrics fetch and insight publish (`/api/ops/metrics`, `/api/ops/insights`).
- `business_system` adapter: write operations such as CRM lead creation (`/api/crm/lead`).

Adapter baseline guarantees:

- Tenant context propagation via `X-Tenant-Id`.
- Configurable timeout + retry.
- Error classification (`timeout` / `http_status` / `unknown`) for unified runtime handling.

Webhook/trigger integration:

- Trigger handlers can invoke adapters as follow-up steps and persist errors into run steps.
- Incoming external webhook events still enter runtime through trigger dispatch path.
