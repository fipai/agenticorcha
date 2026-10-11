# AgenticOrcha Unified Console Shell Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 `02AgenticOrcha/frontend` 建立为唯一用户前端入口，统一任务中心、能力配置、执行监控和平台集成导航，并保留原有 Agent 构建能力。

**Architecture:** 使用现有用户前台的 React/Vite 壳作为唯一 Console，新增集中式导航配置和页面路由映射；任务、Agent、Skill、Resource 等已有页面继续复用，尚未迁移的 Console 能力先通过明确的占位页面暴露，不复制旧页面实现。账号认证继续通过 `07Account` 的统一入口。

**Tech Stack:** React 18, React Router 6, Vite, Tailwind CSS, Node test runner。

---

## Chunk 1: 导航配置和路由骨架

### Task 1: 建立可测试的统一菜单配置

**Files:**
- Create: `frontend/src/app/navigation.js`
- Create: `frontend/src/app/navigation.test.js`
- Modify: `frontend/package.json`

- [x] **Step 1: 写失败测试**：验证四个一级模块、任务中心默认入口、账号中心外链和旧的用户/租户管理不出现在业务菜单中。
- [x] **Step 2: 运行测试确认失败**：`node --test src/app/navigation.test.js`。
- [x] **Step 3: 实现导航配置**：定义菜单、路由、角色可见性和迁移说明元数据。
- [x] **Step 4: 运行测试确认通过**：`node --test src/app/navigation.test.js`。

### Task 2: 将统一菜单接入现有前端

**Files:**
- Modify: `frontend/src/App.jsx`
- Modify: `frontend/src/components/layout/Sidebar.jsx`
- Modify: `frontend/src/components/layout/Topbar.jsx`
- Modify: `frontend/src/components/layout/Layout.jsx`

- [x] **Step 1:** 用导航配置替换 Sidebar 内硬编码的平铺菜单。
- [x] **Step 2:** 将 `/tasks` 设为受保护首页，保留 `/chat` 作为任务创建/对话工作台。
- [x] **Step 3:** 为已有页面建立新旧路由兼容映射。
- [x] **Step 4:** 更新 Topbar 标题和通知入口。
- [x] **Step 5:** 运行构建并修复路由或样式错误。

## Chunk 2: 业务模块占位和边界

### Task 3: 增加未迁移模块的统一占位页

**Files:**
- Create: `frontend/src/pages/ModulePlaceholderPage.jsx`
- Modify: `frontend/src/App.jsx`

- [x] **Step 1:** 为触发调度、流程编排、模型通道、执行监控等新路由增加明确占位页。
- [x] **Step 2:** 占位页提供模块说明和下一步入口，不伪造业务数据。
- [x] **Step 3:** 将旧 Console 能力按目标模块映射，避免继续增加第二套页面。
- [x] **Step 4:** 运行构建验证所有菜单路径可访问。

## Chunk 3: 验证和迁移记录

### Task 4: 更新统一前端文档和验证结果

**Files:**
- Create: `frontend/README.md` or modify existing frontend documentation
- Modify: `docs/superpowers/plans/2026-10-11-unified-console-shell.md`

- [x] **Step 1:** 运行导航单元测试和前端生产构建。
- [x] **Step 2:** 记录仍依赖旧 Console 的能力。
- [x] **Step 3:** 不删除旧 `console-frontend`，形成下一阶段迁移清单。
- [ ] **Step 4:** 提交第一阶段变更。
