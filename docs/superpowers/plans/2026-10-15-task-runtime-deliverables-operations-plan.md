# Task Runtime Deliverables Operations Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete the real task execution loop, expose independently queryable business deliverables, and replace misleading monitoring/configuration stubs with persisted or explicitly empty states.

**Architecture:** Keep the existing `TaskExecutionPort` and event callback as compatibility boundaries. Add a tenant-scoped BusinessDeliverable query resource and a tenant-scoped platform settings resource. Feed monitoring from task/run repositories and make unavailable metrics explicit instead of deterministic demo values.

**Tech Stack:** Spring Boot, Spring Data JPA, PostgreSQL migrations, React/Vite, Node test runner, Gradle.

---

## Chunk 1: Execution closure and business deliverable query

### Task 1: Lock execution and deliverable contracts with tests

**Files:**
- Modify: `console-backend/agenticorcha-console-web/src/test/.../TaskServiceReviewTest.java`
- Create/modify: task controller/service tests beside existing task tests

- [ ] Add a failing test for an accepted structured execution request carrying task run, tenant, goal, Agent and input context.
- [ ] Add a failing test for unavailable execution returning `EXECUTION_UNAVAILABLE` and failed run state.
- [ ] Add a failing repository/service test for paginated BusinessDeliverable filtering and tenant isolation.
- [ ] Run the focused Gradle tests and confirm the new assertions fail for the missing behavior.

### Task 2: Implement real execution result handling

**Files:**
- Modify: `console-backend/agenticorcha-console-web/src/main/java/.../tasks/service/ExistingAgentExecutionAdapter.java`
- Modify: `.../tasks/service/TaskService.java`
- Modify: `.../tasks/service/TaskReplyEventListener.java`
- Modify: related task DTOs/repositories/migrations only if required

- [ ] Preserve the existing service injection boundary and normalize accepted/rejected/exception outcomes.
- [ ] Ensure the created run remains traceable by `taskRunId`, tenant and Agent context.
- [ ] Ensure asynchronous reply events update run, steps and BusinessDeliverable idempotently.
- [ ] Run focused tests and then the existing task suite.

### Task 3: Add BusinessDeliverable query API

**Files:**
- Create/modify: `BusinessDeliverableRepository` and query DTOs
- Modify: `TaskController.java`, `TaskService.java`
- Modify: `frontend/src/services/taskCenterService.js`
- Modify: `frontend/src/pages/BusinessDeliverablesPage.jsx`

- [ ] Add `GET /api/v1/business-deliverables` with page, pageSize, type, status, taskId and keyword filters.
- [ ] Apply tenant filtering in the repository query and return page metadata.
- [ ] Switch the page to the new API while retaining legacy fallback only when the API is unavailable.
- [ ] Add frontend tests for query parameter construction and empty-state behavior.

## Chunk 2: Monitoring and configuration persistence

### Task 4: Replace monitoring placeholders with task facts

**Files:**
- Modify: `runtime/overview` service/controller and dashboard DTOs
- Modify: `runtime/runs` service if needed
- Modify: `frontend/src/services/insightsService.js`
- Modify: monitoring pages

- [ ] Derive running, queued, completed, failed and success metrics from task/run data.
- [ ] Return explicit unavailable/null fields for metrics without a real source.
- [ ] Remove fixed demo values from production fallback paths and label development fallback data.
- [ ] Add service tests for empty and populated tenant data.

### Task 5: Persist platform integration and notification settings

**Files:**
- Create migration for tenant-scoped platform settings.
- Create entity/repository/service/controller under `api/v1/platform`.
- Modify: `frontend/src/pages/PlatformSettingsPage.jsx`
- Modify/add: frontend service and tests.

- [ ] Add authenticated GET/PUT settings endpoints with tenant isolation.
- [ ] Store endpoint, enabled state and notification target without storing secrets in plain text.
- [ ] Make the page use the API first and use localStorage only as non-production offline fallback.
- [ ] Add backend and frontend tests for read/write and fallback behavior.

## Chunk 3: Integration cleanup and verification

### Task 6: Make runtime mode visible and retain safe compatibility

**Files:**
- Modify scheduler/gateway fallback DTOs and monitoring UI as needed.
- Modify legacy `frontend/src/services/apiService.js` only for paths touched by the new pages.

- [ ] Expose whether execution/scheduler/monitoring is real or fallback in internal health/status data.
- [ ] Avoid broad legacy deletion; remove or isolate only obsolete code that conflicts with the new paths.
- [ ] Confirm 07Account remains the owner of account, tenant, role and permission data.

### Task 7: Full verification

- [ ] Run focused backend tests.
- [ ] Run backend full tests with `-Dskip.docker.tests=true`.
- [ ] Run frontend tests and production build.
- [ ] Run `git diff --check` and inspect the final diff for tenant boundaries, fake success and accidental credential exposure.
- [ ] Commit implementation in coherent chunks and report any remaining external dependency blockers.
