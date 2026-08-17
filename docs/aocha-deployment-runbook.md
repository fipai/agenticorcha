# AgenticOrcha Deployment Runbook

## Scope

Production deployment baseline for five domains:

- gateway
- appbuilder
- runtime
- infrastructure
- console

## Deployment Artifacts

- Kubernetes templates: `deploy/k8s/`
- Production env template: `deploy/production/env.example`

## Required Environment and Secrets

- `OPENAI_API_KEY`
- `CONTROL_API_TOKEN`
- `INTERNAL_API_TOKEN`
- `INFRA_INTERNAL_TOKEN`
- `JWT_SECRET`
- `INFRA_AUTH_ENABLED=true`
- `JWT_AUTH_MIDDLEWARE_ENABLED=true`
- `DATABASE_URL`
- `REDIS_URL`
- `RABBITMQ_URL`

## Smoke Test

1. Verify gateway health and route:
   - `GET /`
   - `GET /api/v1/health/`
2. Verify infrastructure:
   - `GET /health`
   - `POST /internal/auth/verify`
3. Verify runtime:
   - `GET /runtime/health`
   - `POST /runtime/execute`
4. Verify appbuilder:
   - `GET /health`
   - `GET /api/appbuilder/agents/`
5. Verify console:
   - open `/` and login page

## Rollback

1. Scale down current deployment versions and restore previous image tags.
2. Keep gateway runtime routing fixed to `platform-runtime` baseline.
3. Verify smoke tests again on gateway/runtime/infrastructure/appbuilder.
4. Reconcile audit logs by `trace_id` and `run_id` for failed window.
