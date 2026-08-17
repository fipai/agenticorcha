# Agent Spec Lifecycle

## Scope

Control Plane owns the publish lifecycle for agent specification artifacts.

Lifecycle states:

- `draft`
- `validated`
- `published`

## State Transitions

1. Draft save
- Endpoint: `POST /control/agents/spec/draft`
- Result: updates draft payload and resets validation state.

2. Validate
- Endpoint: `POST /control/agents/spec/validate`
- Result: when minimum structure is valid, state moves to `validated`.

3. Publish
- Endpoint: `POST /control/agents/spec/publish`
- Preconditions: `validated=true`
- Result: creates immutable publish record with `version`, `published_at`.

4. Rollback
- Endpoint: `POST /control/agents/spec/rollback`
- Preconditions: target version exists in publish history.
- Result: current pointer is switched to target version and appended to history as a rollback publish event.

## Version Model

- `current_version`: active version pointer.
- `published`: latest publish metadata.
- `history`: append-only publish events.
- `rollback_target`: records previous active version at publish/rollback time.

## Console Consumption

Console Agent detail page reads control spec metadata and shows:

- lifecycle status
- current published version
- last publish timestamp
- rollback target (if present)

Control also exposes audit events:

- `GET /control/audit/events?tenant_id=<id>&agent_id=<id>&limit=<n>`
- Optional filters: `action`, `actor`, `from_time`, `to_time`
- Pagination: `page`, `page_size`
- CSV export: `GET /control/audit/events/export?tenant_id=<id>&agent_id=<id>...`

Asynchronous export jobs:

- `POST /control/audit/export-jobs` create job
- `GET /control/audit/export-jobs/{job_id}` check status
- `GET /control/audit/export-jobs/{job_id}/download` download result when ready
- Export job download expires after TTL (current default: 1 hour)

Audit actions include:

- `spec.draft.saved`
- `spec.validated` / `spec.validate_failed`
- `spec.published`
- `spec.rolled_back`

Operator identity resolution:

- Gateway BFF forwards `x-operator-id` when explicitly provided.
- If absent, Gateway resolves user identity through Infrastructure auth verify endpoint using the incoming bearer token.
- Control stores resolved identity in audit `actor`.

This gives operators a visible release state without entering control API tools.
