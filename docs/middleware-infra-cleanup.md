# Middleware Infra Cleanup (MB-014)

## Goal

Remove middleware-era deployment/runtime routing artifacts so active topology remains strictly:

- gateway
- appbuilder
- platform-control
- platform-runtime
- infrastructure
- console

## Cleanup Items

1. Gateway runtime routing cleanup
- removed legacy middleware compatibility keys from gateway settings/config defaults:
  - `fipai_base_url`
  - `runtime_backend`
- runtime mode switch now only controls `runtime_http_fallback_enabled`.
- removed `runtime_backend` metadata/health fields from gateway runtime path.

2. Deployment/env cleanup
- removed deprecated gateway env entries:
  - `FIPAI_BASE_URL`
  - `FIPAI_API_KEY`
  - `RUNTIME_BACKEND`
- removed `MIDDLEWARE_PORT` from `deploy/.env.example`.

3. Compose cleanup
- removed legacy env propagation in:
  - `deploy/docker-compose.dev.yml`
  - `services/gateway/docker-compose.yml`

## Verification

```bash
make test-gateway
make test-e2e
make ci-pr-minimal
```

All checks should pass with no middleware routing dependency in active gateway path.
