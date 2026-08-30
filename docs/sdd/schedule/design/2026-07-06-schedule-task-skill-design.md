# 定时任务标准技能（nxin-schedule-task）设计方案 v2

> **版本**：2026-07-06 v2.0  
> **状态**：设计稿（待评审 → 落地 ClawAgent + function_detail 绑定）  
> **目标通道**：猪小慧 2.0 深度思考（`Zxh2Channel`，`RoleType.ZXH2`）  
> **技能形态**：标准技能包 `SKILL.md` + `scripts/schedule.sh` + `scripts/config.json`  
> **前置 v1**：`ClawAgent/src/main/resources/skills/nxin-schedule-task/`（ClawAgent Flyway V44 已入库）

---

## 1. 背景与目标

### 1.1 业务诉求

用户在 **深度思考通道** 中用自然语言描述定时需求，例如：

- 「每天早上 9 点帮我生成工作日报」
- 「这周五下午 3 点半提醒我做周报」
- 「暂停我的日报定时任务」
- 「我创建了哪些定时任务？」

Agent 应识别意图 → 补齐参数 → 调用脚本 → 用中文反馈结果（含 `taskDefId`）。

### 1.2 v1 缺口（相对标准技能模板）

| 维度 | v1 现状 | v2 目标 |
|------|---------|---------|
| 章节结构 | 自由 Markdown，缺固定章节 | 对齐 [标准技能模板 v1](../../digital/function/2026-07-01-标准技能创建稳定性与参数规范优化方案.md) §3.1 |
| 参数规格 | 仅在 SKILL.md 表格 | 增加 `scripts/config.json` 机器可读 schema |
| 语义→Cron | 无 | 新增「时间语义映射」专节 + config 枚举 |
| 调用流程 | 直接调脚本 | 四步：解析 → 确认 → 脚本 → 回复 |
| 回复模式 | 简短「回复要求」 | 独立「回复模式」强制段落 |
| 错误处理 | 一行提示 | 分场景话术（缺参/Cookie/权限/cron 非法） |
| 与执行链路 | 未说明 | 明确 `skillId` / `msgInput` / `Zxh2Channel` 快照关系 |

### 1.3 非目标

- 不在脚本内做 NLU（语义解析由 **模型** 完成，脚本只做 HTTP 与 JSON 组装）。
- 不改造 `schedule` 模块后端 API（复用现有门户/管理端接口）。
- 不在本期实现 Agent 专用 `feedback_id` 创建路径（仍走门户 `POST /api/portal/v1/schedule/task/create`）。

---

## 2. 架构与运行时链路

```mermaid
sequenceDiagram
    participant U as 用户
    participant Z as Zxh2Channel
    participant A as 深度思考 Agent
    participant S as schedule.sh
    participant API as agenticorcha-console-service schedule

    U->>Z: 自然语言「每天9点发日报」
    Z->>A: general skills 含 nxin-schedule-task meta + process_desc
    A->>A: 对照 config.json 解析 action/时间/任务名
    A->>U: 先反馈「正在创建定时任务…」
    A->>S: skill_script_run(argv[0]=JSON)
    S->>API: POST /api/portal/v1/schedule/task/create
    API-->>S: {code:0, data: taskDefId}
    S-->>A: SysResult JSON
    A->>U: 中文说明 taskDefId、周期、执行人

    Note over API,Z: 到点执行 AgentTaskHandler
    API->>Z: webhookChatChannel(WebhookVo)
    Z->>A: 按 skillId 路由通道（须配置 channel_id）
```

### 2.1 与 Zxh2Channel 的关系

| 阶段 | 组件 | 说明 |
|------|------|------|
| **创建** | `nxin-schedule-task` 技能 | 通过 `skill_script_run` 调门户 API；`groupId/enterpriseId/userId` 由 Run 工作区注入，**禁止**模型读 `req.json` |
| **执行** | `AgentTaskHandler` → `LLMChannelFactory` → `Zxh2Channel` | 任务定义上的 `skillId`（function_detail.code）决定执行技能；`ScheduleSkillMsgInputSupport` 写 `atSkillId` 或 `functionCode` |
| **通道选路** | 技能 `function_detail.channel_id` | 定时任务 **仅用技能 channel_id**，无则报错，**不回退**数字人默认通道（见 [LLM 通道路由设计](../../llm/design/2026-06-12-llm-channel-routing-design.md)） |

### 2.2 技能部署位置

| 环境 | 路径 / 机制 |
|------|-------------|
| ClawAgent 租户技能 | `ClawAgent/src/main/resources/skills/nxin-schedule-task/` + Flyway 迁移 |
| chatbot 数字人 general skill | `function_detail` 登记 + 订阅/权限；`Zxh2Channel#resolveGeneralSkillsFunctionIds` 下发 meta |
| 标准包导入（可选） | `POST /api/manage/v1/function/detail/standard/saveAndUpdate`，`version_type=2` |

**推荐**：平台内置技能 `nxin-schedule-task` 作为 **general skill** 预置给猪小慧 2.0 数字人，无需用户手动创建。

---

## 3. 标准包结构

```text
nxin-schedule-task/
├── SKILL.md                 # 人机可读：流程、触发语、语义映射、错误话术
├── scripts/
│   ├── schedule.sh          # 唯一入口（已实现 create/list/pause/…）
│   └── config.json          # 机器可读参数 schema（v2 新增）
└── (无 requirements.txt — 纯 bash + curl + jq)
```

### 3.1 Frontmatter（SKILL.md）

```yaml
---
name: nxin-schedule-task
description: 通过自然语言创建与管理 chatbot 定时任务（周期/单次、多执行人、绑定业务技能）
metadata:
  openclaw:
    emoji: "⏰"
    requires:
      bins: ["curl", "jq"]
    invocation:
      userInvocable: true
      disableModelInvocation: false
templateVersion: "1"
---
```

### 3.2 config.json schema（v2 新增）

```json
{
  "templateVersion": "1",
  "skillId": "nxin-schedule-task",
  "parameters": [
    {
      "name": "action",
      "type": "enum",
      "required": true,
      "enum": ["create", "list_my", "list_created", "pause", "resume", "delete", "trigger_now", "update"],
      "description": "操作类型"
    },
    {
      "name": "taskName",
      "type": "string",
      "requiredWhen": { "action": "create" },
      "description": "任务名称，2-50 字，建议含业务含义"
    },
    {
      "name": "scheduleKind",
      "type": "enum",
      "requiredWhen": { "action": "create" },
      "enum": ["cron", "once"],
      "description": "周期任务用 cron；单次任务用 once"
    },
    {
      "name": "cronExpr",
      "type": "cron",
      "requiredWhen": { "scheduleKind": "cron" },
      "description": "Spring 6 段 Cron，时区 Asia/Shanghai"
    },
    {
      "name": "onceTriggerTime",
      "type": "datetime",
      "format": "yyyy-MM-dd HH:mm:ss",
      "requiredWhen": { "scheduleKind": "once" },
      "description": "单次触发时间，必须晚于当前时间"
    },
    {
      "name": "msgInput",
      "type": "object",
      "requiredWhen": { "action": "create" },
      "description": "执行时传给 Zxh2Channel 的用户问题；至少含 query"
    },
    {
      "name": "skillId",
      "type": "string",
      "required": false,
      "description": "到点执行的业务技能 code（function_detail.code）；纯数字人对话可不传"
    },
    {
      "name": "digitalHumanCode",
      "type": "string",
      "required": false,
      "description": "数字人编码；缺省取环境 CHATBOT_SCHEDULE_DIGITAL_HUMAN_CODE"
    },
    {
      "name": "taskDefId",
      "type": "integer",
      "requiredWhen": { "action": ["pause", "resume", "delete", "trigger_now", "update"] },
      "description": "任务定义 ID，来自创建接口或列表"
    },
    {
      "name": "executorUserIds",
      "type": "integer[]",
      "required": false,
      "description": "多执行人；缺省为当前 userId"
    },
    {
      "name": "executorRouteStrategy",
      "type": "enum",
      "enum": ["ALL", "ROUND_ROBIN", "RANDOM"],
      "required": false
    },
    {
      "name": "factoryId",
      "type": "string",
      "required": false,
      "description": "场 ID，与 systems 配合写入 payload"
    },
    {
      "name": "systems",
      "type": "integer",
      "enum": [1, 2, 3, 7, 8],
      "required": false,
      "description": "1=猪 2=鸡 3=羊 7=兔 8=鸭"
    }
  ],
  "semanticHints": {
    "timezone": "Asia/Shanghai",
    "cronExamples": [
      { "nl": "每天早上9点", "cronExpr": "0 0 9 * * ?" },
      { "nl": "每个工作日早上8点", "cronExpr": "0 0 8 ? * MON-FRI" },
      { "nl": "每周五下午3点半", "cronExpr": "0 30 15 ? * FRI" },
      { "nl": "每月1号零点", "cronExpr": "0 0 0 1 * ?" }
    ]
  }
}
```

---

## 4. 语义识别与参数抽取（模型侧）

### 4.1 意图 → action 映射

| 用户说法（示例） | action | 备注 |
|------------------|--------|------|
| 创建/设置/添加定时、每天几点、周期提醒 | `create` | 需解析时间 |
| 我有哪些定时任务、我的任务列表 | `list_my` | 需 Cookie |
| 我创建的任务 | `list_created` | 需 Cookie |
| 暂停/停止任务 | `pause` | 需 taskDefId |
| 恢复/启用 | `resume` | 需 taskDefId |
| 删除/取消任务 | `delete` | 需 taskDefId |
| 立即执行一次、现在就跑 | `trigger_now` | 需 taskDefId |
| 改成10点、修改周期 | `update` | 需 taskDefId + 变更字段 |

### 4.2 时间语义 → cronExpr / onceTriggerTime

**规则（MUST）**：

1. 时区固定 **Asia/Shanghai**，与 `ScheduleCronPlanner` 一致。
2. Cron 使用 **Spring 6 段**：`秒 分 时 日 月 周`；「日」与「周」其一用 `?`。
3. 含「每周X」「工作日」→ `scheduleKind=cron`。
4. 含「今天/明天/这周五/某月某日 X 点」且**非重复**→ `scheduleKind=once`，算出 `onceTriggerTime`。
5. 用户只说「9点」未说一次或每天 → **必须先追问**「每天 9 点还是仅一次？」。
6. 解析结果必须在回复中 **复述**（如「已理解为每个工作日 8:00」），用户确认后再调脚本。

**常用映射表**（写入 SKILL.md，模型只读此表，禁止臆造 cron）：

| 自然语言 | cronExpr |
|----------|----------|
| 每分钟 | `0 * * * * ?` |
| 每小时整点 | `0 0 * * * ?` |
| 每天 HH:mm | `0 mm HH * * ?` |
| 工作日 HH:mm | `0 mm HH ? * MON-FRI` |
| 每周一 HH:mm | `0 mm HH ? * MON` |
| 每周五 HH:mm | `0 mm HH ? * FRI` |
| 每月 d 日 HH:mm | `0 mm HH d * ?` |

### 4.3 业务内容 → msgInput / skillId

| 用户意图 | msgInput.query 示例 | skillId |
|----------|---------------------|---------|
| 生成日报 | 「请生成今日工作日报」 | 绑定日报技能 code（若已知） |
| 巡检提醒 | 「今日猪场巡检提醒」 | 可选 |
| 仅定时唤起对话 | 「执行定时任务：{taskName}」 | 不传 |

若用户 @ 某技能或上下文已解析 `atSkillId`，创建时应把对应 **function_detail.code** 写入 `skillId`，并在 `msgInput` 中保留 `query`。

### 4.4 缺参追问清单

| 缺失 | 追问话术 |
|------|----------|
| 时间不明确 | 「请说明具体时间，例如每天 9 点或 6 月 20 日 15:30」 |
| 一次 vs 重复 | 「这是一次性提醒，还是每天/每周重复？」 |
| 任务名 | 「请给这个定时任务起个名字（如：每日日报）」 |
| 管理操作无 ID | 先 `list_my` 或 `list_created`，让用户选择 `taskDefId` |
| 列表/暂停无 Cookie | 提示需在已登录门户环境操作 |

---

## 5. 调用流程（四步主流程）

| 步骤 | 名称 | 执行者 | 输出 |
|------|------|--------|------|
| 1 | 意图与参数解析 | 模型（对照 config.json + 语义映射表） | 完整 argv JSON 或追问 |
| 2 | 用户确认（SHOULD） | 模型 | 复述任务名、时间、cron 中文含义、执行技能 |
| 3 | 调用脚本 | `skill_script_run` → `schedule.sh` | `SysResult` JSON |
| 4 | 自然语言总结 | 模型 | 成功：taskDefId + 周期；失败：转述 msg |

**禁止**：模型直接 `curl` schedule API；禁止编造 `taskDefId`。

---

## 6. API 与脚本契约（不变）

与 v1 一致，详见 [定时任务接口文档](../api/2026-04-27-定时任务接口文档.md)。

| action | HTTP | 鉴权 |
|--------|------|------|
| `create` | `POST /api/portal/v1/schedule/task/create` | 无 CAS；executor 默认当前 userId |
| 其他 | `POST /api/manage/v1/schedule/task/*` | CAS Cookie |

脚本入口：

```text
skill_script_run(
  skill="nxin-schedule-task",
  relPath="scripts/schedule.sh",
  argv=['{"action":"create", ...}']
)
```

`payloadJson` 由脚本合并 `groupId`、`enterpriseId`、`msgInput`、`messages.title`。

---

## 7. 错误处理规约

| 场景 | code/msg 特征 | 对用户话术 |
|------|---------------|------------|
| 缺 groupId/enterpriseId | 脚本本地校验 | 「当前会话缺少组织上下文，请刷新后重试」 |
| 缺 Cookie（list/pause 等） | 脚本本地校验 | 「查询/管理任务需登录门户；请在已登录环境操作」 |
| cron 非法 | 服务端校验失败 | 转述服务端 msg，建议核对 6 段格式 |
| 技能不存在 | skillId 校验 | 「绑定的技能无效，请重新选择技能」 |
| 技能无 channel_id | 执行阶段失败 | 「该技能未配置执行通道，请在管理端为技能指定通道」 |
| HTTP 非 200 | 脚本包装 | 转述 HTTP 状态与摘要 |

---

## 8. 落地清单

| # | 项 | 负责 | 状态 |
|---|-----|------|------|
| 1 | 更新 `ClawAgent/.../nxin-schedule-task/SKILL.md` 为 v2 正文 | 后端/Agent | 待做 |
| 2 | 新增 `scripts/config.json` | 后端/Agent | 待做 |
| 3 | `python scripts/gen-nxin-schedule-task-migration.py 45 update` | DBA/Agent | 待做 |
| 4 | 猪小慧 2.0 数字人 general skill 白名单含 `nxin-schedule-task` | 运营配置 | 待确认 |
| 5 | 绑定执行的业务技能须配置 `channel_id=ZXH2` | 运营 | 待确认 |
| 6 | `SkillPackageValidator` 校验 config.json 与 SKILL 参数表一致 | core | 可选 P2 |
| 7 | 集成测试：语义创建 → 列表 → 暂停 | QA | 待做 |

---

## 9. 附录：SKILL.md v2 全文

以下为可直接替换 `ClawAgent/src/main/resources/skills/nxin-schedule-task/SKILL.md` 的正文（frontmatter 见 §3.1）。

---

# 农信定时任务

通过自然语言创建、查询、暂停/恢复、删除与立即执行 agenticorcha-console-service 定时任务；支持周期（Cron）与单次触发、多执行人、绑定业务技能后在到点走 **猪小慧 2.0（Zxh2Channel）** 执行。

## 功能描述

将用户的「每天几点做什么」「这周五提醒我做某事」等说法转为标准定时任务；管理已有任务的启停与列表查询。

## 触发条件

当用户表达以下意图时触发（含同义表述）：

- 「创建定时任务」「设置提醒」「每天/每周 X 点…」
- 「周期推送」「定时生成日报/周报」
- 「我的定时任务」「任务列表」「我创建的任务」
- 「暂停/恢复/删除定时任务」
- 「立即执行一次」「现在就跑这个任务」
- 关键词：定时任务、cron、任务中心、周期提醒、定时推送

## 业务环境

- `groupId` / `userId`（或 `boId`）/ `enterpriseId` 已由服务端写入 Run 工作区 `requests/req.json` 及 `CLAWAGENT_BIZ_*`。
- **禁止**用 `skill_read` 读取 `req.json`；**禁止**在 argv 或用户可见回复中写入 groupId/enterpriseId。
- 管理端操作（列表/暂停/删除等）需要 CAS Cookie：`CHATBOT_SCHEDULE_COOKIE` 或 `req.json.cookie` / `manageCookie`。

## 数据源

| 动作 | 基址 + 路径 | 鉴权 |
|------|-------------|------|
| 创建 | `{CHATBOT_API_BASE}/api/portal/v1/schedule/task/create` | 无 CAS；执行人默认当前 userId |
| 列表/暂停/恢复/删除/立即执行/更新 | `{CHATBOT_API_BASE}/api/manage/v1/schedule/task/*` | 需 Cookie |

- 基址默认 `https://chatbot.nxin.com`（环境变量 `CHATBOT_API_BASE`）。
- 数字人编码：`CHATBOT_SCHEDULE_DIGITAL_HUMAN_CODE` 或 argv `digitalHumanCode`。

## 参数规格

机器可读定义见 **`scripts/config.json`**（`templateVersion: 1`）。模型组 argv[0] 时必须与此一致。

| 字段 | 类型 | 必填条件 | 说明 |
|------|------|----------|------|
| action | enum | 总是 | create / list_my / list_created / pause / resume / delete / trigger_now / update |
| taskName | string | create | 任务名称 |
| scheduleKind | enum | create | cron 或 once |
| cronExpr | cron | scheduleKind=cron | Spring 6 段，上海时区 |
| onceTriggerTime | datetime | scheduleKind=once | `yyyy-MM-dd HH:mm:ss` |
| msgInput | object | create | 至少含 `query`；到点传入 Zxh2Channel |
| skillId | string | 否 | 到点执行的业务技能 code |
| digitalHumanCode | string | 否 | 数字人编码 |
| taskDefId | long | pause/resume/delete/trigger_now/update | 任务 ID |
| executorUserIds | long[] | 否 | 多执行人 |
| executorRouteStrategy | enum | 否 | ALL / ROUND_ROBIN / RANDOM |
| factoryId + systems | string + int | 否 | 写入 payload 场域信息 |

## 时间语义映射（创建时必须遵守）

时区：**Asia/Shanghai**。Cron 为 **6 段**（秒 分 时 日 月 周），「日」「周」其一用 `?`。

| 用户说法 | scheduleKind | 表达式/时间 |
|----------|--------------|-------------|
| 每天 HH:mm | cron | `0 mm HH * * ?` |
| 工作日 HH:mm | cron | `0 mm HH ? * MON-FRI` |
| 每周五 HH:mm | cron | `0 mm HH ? * FRI` |
| 每月 d 日 HH:mm | cron | `0 mm HH d * ?` |
| 今天/明天/这周五 HH:mm（一次性） | once | 算出 `onceTriggerTime` |
| 仅说「9点」未说明重复 | — | **追问**一次还是每天 |

解析后须用中文复述时间含义，**建议用户确认后再调用脚本**。

## 调用流程

1. **参数确认**：根据用户原话确定 `action`；若为 create，补齐 taskName、scheduleKind、cronExpr 或 onceTriggerTime、msgInput.query；可选 skillId。缺参则追问，勿猜测。
2. **复述确认**：向用户说明任务名、触发时间（中文）、执行内容、是否绑定技能。
3. **先反馈后执行**：调用脚本前用 1–2 句中文说明正在创建/查询任务。
4. **调用脚本**（路径以 **skillScriptCatalog** 为准）：

```
skill_script_run(
  skill="nxin-schedule-task",
  relPath="scripts/schedule.sh",
  argv=['{"action":"create","taskName":"每日9点日报","cronExpr":"0 0 9 * * ?","msgInput":{"query":"请生成今日工作日报"}}']
)
```

5. **解读结果**：`code=0` 时说明 `data` 即 `taskDefId`；否则转述 `msg`。

### 创建示例 argv

周期 + 技能：

```json
{
  "action": "create",
  "taskName": "每日9点日报",
  "taskDescMd": "自动生成工作日报",
  "cronExpr": "0 0 9 * * ?",
  "skillId": "daily_report_skill",
  "digitalHumanCode": "zxh2_default",
  "msgInput": { "query": "请生成今日工作日报" }
}
```

单次：

```json
{
  "action": "create",
  "taskName": "周五周报",
  "onceTriggerTime": "2026-06-20 15:30:00",
  "msgInput": { "query": "请生成本周周报" }
}
```

## 回复模式（必须遵守）

1. **先反馈后执行**：调脚本前说明正在创建/查询哪类任务。
2. **成功**：中文列出 taskDefId、任务名、周期或单次时间、执行人（默认「您本人」）。
3. **列表**：表格或编号列出 taskDefId、名称、状态、下次触发时间（若接口返回）。
4. **禁止**：脚本未返回前长时间沉默；禁止编造 taskDefId；禁止直接 curl API。

## 数据处理方式

| 层级 | 职责 |
|------|------|
| 模型 | 语义解析、缺参追问、确认复述、解读 SysResult |
| schedule.sh | HTTP 调用、payload 合并 groupId/enterpriseId、校验 |
| 后端 schedule | 落库、Redis 队列、到点 AgentTaskHandler → Zxh2Channel |

## 错误处理

- 脚本返回 `code=-1`：原样转述 `msg`。
- 缺 Cookie：提示需在已登录门户环境操作。
- cron/时间非法：转述服务端错误，勿自行改 cron 重试超过 1 次。
- 绑定 skillId 的任务到点失败「无 channel_id」：提示在管理端为业务技能配置执行通道。

## Scripts（系统维护，路径以 skillScriptCatalog 为准）

- `scripts/schedule.sh` — 唯一入口
- `scripts/config.json` — 参数 schema（只读，勿手改路径）

---

## 10. 变更记录

| 日期 | 版本 | 说明 |
|------|------|------|
| 2026-07-06 | v2.0 | 标准技能模板对齐；语义→Cron 专节；config.json schema |
| （早期） | v1.0 | ClawAgent V44 首版 SKILL + schedule.sh |
