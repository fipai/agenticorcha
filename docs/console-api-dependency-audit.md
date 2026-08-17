# Console API Dependency Audit

## Audit Date

- `2026-06-19`

## Goal

Confirm Console has no direct dependency on `services/middleware` during runtime calls.

## Findings

- Console API client base URL is Gateway BFF:
  - `services/console/src/utils/api.ts`
  - `baseURL = http://localhost:8000/api/v1` (dev) or `VITE_GW_BASE` (prod)
- Main API calls are under `/platform/**` (Gateway BFF namespace).
- No direct middleware host/path usage found:
  - no `:8001`
  - no `fipai_middleware`
  - no direct `/api/channels` or `/api/agents` middleware root calls from Console runtime API client.

## Endpoint Groups in Use

- Platform BFF:
  - `/platform/agents/**`
  - `/platform/runtime/**`
  - `/platform/control/**`
  - `/platform/tasks/**`
  - `/platform/triggers/**`
  - `/platform/config/**`
  - `/platform/audit/**`
  - `/platform/auth/**`
- Gateway direct debug/chat routes still via gateway prefix:
  - `/platform/chat/`
  - `/platform/ai/chat-v2/`
  - `/platform/channels/`
  - `/platform/skills/**`

## Evidence Commands

```bash
rg -n "axios.create|baseURL|/platform/|/appbuilder/|/channels/|middleware|8001|fipai_middleware" services/console/src services/console/README.md

rg -o "'/[^']+'|\"/[^\"]+\"" services/console/src/utils/api.ts services/console/src/utils/configApi.ts \
  | sed -E "s/^[^:]+:[0-9]+://" | tr -d "'\"" | sort -u
```

## Conclusion

- Console runtime API dependency is already Gateway-centric.
- Migration work should focus on backend parity (`gateway/runtime/control/appbuilder/infrastructure`) rather than frontend host switch.
