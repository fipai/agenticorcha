# AgenticOrcha Task Center MVP Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the first independently testable AgenticOrcha task-center slice: create a task, bind an existing agent, run it through the current execution capability, persist the run and business deliverable, and inspect the result in the console.

**Architecture:** Add a task control-plane bounded context to the Java console backend. Persist task definitions, runs, steps, deliverable specifications, and business deliverables in the console PostgreSQL schema. Use an execution-port interface with an adapter over the existing Agent/Gateway integration for P0; keep the worker boundary explicit so P1 can replace the synchronous adapter with an asynchronous worker without changing the task API. Add a task-first React console while preserving existing builder routes.

**Tech Stack:** Java 21, Spring Boot 3.5.9, Spring Data JPA, Flyway, PostgreSQL, JUnit 5, Spring MockMvc, React 18, React Router 6, Vite 5, Zustand, existing console API client.

**Spec:** `docs/superpowers/specs/2026-10-09-agentorcha-task-execution-platform-design.md`

---

## Scope and non-goals

This plan covers P0 only. It does not implement the P1 scheduler/Webhook worker, full Planner/Executor separation, SSE, multi-agent collaboration, drag-and-drop DAGs, or cross-product DataCognis/DecisionOps integrations. P0 must still model the extension points for those capabilities.

The existing dirty files in `console-frontend/src/* 2.*`, `frontend/pnpm-lock.yaml`, and `docs/CHANGELOG.md` are unrelated working-tree changes and must not be overwritten or included in commits for this plan.

## File map

### Backend files to create

- `console-backend/agenticorcha-console-web/src/main/resources/db/migration/V5__task_center_mvp.sql` — task-center tables, indexes, and constraints.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/TaskDefinition.java` — durable task definition entity.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/TaskRun.java` — one execution instance.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/TaskStepRun.java` — execution-step record.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/DeliverableSpec.java` — expected business deliverable contract.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/BusinessDeliverable.java` — actual business result and its delivery state.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/TaskType.java` — extensible task-type enum.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/TaskStatus.java` — definition and run status enums.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/domain/DeliverableType.java` — report/document/dataset/metric/application/API-result types.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/repo/TaskDefinitionRepository.java` — tenant-scoped definition queries.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/repo/TaskRunRepository.java` — tenant-scoped run queries.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/repo/TaskStepRunRepository.java` — ordered step queries.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/repo/BusinessDeliverableRepository.java` — deliverable queries.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/dto/CreateTaskRequest.java` — validated task creation request.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/dto/TaskDto.java` — list/detail response.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/dto/TaskRunDto.java` — run response.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/dto/BusinessDeliverableDto.java` — business-result response.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/service/TaskService.java` — task lifecycle, tenant checks, and run orchestration.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/service/TaskExecutionPort.java` — P0 execution boundary.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/service/ExistingAgentExecutionAdapter.java` — adapter over the current Agent/Gateway integration.
- `console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/TaskController.java` — task list/create/detail/run endpoints.

### Backend files to test

- `console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/service/TaskServiceTest.java`
- `console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskControllerWireMockTest.java`
- `console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskRepositoryTest.java`

### Frontend files to create or modify

- `console-frontend/src/pages/tasks/TaskDashboard.jsx` — task-first overview.
- `console-frontend/src/pages/tasks/TaskList.jsx` — filterable task list.
- `console-frontend/src/pages/tasks/TaskCreate.jsx` — MVP creation flow: goal, task type, agent, deliverable spec.
- `console-frontend/src/pages/tasks/TaskDetail.jsx` — task overview, runs, steps, and deliverables.
- `console-frontend/src/pages/tasks/taskTypes.js` — shared labels and status presentation.
- `console-frontend/src/services/taskApi.js` — task API functions using the existing `api` client.
- `console-frontend/src/App.jsx` — add task routes and make the task dashboard the authenticated default.
- `console-frontend/src/components/layout/Sidebar.jsx` — add Task Center while preserving builder/runtime/platform routes.

### Frontend files to test

- `console-frontend/src/pages/tasks/TaskCreate.test.jsx` — request payload and validation behavior.
- `console-frontend/src/pages/tasks/TaskDetail.test.jsx` — run and deliverable rendering.

---

## Chunk 1: Persist the task-center domain

### Task 1: Add the P0 database migration

**Files:**
- Create: `console-backend/agenticorcha-console-web/src/main/resources/db/migration/V5__task_center_mvp.sql`

- [ ] **Step 1: Write the migration contract test/checklist**

Document the required tables and constraints in `TaskRepositoryTest`: every table must include tenant scope, timestamps, and a primary key; `task_runs` must include an idempotency key; `business_deliverables` must include required/optional status fields.

- [ ] **Step 2: Add tables and indexes**

Create `task_definitions`, `task_runs`, `task_step_runs`, `deliverable_specs`, and `business_deliverables`. Use UUID primary keys, `tenant_id`, JSON-as-text fields to match existing console conventions, status/type text columns, and foreign keys within the task domain.

Add indexes for `(tenant_id, status)`, `(tenant_id, created_at desc)`, `(task_definition_id, created_at desc)`, and a unique `(tenant_id, idempotency_key)` on task runs.

- [ ] **Step 3: Run the migration validation**

Run: `cd console-backend && ./gradlew :agenticorcha-console-web:test --tests '*TaskRepositoryTest'`

Expected: the migration is discovered and the repository test passes with a PostgreSQL test container, or skips only when the project’s documented Docker-skip property is used.

- [ ] **Step 4: Commit**

```bash
git add console-backend/agenticorcha-console-web/src/main/resources/db/migration/V5__task_center_mvp.sql
git commit -m "feat: add task center persistence schema"
```

### Task 2: Implement domain entities and repositories

**Files:**
- Create the domain and repository files listed in the backend file map.
- Test: `console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskRepositoryTest.java`

- [ ] **Step 1: Write repository tests**

Cover tenant isolation, newest-first task runs, ordered step runs, and deliverable lookup by run. Assert that a tenant cannot retrieve another tenant’s task by ID.

- [ ] **Step 2: Run the repository tests and verify failure**

Run: `cd console-backend && ./gradlew :agenticorcha-console-web:test --tests '*TaskRepositoryTest'`

Expected: compilation/test failure because the task entities and repositories do not yet exist.

- [ ] **Step 3: Implement enums and entities**

Use JPA annotations consistent with `PlatformTenant`, `RuntimeLog`, and `ConsoleWorkflow`. Store flexible JSON payloads as text initially, but expose typed DTO fields at the API boundary. Keep `TaskDefinition` separate from `TaskRun`; never overwrite a run when a task is retried.

- [ ] **Step 4: Implement tenant-scoped repositories**

Use explicit tenant predicates in every lookup. Add methods for paged definitions, recent runs, run-by-task, ordered steps, and deliverables-by-run.

- [ ] **Step 5: Run the repository tests and verify success**

Run the same Gradle test command. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskRepositoryTest.java
git commit -m "feat: add task center domain model"
```

## Chunk 2: Add the task control-plane API

### Task 3: Implement task service and execution port

**Files:**
- Create: `.../tasks/service/TaskService.java`
- Create: `.../tasks/service/TaskExecutionPort.java`
- Create: `.../tasks/service/ExistingAgentExecutionAdapter.java`
- Test: `.../tasks/service/TaskServiceTest.java`

- [ ] **Step 1: Write service tests**

Cover creating a draft task, rejecting missing goal/agent/deliverable spec, tenant scoping, starting a run, persisting an ordered step, mapping an execution result to `BusinessDeliverable`, and recording a failed run without deleting its history.

- [ ] **Step 2: Run the service tests and verify failure**

Run: `cd console-backend && ./gradlew :agenticorcha-console-web:test --tests '*TaskServiceTest'`

Expected: FAIL because the service and execution port are absent.

- [ ] **Step 3: Define the execution port**

Define a Java interface that accepts a tenant-scoped task snapshot and returns a structured execution result containing steps, output references, status, error code, and user-facing error message. Do not expose HTTP or Gateway implementation details in the interface.

- [ ] **Step 4: Implement the P0 adapter**

Adapt the existing Agent/Gateway integration already used by the console. Keep the adapter synchronous for P0, but make the service call it through `TaskExecutionPort`; add a clearly named TODO/extension point for the P1 worker.

- [ ] **Step 5: Implement lifecycle rules**

Validate task type, agent ID, deliverable specs, and execution limits. Create a new `TaskRun` for every execution. Generate and persist an idempotency key. Map required deliverables to task success, optional failures to partial success, and execution errors to failed status.

- [ ] **Step 6: Run the service tests and verify success**

Run the same Gradle test command. Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks/service console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/service/TaskServiceTest.java
git commit -m "feat: add task execution service boundary"
```

### Task 4: Expose task APIs

**Files:**
- Create DTO files and `TaskController.java` from the backend file map.
- Test: `console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskControllerWireMockTest.java`

- [ ] **Step 1: Write MockMvc contract tests**

Cover:

```text
GET  /api/v1/tasks
POST /api/v1/tasks
GET  /api/v1/tasks/{id}
GET  /api/v1/tasks/{id}/runs
POST /api/v1/tasks/{id}/runs
GET  /api/v1/tasks/runs/{runId}
```

Assert authenticated tenant scoping, validation errors, pagination shape, task creation response, run response, and 404 for another tenant’s resource.

- [ ] **Step 2: Run the controller tests and verify failure**

Run: `cd console-backend && ./gradlew :agenticorcha-console-web:test --tests '*TaskControllerWireMockTest'`

Expected: FAIL because the controller and DTOs do not exist.

- [ ] **Step 3: Implement DTOs and validation**

Use records and Jakarta validation consistent with existing builder endpoints. Keep request fields explicit: name, goal, taskType, agentId, triggerType=`MANUAL` for P0, inputSpec, deliverableSpecs, and executionPolicy.

- [ ] **Step 4: Implement controller authorization**

Use the existing `UserPrincipal` and role annotations. Members may list/create/run tasks they can access; admin/owner controls task definition lifecycle. Always pass the principal tenant ID into the service.

- [ ] **Step 5: Run the controller tests and verify success**

Run the same Gradle test command. Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add console-backend/agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/api/v1/tasks console-backend/agenticorcha-console-web/src/test/java/com/fip/agenticorcha/console/api/v1/tasks/TaskControllerWireMockTest.java
git commit -m "feat: expose task center API"
```

## Chunk 3: Build the task-first console

### Task 5: Add task API client and route shell

**Files:**
- Create: `console-frontend/src/services/taskApi.js`
- Modify: `console-frontend/src/App.jsx`
- Modify: `console-frontend/src/components/layout/Sidebar.jsx`
- Create: `console-frontend/src/pages/tasks/taskTypes.js`

- [ ] **Step 1: Add route and navigation tests/checks**

Verify the authenticated root redirects to `/tasks`, existing `/builder/*`, `/runtime/*`, and `/platform/*` routes remain reachable, and the task navigation label is visible.

- [ ] **Step 2: Implement the task API client**

Use the existing `api` client and preserve its `/admin` production base and cookie behavior. Add list, get, create, listRuns, getRun, and startRun functions. Normalize paged responses in the client rather than in every page.

- [ ] **Step 3: Add task routes and navigation**

Add `/tasks`, `/tasks/new`, `/tasks/:id`, and `/tasks/:id/runs/:runId`. Make `/` redirect to `/tasks`. Do not delete or rename the existing builder routes.

- [ ] **Step 4: Commit**

```bash
git add console-frontend/src/services/taskApi.js console-frontend/src/App.jsx console-frontend/src/components/layout/Sidebar.jsx console-frontend/src/pages/tasks/taskTypes.js
git commit -m "feat: add task center console routes"
```

### Task 6: Implement task dashboard, list, and creation

**Files:**
- Create: `console-frontend/src/pages/tasks/TaskDashboard.jsx`
- Create: `console-frontend/src/pages/tasks/TaskList.jsx`
- Create: `console-frontend/src/pages/tasks/TaskCreate.jsx`
- Test: `console-frontend/src/pages/tasks/TaskCreate.test.jsx`

- [ ] **Step 1: Write the creation-page test**

Cover required goal/name validation, agent selection, deliverable type selection, and a POST payload with `triggerType: MANUAL`. Mock `taskApi` and assert successful navigation to the new task detail page.

- [ ] **Step 2: Run the frontend test and verify failure**

Run: `cd console-frontend && npm test -- --run src/pages/tasks/TaskCreate.test.jsx`

Expected: the repository currently has no test script; first add the minimal Vitest/testing setup only if the existing frontend does not already provide one. If the project deliberately remains test-light, preserve the test contract as a browser smoke test in Task 7 instead of adding an unrelated test framework.

- [ ] **Step 3: Implement the creation flow**

Provide goal, name, task type, existing-agent selection, optional natural-language description, and at least one `DeliverableSpec`. Keep the preview/submit boundary explicit even though P0 only supports manual trigger.

- [ ] **Step 4: Implement dashboard and list**

Show counts by task/run status, recent runs, failed runs, and recent business deliverables. Add search and status filtering using server data; do not fabricate metrics in the UI.

- [ ] **Step 5: Run the chosen frontend verification**

Run: `cd console-frontend && npm run build`

Expected: Vite build succeeds. If tests were added, run their exact command as well.

- [ ] **Step 6: Commit**

```bash
git add console-frontend/src/pages/tasks console-frontend/src/services/taskApi.js
git commit -m "feat: add task center dashboard and creation flow"
```

### Task 7: Implement task detail, run timeline, and deliverables

**Files:**
- Create: `console-frontend/src/pages/tasks/TaskDetail.jsx`
- Test: `console-frontend/src/pages/tasks/TaskDetail.test.jsx` or the repository’s browser smoke-test location if no unit-test runner is added.

- [ ] **Step 1: Write the detail-page test/checklist**

Cover task goal/type/agent display, run status, ordered step rendering, failed-run explanation, and multiple deliverables of different types. Assert that an Artifact is rendered as a representation of a BusinessDeliverable, not as the business result itself.

- [ ] **Step 2: Implement task overview**

Render task definition, trigger type, bound agent, current status, and run actions. P0 actions are run now, retry failed run, and stop an active run only if the backend supports the transition.

- [ ] **Step 3: Implement execution timeline**

Render plan/step status, timestamps, duration, tool/agent labels, user-readable errors, and a technical-log disclosure section.

- [ ] **Step 4: Implement business-deliverable cards**

Render report/document/dataset/metric/application/API-result types through a typed presentation map. Show quality status, delivery status, version, and artifact preview/download link when one exists.

- [ ] **Step 5: Run frontend build and smoke verification**

Run: `cd console-frontend && npm run build`

Expected: PASS with no route or import errors.

- [ ] **Step 6: Commit**

```bash
git add console-frontend/src/pages/tasks/TaskDetail.jsx
git add console-frontend/src/pages/tasks/TaskDetail.test.jsx
git commit -m "feat: show task runs and business deliverables"
```

## Chunk 4: End-to-end P0 verification

### Task 8: Add the P0 smoke path and documentation

**Files:**
- Modify: `e2e/README.md` or the existing console E2E entrypoint discovered before implementation.
- Create/modify: the existing Playwright smoke test location only after confirming its current conventions.
- Do not modify: `docs/CHANGELOG.md` in this plan; the existing working-tree change must remain untouched.

- [ ] **Step 1: Define the smoke scenario**

Use the mock/test backend or a local dev profile to run: create task → bind agent → start run → receive completed run → inspect one report and one non-file deliverable representation.

- [ ] **Step 2: Run backend tests**

Run: `cd console-backend && ./gradlew :agenticorcha-console-web:test`

Expected: all existing tests and new task tests pass. Use the documented `-Pskip.docker.tests=true` only when Docker is unavailable, and report what was skipped.

- [ ] **Step 3: Run frontend build**

Run: `cd console-frontend && npm run build`

Expected: PASS.

- [ ] **Step 4: Run the browser smoke test**

Run the repository’s existing E2E command from `e2e/README.md` after inspecting its required services and environment variables.

Expected: the task flow reaches a completed task and displays its BusinessDeliverable.

- [ ] **Step 5: Verify dirty-file boundaries**

Run: `git status --short` and confirm no unrelated `* 2.*`, `frontend/pnpm-lock.yaml`, or pre-existing `docs/CHANGELOG.md` changes were staged.

- [ ] **Step 6: Commit only the new verification changes**

```bash
git add e2e
git commit -m "test: verify task center MVP flow"
```

## Handoff to the next plan

After this plan passes, create a separate P1 plan for:

1. asynchronous `Execution Worker` implementation,
2. scheduled/Webhook/event triggers,
3. idempotency and recovery,
4. SSE progress events,
5. object-storage delivery and notification channels.

Do not start P1 in the same implementation batch as this plan.
