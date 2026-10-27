# Task Detail Deliverable Actions Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add safe open/download actions for business deliverables shown on the task detail page.

**Architecture:** Keep the existing task detail data flow and render actions from the deliverable resource URI already returned by the control plane. Use a small local URI normalizer for current and legacy field names; never infer a URL from an artifact ID.

**Tech Stack:** React, React Router, Vite, Node test runner.

---

## Chunk 1: Task detail delivery actions

**Files:**
- Modify: `frontend/src/pages/TaskDetailPage.jsx`
- Test: `frontend/src/app/navigation.test.js` (run existing regression suite; no new route behavior required)

- [ ] **Step 1: Add resource URI normalization in the task detail component**

  Read `resourceUri`, `resource_uri`, `url`, and `fileUrl` in that order so control-plane and legacy deliverables use the same rendering path.

- [ ] **Step 2: Render safe actions for each deliverable**

  Render an external “打开” link and a `download` link only when a URI exists. Render a neutral “生成物地址待回写” state when only `artifactId` or no URI is available. Keep the existing task detail link and status text.

- [ ] **Step 3: Run verification**

  Run from `frontend`:

  ```bash
  npm test
  npm run build
  git diff --check
  ```

  Expected: 3 tests pass, Vite build succeeds, and no whitespace errors are reported.

- [ ] **Step 4: Commit**

  ```bash
  git add frontend/src/pages/TaskDetailPage.jsx
  git commit -m "feat(frontend): expose task deliverable actions"
  ```
