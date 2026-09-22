# 数字人多通道绑定 — 设计说明

**日期**：2026-06-11（2026-06-12 修订）  
**状态**：已实施  
**范围**：`digital_human_channel` 绑定表、管理端「通道管理」Tab、问答选路、`bot_channel.remark` 加强、Portal 通道列表。  
**不在范围**：平台级 `bot_channel.default_type` 语义调整。  
**通道选路详设**：[`2026-06-12-llm-channel-routing-design.md`](./2026-06-12-llm-channel-routing-design.md)（AI大脑 / functionCode / 定时任务、废弃技能绑数字人选路）。

---

## 1. 概述

### 1.1 改造目标

| 编号 | 需求 | 要点 |
|------|------|------|
| R1 | 数字人多通道 | 关联表 `digital_human_channel` |
| R2 | 默认通道 | 有且仅有一条 `default_type=1`；仅 1 条绑定时等同默认 |
| R3 | 通道描述必填 | 复用 `bot_channel.remark`，绑定前校验非空 |
| R4 | 管理端独立 Tab | 基础信息迁出 `botId/roleType/modelName/appKey`；每条绑定独立配置 |
| R5 | `msgInput.channelId` | 值为 `bot_channel.bot_id`；在 AI大脑 / functionCode 内按 [通道路由设计](./2026-06-12-llm-channel-routing-design.md) 解析 |
| R6 | 历史迁移 | `digital_human.bot_id` → 默认绑定行；主表 `bot_id` 保留作冗余快照 |
| R7 | 运行时叠加 | `applyRouteConfig` 按当前选路写入 model/appKey/scenario/feature/ext |
| R8 | 功能多选 | `feature_codes` → 运行时 `botChannel.channelFeatureCodes` |
| R9 | 扩展 JSON | `ext_config` → 运行时 `botChannel.channelExtConfig` |

### 1.2 术语：两种「默认通道」

| 概念 | 字段 | 作用域 | 说明 |
|------|------|--------|------|
| 平台默认通道 | `bot_channel.default_type` | 全平台 | 现有逻辑，**本次不改** |
| 数字人默认通道 | `digital_human_channel.default_type` | 单个数字人 | 无 `functionCode`/`channelId` 时问答使用 |

### 1.3 数据库变更

**生产环境**执行合并脚本（建表 + 历史迁移 + model/appKey 回填）：

[`docs/sql/sqlupdate/2026/2026-06-11-digital-human-channel-merge-prod.sql`](../../sql/sqlupdate/2026/2026-06-11-digital-human-channel-merge-prod.sql)

开发环境若已分段执行过增量脚本，核对列与下表一致即可，**勿重复建表**。分段脚本见 `docs/sql/sqlupdate/2026/2026-06-11-digital-human-channel*.sql`。

#### 表 `digital_human_channel`（最终结构）

| 列 | 类型 | 说明 |
|----|------|------|
| `human_id` / `bot_id` | BIGINT | 关联；`uk_human_bot` 唯一 |
| `default_type` | TINYINT | 数字人默认通道：0/1 |
| `sort` | INT | 排序 |
| `model_name` | VARCHAR(128) | 绑定级模型覆盖 |
| `app_key` | VARCHAR(256) | 绑定级 AppKey 覆盖 |
| `feature_codes` | VARCHAR(256) | 功能 code 逗号分隔 |
| `ext_config` | VARCHAR(2000) | 扩展 JSON，默认 `{}` |
| `status` | TINYINT | 1 正常 / 0 删除 |

**无**绑定级 `remark`（读 `bot_channel.remark`）、**无**绑定级 `scenario`（读 `bot_channel.scenario`）。

#### `digital_human.bot_id` 冗余

通道 Tab 保存后，将默认绑定行同步写入 `digital_human` 的 `bot_id`、`role_type`、`model_name`、`temperature`、`app_key`（**不同步 scenario**）。非默认绑定的配置仅存绑定表，问答时经 `applyRouteConfig` 按选路叠加。

---

## 2. 通道描述（remark）

| 项 | 说明 |
|----|------|
| 数据源 | 唯一：`bot_channel.remark`（2–100 字，去空白） |
| 维护入口 | 全局「模型通道」页 `bot/index.vue`；数字人通道 Tab **只读展示** |
| 保存绑定时 | 目标通道 `remark` 无效则拒绝，提示先去模型通道页完善 |
| 通道 CRUD | `BotChannelServiceImpl.validateRemark` |
| 轻量接口 | `PUT /api/manage/v1/bot/channel/remark` |
| 下拉数据源 | `getBotChannelSampleList` SQL 含 `remark` |

---

## 3. 绑定级配置

### 3.1 modelName / appKey

| 场景 | 规则 |
|------|------|
| 列表展示 | `COALESCE(绑定.model_name, bc.model_name)`；`appKey` 同理 |
| 保存 | 按 `roleType` 校验必填（`validateBindingConfig`）；空值可回退通道模板（`normalizeBindingConfig`） |
| 运行时 | 绑定非空优先，否则 `bot_channel` 模板 → 写入 `digitalHuman` + `botChannel` |

**scenario**：不在绑定层与数字人基础信息维护；仅 `bot_channel.scenario`，运行时写入 `digitalHuman.scenario`。

### 3.2 功能配置（`feature_codes`）

| code | 功能名 |
|------|--------|
| `lwss` | 联网搜索 |
| `gljn` | 关联技能 |
| `gljn_claw` | 关联技能_claw |
| `qysj` | 企业数据 |
| `glzs` | 关联知识 |
| `cyzl` | 常用指令 |
| `wjsc_nxin` | 文件上传 |
| `wjsc_claw` | 文件上传_claw |

- 白名单：`DigitalHumanChannelFeatureEnum`
- 编解码：`DigitalHumanChannelFeatureSupport`
- 字典：`GET /api/manage/v1/digital/human/channel/feature/options`
- 运行时：`applyRouteConfig` → `botChannel.channelFeatureCodes`（C 端按 code 控制能力入口，消费方自行对接）

### 3.3 扩展配置（`ext_config`）

| 项 | 说明 |
|----|------|
| 存储 | JSON 对象字符串，默认 `{}`，最大约 2000 字符 |
| API | `extConfig` 对象，如 `{"code":"4565132"}` |
| 校验 | `DigitalHumanChannelExtConfigSupport`：须为对象，非数组/纯字符串 |
| 运行时 | `botChannel.channelExtConfig` |

---

## 4. API

### 4.1 管理端（`DigitalHumanManageController`）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/manage/v1/digital/human/channel/feature/options` | 功能字典 |
| GET | `/api/manage/v1/digital/human/{id}/channel/list` | 绑定列表（含 remark、featureCodes、extConfig、appKey） |
| POST | `/api/manage/v1/digital/human/{id}/channel/save` | 全量保存 |
| GET | `/api/manage/v1/digital/human/{id}/info` | 基础信息，**不含** `channels`（走独立 list） |

**save 入参示例**：

```json
{
  "channels": [
    {
      "botId": 101,
      "defaultType": true,
      "sort": 0,
      "modelName": "chatglm3",
      "appKey": "sk-xxx",
      "featureCodes": ["lwss", "qysj", "glzs"],
      "extConfig": { "code": "4565132" }
    }
  ]
}
```

**save 校验**：channels 非空；唯一默认；无重复 botId；通道存在且 remark 有效；model/appKey 按类型校验；非法 feature code 失败。事务：软删旧绑定 → 插入 → `syncDigitalHumanFromDefaultChannel` → 清绑定/数字人缓存。

**list 策略**：`listByHumanId` 直查 DB 并回写 Redis（`digital_human_channel:v2:{humanId}`），避免展示陈旧缓存。

### 4.2 数字人基础信息

| 方法 | 变更 |
|------|------|
| `addDigitalHuman` | 不再要求 `botId`；新增后须在通道 Tab 配置 |
| `updateDigitalHuman` | 强制保留库内 `botId/roleType/modelName/scenario/temperature/appKey`，防基础信息双写 |

### 4.3 Portal（C 端）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/api/portal/v1/digital/human/{id}/channel/list` | 绑定列表 |
| GET | `/api/portal/v1/digital/human/code/{code}/info` | 详情含 **`channels`** 数组 |

`listPortalByHumanId`：**清空 `appKey`**；返回 `featureCodes`、`extConfig` 及展示字段。

**`channels` 元素字段**（默认通道项排前）：

| 字段 | 来源 |
|------|------|
| `botId` | `bot_channel.bot_id` |
| `name` / `definition` / `remark` | `bot_channel` |
| `roleType` / `modelName` | 绑定 COALESCE 通道模板 |
| `defaultType` / `sort` | `digital_human_channel` |
| `featureCodes` | 绑定解码列表 |
| `extConfig` | 绑定 JSON 对象 |

---

## 5. 问答选路（`LLMChannelFactory`）

> **完整选路规则**（AI大脑、functionCode、定时任务、废弃 `function.human_id`）见专用文档：  
> [`2026-06-12-llm-channel-routing-design.md`](./2026-06-12-llm-channel-routing-design.md)

### 5.1 默认通道解析

`resolveDefaultBotId(humanId)`：先查 `digital_human_channel.default_type=1`，再 fallback `digital_human.bot_id`。

### 5.2 选路摘要

| 场景 | 通道优先级（简） |
|------|------------------|
| 无 msgInput | 会话数字人默认 |
| **定时任务** | **仅**技能 `channel_id`，无则报错 |
| **ai_brain** | createSkill 通道 → channelId → atSkill `channel_id` → curHuman 默认 |
| **functionCode** | 技能 `channel_id` → channelId → curHuman 默认（**不用** skill.human_id） |
| 仅 humanCode | curHuman 切换后默认 |
| 仅 channelId | 绑定内用之，否则降级默认 |

### 5.3 `applyRouteConfig`

选路得到 `botChannel` 后、分发 LLM 实现类**之前**调用。入口：SSE 主对话、webhook、`AgentTaskHandler` 等经 `createLLMChannel` 的路径。

| 配置项 | 优先级 | 写入 |
|--------|--------|------|
| `modelName` / `appKey` | 绑定非空 → 通道模板 | `digitalHuman` + `botChannel` |
| `scenario` | 仅通道模板 | `digitalHuman` |
| `roleType` | 绑定行有值 | `digitalHuman` |
| `featureCodes` | 绑定行 | `botChannel.channelFeatureCodes` |
| `extConfig` | 绑定行 | `botChannel.channelExtConfig` |

**无绑定行**（如 `functionCode` 直取技能通道）：用 `bot_channel` 模板覆盖 human 的 model/appKey/scenario。

### 5.4 各通道参数取用（摘要）

分发后各 `*Channel` 从**已叠加**的 `digitalHuman` / `botChannel` 读取，不再查绑定表。

| roleType | 通道 | model | appKey / 鉴权 | scenario |
|----------|------|-------|---------------|----------|
| 0 | Answer | `digitalHuman.modelName` | — | — |
| 1 | 猪小慧 1.0 | `digitalHuman.modelName` | — | `digitalHuman.scenario` |
| 3 | Dify | — | `digitalHuman.appKey` | — |
| 4 | Kimi | `digitalHuman.modelName` | `digitalHuman.appKey` | — |
| 6 | 猪小慧 2.0 | `digitalHuman.modelName` | — | `digitalHuman.scenario` |
| 7 | 豆包 | `botChannel.modelName` | `botChannel.appKey` | — |
| 8 | OpenClaw | `botChannel.modelName` | 见下 | — |
| 9 | ClawAgent | `botChannel.modelName`→`agentId` | Apollo，不用绑定 appKey | — |

**OpenClaw**：用户网关 `ready` 时用网关 `apiKey`；否则 `botChannel.host` + `botChannel.appKey`（已叠加绑定值）。

---

## 6. 管理端页面

### 6.1 `detail.vue`

「基础信息」后新增「通道管理」Tab → `ChannelManagement`（`humanId` 存在时展示）。

### 6.2 基础信息迁出

已移除可编辑的 `roleType`、`botId`、`modelName`、`appKey`、`scenario`；由通道 Tab 与 `syncDigitalHumanFromDefaultChannel` 维护冗余字段。

### 6.3 `ChannelManagement`

| 列/能力 | 说明 |
|---------|------|
| 通道描述 | 只读 `remark`；`remarkMissing` 高亮；空描述通道不可添加 |
| 模型 / AppKey | 按 `roleType` 联动（`useChannelModelOptions`） |
| 功能 / 扩展 | 多选 + JSON 文本框 |
| 默认通道 | Radio；`botId`/`row-key` 做 `Number()` 归一化 |
| 保存 | `POST human/{id}/channel/save` 全量提交 |

### 6.4 全局「模型通道」`bot/index.vue`

`remark` 必填校验；列表「描述」列；通道描述文案统一。

---

## 7. 缓存与一致性

| Key | 内容 | 失效 |
|-----|------|------|
| `bot_channel:{botId}` | 通道模板含 remark | 通道 update/remark/删除 |
| `digital_human_channel:v2:{humanId}` | 绑定 VO 列表 | 通道 save、数字人删除 |
| `digital_human:{id}` | 含冗余默认通道字段 | 通道 save、数字人 update |

删除 `bot_channel` 前检查 `digital_human_channel` 引用。`BotChannelServiceImpl` 注入 `DigitalHumanChannelDao`（避免与 `DigitalHumanChannelServiceImpl` 循环依赖）。

---

## 8. 部署与回归

1. 执行 `2026-06-11-digital-human-channel-merge-prod.sql`  
2. 发布后端 + 管理端  
3. 必要时清 Redis `digital_human_channel:v2:*` 或保存通道触发刷新  

| 场景 | 预期 |
|------|------|
| remark 为空时保存绑定 | 失败并提示 |
| 单通道 | 自动默认；问答走该通道 |
| 合法/非法 `channelId` | 指定通道 / 降级默认 + warn |
| 定时任务 @技能 | 仅技能 `channel_id`，无则报错 |
| functionCode 仅有 human_id | 不走 human_id，走 channelId 或 curHuman 默认 |
| AI 大脑 @技能 | 见 [路由设计 §11](./2026-06-12-llm-channel-routing-design.md) |
| 非默认 `channelId` 对话 | model/appKey 为该绑定（或模板回退） |
| `featureCodes` / `extConfig` | 保存回显一致；运行时 `channelFeatureCodes` 一致 |
| Portal `channel/list`、code/info | 无 appKey；含 featureCodes、extConfig |

**单测**：`DigitalHumanChannelServiceImplTest`、`LLMChannelFactoryChannelRoutingTest`。

---

## 9. 待产品确认（非阻塞）

1. 新增数字人零通道是否允许仅保存基础信息？（当前：允许新增，问答需配置通道）  
2. 通道 Tab 快捷新建通道？（建议二期）  
3. `channelId` 非法：已实现为降级默认 + 日志。

---

## 10. 主要代码路径

**后端**：`digital/enums/DigitalHumanChannelFeatureEnum.java`、`digital/support/*Support.java`、`digital/service/impl/DigitalHumanChannelServiceImpl.java`、`digital/controller/DigitalHumanManageController.java`、`digital/controller/DigitalHumanPortalController.java`、`llm/LLMChannelFactory.java`、`bot/service/impl/BotChannelServiceImpl.java`、`common/constants/RedisConstants.java`

**选路设计**：[`2026-06-12-llm-channel-routing-design.md`](./2026-06-12-llm-channel-routing-design.md)

**前端**：`src/views/digital/human/detail.vue`、`components/ChannelManagement/*`、`src/api/digital/humanChannel.ts`、`src/views/digital/bot/index.vue`

**SQL**：`docs/sql/sqlupdate/2026/2026-06-11-digital-human-channel-merge-prod.sql`
