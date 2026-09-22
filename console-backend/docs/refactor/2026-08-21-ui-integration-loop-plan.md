# Agenticorcha Console 新设计整合 + 后台裁剪（Loop Engineering）执行方案

更新时间：2026-08-21

## 1. 输入与目标

### 1.1 输入
- 新设计原型：`/Users/admin/Downloads/deepseek_html_20260821_c00379.html`
- 现有后端：`agenticorcha-console-service-develop`（`:core` + `:common`）

### 1.2 目标
1. 将原型（Topbar + Sidebar + 27 页面信息架构）整合到 `Agenticorcha Console` 仓库。
2. 后台同步做能力裁剪，改为“UI 驱动的最小可用能力集”。
3. 采用 Loop Engineering 短循环推进，不做长周期瀑布排期。

---

## 2. 原型结构拆解（来自 HTML）

### 2.1 顶层域（4 个）
- `dashboard`（业务总览）
- `builder`（智能体构建）
- `runtime`（执行监控）
- `platform`（平台管理）

### 2.2 菜单页面（27 个）
- dashboard: `dashboard-overview`, `dashboard-token`, `dashboard-analytics`
- builder: `builder-agents`, `builder-agent-create`, `builder-channels`, `builder-models`, `builder-skills`, `builder-tools`, `builder-mcp`, `builder-datasets`, `builder-knowledge`, `builder-components`, `builder-triggers`, `builder-workflows`, `builder-scheduler`
- runtime: `runtime-overview`, `runtime-logs`, `runtime-gateway`, `runtime-memory`, `runtime-optimize`, `runtime-versions`
- platform: `platform-users`, `platform-tenants`, `platform-permissions`, `platform-audit`, `platform-export`

---

## 3. 后端能力映射（当前可用基础）

> 说明：以下是“可直接映射”而非最终接口设计，最终以 BFF 契约为准。

### 3.1 builder 相关
- 智能体/模型通道：
  - `core/src/main/java/com/nxin/chatbot/bot/controller/BotChannelController.java`
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseAgentController.java`
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseModelController.java`
- 技能/工具/MCP：
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseSkillController.java`
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseToolController.java`
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseMcpController.java`
  - `core/src/main/java/com/nxin/chatbot/mcp/controller/McpServerManageController.java`
- 知识库/数据集：
  - `core/src/main/java/com/nxin/chatbot/enterprise/controller/EnterpriseKnowledgeController.java`
  - `core/src/main/java/com/nxin/chatbot/digital/controller/KnowledgeManageController.java`

### 3.2 runtime 相关
- 会话与消息：
  - `core/src/main/java/com/nxin/chatbot/conversation/controller/ChatMessageChatChannelController.java`
  - `core/src/main/java/com/nxin/chatbot/conversation/controller/PortalChatMessageChatChannelController.java`
- 调度与任务：
  - `core/src/main/java/com/nxin/chatbot/schedule/controller/ScheduleTaskController.java`
  - `core/src/main/java/com/nxin/chatbot/schedule/controller/ScheduleTaskRecordController.java`

### 3.3 platform 相关
- 用户/菜单/字典/平台信息：
  - `core/src/main/java/com/nxin/chatbot/user/controller/controller/UserManageController.java`
  - `core/src/main/java/com/nxin/chatbot/system/controller/SysMenuController.java`
  - `core/src/main/java/com/nxin/chatbot/system/controller/SysDictTypeController.java`
  - `core/src/main/java/com/nxin/chatbot/system/controller/PlatformInfoController.java`
- 审计与导出：现阶段无统一审计聚合 API，建议经 BFF 组装。

---

## 4. 整合策略（先 UI 壳，后页面真数据）

### 4.1 UI 整合方式
1. 把 HTML 的 `topbar/sidebar/main-content` 拆成布局组件。
2. `menuConfig` 抽成前端路由元数据（`route.meta.menu`）。
3. `renderPage` 的静态模板拆成页面组件，先做 5 个页面真数据接入，其余占位。
4. 去 CDN 依赖（Tailwind/FontAwesome 改为本地工程依赖）。

### 4.2 后台裁剪方式
1. 先加 BFF，前端只连 BFF。
2. 以新 UI 实际调用为准统计接口频次。
3. 重复接口：合并 + 兼容层 + deprecated 标记。
4. 低频接口：灰度关闭后再下线。

---

## 5. Loop Engineering（6 个 Loop，5~8 天）

## Loop 0（0.5 天）
- 产物：菜单-页面-API 映射表、目录边界、契约 V1。
- 闸门：冻结后不得新增页面范围。

## Loop 1（0.5~1 天）
- UI 壳组件化（Topbar/Sidebar/路由）
- BFF 骨架（错误处理/鉴权透传）
- 闸门：可切页 + 1 条真实接口打通。

## Loop 2（0.5~1 天）
- 真数据接入页面：`dashboard-overview`、`builder-agents`
- 后端首批重复接口合并（仅这两域）
- 闸门：页面脱离假数据。

## Loop 3（0.5~1 天）
- 真数据接入：`builder-channels`、`runtime-overview`
- runtime 指标与日志聚合
- 闸门：运行监控页可用。

## Loop 4（0.5~1 天）
- 真数据接入：`platform-users`
- 后端低频接口裁剪第一批（带回滚开关）
- 闸门：管理高频链路可用。

## Loop 5（0.5 天）
- 灰度：10% -> 30% -> 100%
- 下线无调用旧接口 + 复盘
- 闸门：P0=0，指标不劣化。

---

## 6. Subagent 并行编排（本次建议 6 个）

- SA-UI-SHELL：UI 壳与路由元数据
- SA-UI-PAGES：5 个优先页面真数据化
- SA-BFF：四域聚合接口
- SA-BE-TRIM：接口合并/弃用/下线
- SA-CONTRACT：错误码与 OpenAPI
- SA-QA-OBS：冒烟、灰度、指标

### 合并顺序
`Contract -> BFF -> UI -> QA/OBS -> Release`

---

## 7. 本轮“立即开工”的 5 个任务（今日可执行）

1. 提取原型菜单为路由元数据（UI 壳）
2. 产出 27 页面与后端资源的映射表（BFF 设计输入）
3. 定义 5 个优先页面的 BFF 契约草案
4. 标记后端重复接口候选（仅优先页面相关）
5. 建立灰度与回滚开关命名规范

