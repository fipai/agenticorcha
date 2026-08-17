# Gateway Routing Matrix

## Decision Order

1. Forced channel (`force_channel`) if enabled.
2. Simple message check + direct_llm enabled for tenant.
3. Scenario policy (`routing_rules.scenarios.<scenario>.preferred_channel`).
4. Tenant policy (`routing_rules.tenants.<tenant_id>.default_complex_channel`).
5. Message hint (`multi_agent` intent keywords).
6. Weighted policy (`channel_weights`).
7. Fallback (`single_agent`).

## Tenant Strategy

Tenant-level config example:

```json
{
  "routing_rules": {
    "tenants": {
      "tenant_strict": {
        "disable_direct_llm": true,
        "default_complex_channel": "single_agent"
      },
      "tenant_collab": {
        "default_complex_channel": "multi_agent"
      }
    }
  }
}
```

Effect:

- `disable_direct_llm=true` forces even short messages to complex path.
- `default_complex_channel` sets tenant default when no scenario override exists.

## Scenario Strategy

Scenario-level config example:

```json
{
  "routing_rules": {
    "scenarios": {
      "planning": { "preferred_channel": "multi_agent" },
      "research": { "preferred_channel": "single_agent" }
    }
  }
}
```

Scenario source priority:

1. `context.extra.scenario`
2. Lightweight message inference (`planning` / `research`)

## Fallback and Failover

- If configured channel is disabled, Gateway falls back to next decision layer.
- If all complex candidates are unavailable, fallback is `single_agent`.
- Runtime path is fixed to `platform-runtime`; failover is handled by runtime service health and deployment rollback.

## Observability

`explain_route` and route logs expose decision reason values:

- `scenario_rule`
- `tenant_rule`
- `message_hint`
- `weighted_policy`
- `fallback_default`

This makes route decisions auditable per tenant and scenario.
