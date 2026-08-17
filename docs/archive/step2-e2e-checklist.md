# Step 2 E2E Checklist (Console -> Gateway -> Middleware)

> Archived migration checklist: preserved for historical reference only.

## Pre-conditions

1. Start services in monorepo:
   - `make up`
2. Gateway reachable at `http://localhost:8000`
3. Middleware reachable at `http://localhost:8001`
4. Console reachable at `http://localhost:5173`

## 1) Gateway Core Health

1. `GET /api/v1/health/` returns JSON with `gateway` and `middleware` status.
2. `GET /api/v1/channels/` returns `direct_llm/single_agent/multi_agent` entries.
3. `GET /api/v1/route/explain/?message=你好` returns decision payload.

## 2) Platform BFF Resources

1. `GET /api/v1/platform/dashboard/stats/` returns dashboard metrics.
2. `GET /api/v1/platform/agents/` returns list or paginated `results`.
3. `POST /api/v1/platform/agents/` creates agent.
4. `PUT /api/v1/platform/agents/{id}/` updates agent.
5. `DELETE /api/v1/platform/agents/{id}/` deletes agent.
6. `GET /api/v1/platform/workflows/` returns list or paginated `results`.
7. `POST /api/v1/platform/workflows/` creates workflow.
8. `PUT /api/v1/platform/workflows/{id}/` updates workflow.
9. `DELETE /api/v1/platform/workflows/{id}/` deletes workflow.
10. `GET /api/v1/platform/config/gateway/` returns gateway config.
11. `PUT /api/v1/platform/config/gateway/` updates gateway config.
12. `GET /api/v1/platform/config/channel/` returns channel config.
13. `PUT /api/v1/platform/config/channel/` updates channel config.

## 3) Auth via Gateway BFF

1. `POST /api/v1/platform/auth/register/` creates account.
2. `POST /api/v1/platform/auth/login/` returns user/token and session cookie (if set).
3. `GET /api/v1/platform/auth/userinfo/` returns current user profile with forwarded auth context.
4. `POST /api/v1/platform/auth/logout/` logs out.

## 4) Console UI Flows

1. Login page succeeds via `/platform/auth/login/`.
2. Dashboard page loads stats via `/platform/dashboard/stats/`.
3. Agents page list/add/delete works via `/platform/agents/*`.
4. Workflows page list/delete works via `/platform/workflows/*`.
5. Settings page can read/write gateway and channel config via `/platform/config/*`.
6. API Test page chat and route explain still works via `/api/v1/chat/` and `/api/v1/route/explain/`.

## 5) Negative Tests

1. Stop middleware, call `/api/v1/platform/agents/` -> expect 502 from gateway proxy.
2. Send invalid JSON to POST endpoints -> expect 4xx.
3. Missing auth on userinfo endpoint -> expect 401 from upstream and passthrough status.

## 6) Acceptance Criteria

1. Console has no direct call to middleware base URL.
2. All platform CRUD/data requests from console go through `/api/v1/platform/*`.
3. Gateway remains sole external API boundary for console.
