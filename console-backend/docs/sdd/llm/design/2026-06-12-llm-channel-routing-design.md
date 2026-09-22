# LLM 问答通道路由 — 设计说明

**日期**：2026-06-12  
**状态**：**已实施**（2026-07-06 代码核对：`LLMChannelFactory.resolveMsgInputRoute`、`SkillChannelRouteSupport`、单测 `LLMChannelFactoryChannelRoutingTest`）  
**入口**：`LLMChannelFactory.createLLMChannel`  
**关联**：[`2026-06-11-digital-human-multi-channel-design.md`](./2026-06-11-digital-human-multi-channel-design.md)（多通道绑定、`applyRouteConfig`、Portal 通道列表）

---

## 1. 目标与原则

| 原则 | 说明 |
|------|------|
| 数字人多通道 | 显式 `msgInput.channelId` 须在**当前数字人**绑定集内（`digital_human_channel`） |
| 技能绑通道 | 技能仅通过 `function_detail.channel_id` 指定通道，**不再**通过 `function_detail.human_id` 间接选路 |
| 定时任务 | **单独规则**：仅用技能 `channel_id`，无则报错，**不回退**数字人默认通道 |
| 会话 @数字人 | `humanCode` 仅切换 **当前数字人 `curHuman`**，通道仍按本规则优先级解析 |

**废弃（选路维度）**：`function_detail.human_id` 作为通道回退来源；管理端「技能绑定数字人」作为通道配置方式（见 §7）。

---

## 2. 术语

| 名称 | 含义 |
|------|------|
| 会话数字人 | `webhookVo` 加载的 `digitalHuman`（按 code 或 accountId） |
| `curHuman` | 当前生效数字人；有 `humanCode` 时切换为 @数字人，否则为会话数字人 |
| 数字人默认通道 | `resolveDefaultBotId(curHuman)` → `digital_human_channel.default_type=1`，再 fallback `digital_human.bot_id` |
| `channelId` | `msgInput.channelId`，值 = `bot_channel.bot_id` |
| 技能绑定通道 | `function_detail.channel_id` → `bot_channel.bot_id` |

---

## 3. 主分支总览

```mermaid
flowchart TD
    START([createLLMChannel]) --> LOAD[加载会话数字人]
    LOAD --> DEF{已配置默认通道?}
    DEF -->|否| E1[返回: 未配置通道]
    DEF -->|是| MSG{msgInput 为空?}

    MSG -->|是| D0[通道 = 会话数字人默认]
    MSG -->|否| SCHED{conversationType = 2<br/>定时任务?}

    SCHED -->|是| SCH[§6 定时任务选路]
    SCHED -->|否| BRAIN{sourceKey = ai_brain?}

    BRAIN -->|是| A[§4 AI大脑选路]
    BRAIN -->|否| B[§5 非 AI大脑选路]

    SCH --> APPLY
    A --> APPLY
    B --> APPLY
    D0 --> APPLY

    APPLY[applyRouteConfig + 分发 LLMChannel]
```

**说明**：定时任务与 `ai_brain` / `functionCode` 互斥优先判定——任务会话先走 §6，不与其他分支混用回退。

---

## 4. 分支 A：`sourceKey = ai_brain`

### 4.1 前置：切换当前数字人

若 `msgInput.humanCode` 存在且能解析到数字人 → `curHuman = humanCode` 对应数字人；否则 `curHuman = 会话数字人`。

### 4.2 通道优先级（从高到低）

| 序 | 条件 | 通道来源 | 失败处理 |
|----|------|----------|----------|
| 1 | `createSkill = true` | 配置项「创建技能」对应技能的 `channel_id` | 无通道 → 返回「技能待完善」 |
| 2 | `msgInput.channelId > 0` 且已绑定 `curHuman` | 该 `channelId` | 未绑定 → **跳过**，进入下一项 |
| 3 | `atSkillId` 存在且未在序 2 命中 | 该技能的 `function_detail.channel_id` | `channel_id` 为空 → 下一项 |
| 4 | 以上均未命中 | `curHuman` 数字人默认通道 | 无默认 → 返回「未配置通道」 |

**说明**：

- `createSkill` 会回填 `atSkillId`，但通道以**创建技能模板**的 `channel_id` 为准（序 1），不受序 3 的 atSkill 通道覆盖。
- 序 2 与序 3 关系：**有 channelId 且绑定有效 → 用 channelId**；**无 channelId 或 channelId 无效 → 用 atSkill 的 channel_id**（你已确认）。
- **不使用** `function_detail.human_id` 回退。

### 4.3 流程图

```mermaid
flowchart TD
    A0([ai_brain]) --> HC{humanCode?}
    HC -->|是| HC1[curHuman = @数字人]
    HC -->|否| HC2[curHuman = 会话数字人]
    HC1 --> CS
    HC2 --> CS

    CS{createSkill?}
    CS -->|是| CS1[创建技能.channel_id]
    CS1 --> CS_OK{>0?}
    CS_OK -->|是| END1[✅]
    CS_OK -->|否| FAIL[❌ 技能待完善]

    CS -->|否| AT{atSkillId 或<br/>createSkill 回填后?}
    AT -->|无| FALL[落入 §5 或主链后续]
    AT -->|有| CID{channelId 已绑定 curHuman?}
    CID -->|是| END2[✅ channelId]
    CID -->|否| SK{atSkill.channel_id > 0?}
    SK -->|是| END3[✅ 技能通道]
    SK -->|否| DEF[curHuman 默认]
    DEF --> END4[✅]
```

### 4.4 `atSkillId` 为空

`createSkill=false` 且无 `atSkillId` → **不拦截**，继续主链后续分支（`functionCode` / `humanCode` / `channelId` / 默认）。

---

## 5. 分支 B：无 `ai_brain`

### 5.1 前置：切换当前数字人

同 §4.1。

### 5.2 通道优先级（从高到低）

| 序 | 条件 | 通道来源 | 失败处理 |
|----|------|----------|----------|
| 1 | `functionCode` 存在 | `function_detail.channel_id` | 为 0 → 序 2 |
| 2 | 序 1 未命中 | `msgInput.channelId`（建议校验绑定 `curHuman`） | 无/未绑定 → 序 3 |
| 3 | 以上均未命中 | `curHuman` 数字人默认通道 | — |
| — | 无 `functionCode` | 直接序 3（仅 `humanCode` 切换后默认） | — |

**说明**：

- **确定不用** `function_detail.human_id` 回退。
- 仅有 `humanCode`、无 `functionCode`、无 `channelId` → `curHuman` 默认（与现网 `humanCode` 独立分支语义一致，实施时可收敛到统一优先级函数）。

### 5.3 流程图

```mermaid
flowchart TD
    B0([非 ai_brain]) --> HC{humanCode?}
    HC -->|是| HC1[curHuman = @数字人]
    HC -->|否| HC2[curHuman = 会话数字人]
    HC1 --> FC
    HC2 --> FC

    FC{functionCode?}
    FC -->|是| FC1{skill.channel_id > 0?}
    FC1 -->|是| END1[✅ 技能通道]
    FC1 -->|否| CID{channelId 已绑定?}
    CID -->|是| END2[✅ channelId]
    CID -->|否| END3[✅ curHuman 默认]

    FC -->|否| END4[✅ curHuman 默认]
```

---

## 6. 定时任务（单独规则）

**触发**：`webhookVo.conversationType = 2`（`ScheduleWebhookAssembler` 写入）；技能模式由 `ScheduleSkillMsgInputSupport` 注入 `sourceKey=ai_brain` + `atSkillId` 或 `functionCode`。

| 规则 | 说明 |
|------|------|
| 唯一通道来源 | 执行技能的 `function_detail.channel_id` |
| 无 `channel_id` | 返回失败：「技能未绑定通道」类提示，**禁止**回退 `curHuman` / 会话数字人默认 |
| 忽略 | `msgInput.channelId`、数字人默认、`human_id` |

```mermaid
flowchart LR
    T([定时任务]) --> SK{skill.channel_id > 0?}
    SK -->|是| OK[✅ 技能通道]
    SK -->|否| ERR[❌ 报错退出]
```

---

## 7. 移除「技能绑定数字人」选路（服务 + 管理平台）

选路废弃后，`function_detail.human_id` **不再参与通道解析**。管理平台改为**仅绑定通道**。

### 7.1 后端（待改）

| 位置 | 变更 |
|------|------|
| `LLMChannelFactory` | 删除所有 `functionDetail.getHumanId()` 通道回退（`functionCode`、`handleOfAIBrainSkillCode`） |
| `FunctionDetailManageController` | `insert`/`update`：由「通道或数字人二选一」改为 **channelId 必填**（`> 0`） |
| `FunctionDetailServiceImpl` | 保存/校验逻辑同步；废弃提示文案中的「绑定数字人」 |
| 数据库 | **本期可保留列** `human_id`（兼容历史数据），新保存强制 `human_id=0`；后续增量 SQL 可弃用该列 |

### 7.2 管理端（待改）

| 位置 | 变更 |
|------|------|
| `src/components/Function/DetailDialog/index.vue` | 移除「绑定数字人」表单项与互斥校验；**channelId 必填** |
| `src/views/digital/function/index.vue` | 列表「已绑定数字人」列可改为仅展示或移除 |
| `src/views/digital/skill/index.vue` | 同上 |
| `src/api/digital/type` | `humanId` 字段标记废弃或提交时固定 `0` |

### 7.3 与「数字人绑定技能」区别

| 能力 | 字段/表 | 本次 |
|------|---------|------|
| 技能绑通道（保留） | `function_detail.channel_id` | 选路 + 管理端必填 |
| 技能绑数字人（废弃作通道） | `function_detail.human_id` | 选路移除；管理端 UI 移除 |
| 数字人挂载技能列表 | `digital_function` 等 | **不在本次范围**，与通道选路无关 |

---

## 8. `channelId` 校验

| 场景 | 规则 |
|------|------|
| 普通对话独立 `channelId` 分支 | `isBound(curHuman.id, channelId)`；非法 → warn + **降级 curHuman 默认** |
| `ai_brain` 序 2 | 须绑定 `curHuman`；非法 → **跳过**序 2，走 atSkill `channel_id` 或默认 |
| `functionCode` 序 2 | 建议与上相同（非法则走 curHuman 默认） |
| 定时任务 | **不使用** `msgInput.channelId` |

---

## 9. 选路后：`applyRouteConfig`

选路得到 `botId` 后，统一调用 `digitalHumanChannelService.applyRouteConfig(curHuman.id, botChannel.botId, curHuman, botChannel)`，将绑定级 `model_name` / `app_key` / `feature_codes` / `ext_config` 叠加到运行时对象。详见多通道设计 §5.3。

---

## 10. 主链遗留字段

| 字段 | 优先级 | 说明 |
|------|--------|------|
| `msgInput.botId` | 低于 `channelId` | 历史兼容，直取通道，不做数字人绑定校验 |
| 无 msgInput | — | 会话数字人默认 |

---

## 11. 测试矩阵

| # | 场景 | 预期通道 |
|---|------|----------|
| 1 | 无 msgInput | 会话数字人默认 |
| 2 | ai_brain + createSkill 有 channel_id | 创建技能通道 |
| 3 | ai_brain + atSkillId + channelId 已绑定 | channelId |
| 4 | ai_brain + atSkillId，无 channelId，skill 有 channel_id | 技能 channel_id |
| 5 | ai_brain + atSkillId，无 channelId，skill 无 channel_id | curHuman 默认 |
| 6 | ai_brain + humanCode + channelId | 先切 curHuman，再序 2/3/4 |
| 7 | functionCode + skill.channel_id | 技能通道 |
| 8 | functionCode，无 channel_id，有 channelId | channelId |
| 9 | functionCode，无 channel_id，无 channelId | curHuman 默认 |
| 10 | functionCode，skill 有 human_id 无 channel_id | **不用 human_id**，走 8/9 |
| 11 | 定时任务 + atSkillId，skill 有 channel_id | 技能通道 |
| 12 | 定时任务 + atSkillId，skill 无 channel_id | **报错**，不用数字人默认 |
| 13 | 仅 channelId，已绑定 | channelId |
| 14 | 仅 channelId，未绑定 | 降级 curHuman 默认 |

---

## 12. 实施文件索引

| 层级 | 文件 |
|------|------|
| 选路核心 | `llm/LLMChannelFactory.java`（建议抽 `SkillChannelRouteSupport` 单测） |
| 定时任务 | `schedule/support/ScheduleSkillMsgInputSupport.java`、`schedule/service/handler/AgentTaskHandler.java` |
| 技能 API | `digital/controller/function/FunctionDetailManageController.java`、`FunctionDetailServiceImpl.java` |
| 管理端 | `nxin-manage-back-ui` → `Function/DetailDialog/index.vue`、`function/index.vue`、`skill/index.vue` |
| 单测 | `LLMChannelFactoryChannelRoutingTest`、`SkillChannelRouteSupportTest` |

---

## 13. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-06-12 | 初版：定案 ai_brain / functionCode / 定时任务三路选路；废弃 function.human_id 作通道回退；管理端仅绑通道 |
