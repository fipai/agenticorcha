# Middleware Read-Only Guard (MB-012)

## Goal

Enforce middleware write traffic to zero during cutover by rejecting mutating API requests at service entry.

## Behavior

- Guard applies to middleware API paths: `/api/**`
- Safe methods are allowed: `GET`, `HEAD`, `OPTIONS`, `TRACE`
- Unsafe methods are blocked when guard is enabled: `POST`, `PUT`, `PATCH`, `DELETE`
- Blocked response:
  - status: `503`
  - body: `{"error":"middleware is in read-only mode","code":"middleware_read_only_guard",...}`
  - header: `X-Middleware-ReadOnly: true`

## Config

Environment variables:

- `MIDDLEWARE_DECOMMISSION_READ_ONLY`
  - `true`: enable write guard
  - `false`: disabled (default)
- `MIDDLEWARE_DECOMMISSION_READ_ONLY_ALLOW_PATHS`
  - comma-separated path prefixes to bypass guard
  - default: `/api/auth/`

## Rollout Suggestion

1. Enable on staging with:
   - `MIDDLEWARE_DECOMMISSION_READ_ONLY=true`
2. Verify:
   - any middleware write API returns `503`
   - read APIs still available
   - login/register path behavior as expected for allowlist
3. Enable on production after canary and incident window review.

## Local Verification

```bash
cd services/middleware
DJANGO_SETTINGS_MODULE=fipai_middleware.settings.development ../../.venv/bin/python -m pytest -q tests/test_read_only_guard.py
```
