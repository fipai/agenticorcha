# Workflow Builder Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将已有工作流 API 接入统一任务中心，提供流程列表、节点编排、节点配置、保存和基础校验。

**Architecture:** 前端新增独立 `WorkflowBuilderPage` 和 `workflowService`，使用现有 `request` 鉴权请求；编辑器使用本地 React state 表示节点和连线，保存时转换为后端 `WorkflowDto`。接口不可用时展示本地示例流程，避免本地登录环境无法查看页面。

**Tech Stack:** React 18, React Router, Vite, Tailwind CSS, Java Spring Boot workflow API.

---

## Chunk 1: 服务与路由

### Task 1: Add workflow service and route

**Files:**
- Create: `frontend/src/services/workflowService.js`
- Create: `frontend/src/pages/WorkflowBuilderPage.jsx`
- Modify: `frontend/src/App.jsx`

- [ ] Add list/get/create/update helpers matching `/api/v1/workflows`.
- [ ] Replace the existing workflow placeholder route with the builder page.
- [ ] Add local fallback workflow data for demo viewing only; never report a fallback save as successful.
- [ ] Commit: `feat(frontend): add workflow builder entry`

## Chunk 2: Builder interaction

### Task 2: Implement workflow canvas and node editor

**Files:**
- Modify: `frontend/src/pages/WorkflowBuilderPage.jsx`

- [ ] Render a three-column layout: node palette, canvas, configuration panel.
- [ ] Support adding supported node types, selecting nodes, editing name/config, and removing nodes.
- [ ] Render sequential edges for the current MVP and expose the resulting node/edge definition.
- [ ] Add name editing, draft save, API save, and validation feedback.
- [ ] Commit: `feat(frontend): implement workflow builder`

## Chunk 3: Verification

### Task 3: Verify the unified console

**Files:**
- Test: `frontend/src/app/navigation.test.js`

- [ ] Assert `/tasks/workflows` remains under task center navigation.
- [ ] Run `npm test` from `frontend`.
- [ ] Run `npm run build` from `frontend`.
- [ ] Run `git diff --check`.
- [ ] Run the focused Java workflow tests if present, otherwise run the existing task-center test target.

