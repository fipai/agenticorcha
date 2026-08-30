# 技能（function）订阅能力设计方案

**日期**：2026-06-26  
**范围**：agenticorcha-console-service；技能订阅数据模型、门户订阅/退订/状态/计数 API  
**不在范围**：权限中心（UniSphere）开通逻辑、现有门户列表/@/对话接口的订阅过滤、`freeUse` 与订阅的耦合  
**状态**：设计方案，待评审后进入实现计划

---

## 1. 背景

门户技能目前存在 `function_property.virtual_num`（虚拟展示订阅数，管理端手工维护），**不是真实用户订阅**。业务需要独立的「订阅」能力：

- 与权限中心开通 **完全解耦**，后续整体权限逻辑会调整，本期不碰 UniSphere / `getPermissionFunctionIds`。
- 订阅记录携带 **用户 + 企业 + 集团** 上下文（均为用户发起订阅时写入）。
- **是否已订阅（当前策略）**：须存在匹配 `function_id + user_id + enterprise_id + group_id` 的有效记录；后续可能改为仅匹配 `user_id`，需可配置、不改表。
- **订阅语义**：已订阅 = 可见 + 可用；但 **现有列表、@ 选项、对话校验等接口本期不改**，各接口后续自行调用订阅服务。
- **订阅人数**：仅 **用户维度**，提供 **去重** 与 **不去重** 两个指标，供不同展示场景选用。

---

## 2. 目标

1. 新增 `function_subscribe` 表，一行表示「某用户在某企业/某集团上下文下订阅某技能」。
2. 新增 `function_subscribe_stat` 汇总表，按技能维护 **用户去重订阅数** 与 **订阅总行数（不去重）**。
3. 提供门户订阅 API：订阅、退订、单/批状态查询、单/批计数查询。
4. 提供可切换的 **订阅匹配策略**（默认：四元组全匹配；预留：仅 `user_id`）。
5. 保留 `function_property.virtual_num` 不动；真实计数与虚拟数由前端/各接口自行组合。

## 3. 非目标（本期）

- 修改 `FunctionAIBrainPortalController` 列表、`page/my`、`home/options` 等过滤逻辑。
- 修改 `getPortalGeneralSkillsFunctionIds`、对话选技能、`LLMChannelFactory` 权限校验。
- 企业/集团维度订阅人数统计。
- 企业/集团管理员代订（无 `user_id` 的订阅行）。
- 支付、审批、与 `freeUse` 的联动规则。
- 管理端 UI 改造（可选只读展示真实订阅数，非必须）。

---

## 4. 数据模型

### 4.1 主表 `function_subscribe`

**一行 = 技能 + 用户 + 企业 + 集团**，均为用户点击订阅时写入（`user_id` 来自登录态，不可伪造）。

| 字段 | 类型 | 说明 |
|------|------|------|
| `id` | BIGINT | 主键 |
| `function_id` | BIGINT | `function_detail.id` |
| `user_id` | BIGINT | 用户 boId |
| `enterprise_id` | BIGINT | 企业 id；无上下文时 `0` |
| `group_id` | BIGINT | 集团 id；无上下文时 `0` |
| `status` | TINYINT | `1` 有效，`0` 已取消（逻辑退订，保留历史） |
| `create_by` / `update_by` | BIGINT | 操作人 boId |
| `create_time` / `update_time` | DATETIME | 审计 |

**唯一约束**：`uk_fn_user_ent_group (function_id, user_id, enterprise_id, group_id)`

**索引**

| 索引 | 列 | 适用查询 |
|------|-----|----------|
| `uk_fn_user_ent_group` | `(function_id, user_id, enterprise_id, group_id)` | 订阅/退订/默认 `ALL_CONTEXT` 精确匹配（四元组齐全） |
| `idx_user_fn` | `(user_id, function_id, status)` | **`userId` 在前** 的查询：`USER_ONLY`（`user_id + function_id`）、按用户查已订技能列表、批量 status 时以用户为主体过滤 |

**为何需要 `idx_user_fn`**

唯一键列顺序以 `function_id` 打头，MySQL 只能稳定利用 **最左前缀**。因此：

- 条件含 **`function_id` 且靠前**（含四元组、或 `function_id + user_id`）→ 可走 `uk_fn_user_ent_group`。
- 条件 **以 `user_id` 为主**（只传 `userId`，或 `userId + functionId` 但优化器按用户扫）→ **命不中**唯一键前缀，需 `idx_user_fn`。

典型场景：

```sql
-- ALL_CONTEXT：走 uk
WHERE function_id = ? AND user_id = ? AND enterprise_id = ? AND group_id = ? AND status = 1

-- USER_ONLY：走 idx_user_fn（或 uk 若带 function_id 且优化器选用）
WHERE user_id = ? AND function_id = ? AND status = 1

-- 某用户已订哪些技能（后续列表）：走 idx_user_fn 左前缀 user_id
WHERE user_id = ? AND status = 1
```

仍 **不建** `enterprise_id` / `group_id` 单列索引（当前无对应查询）。

### 4.2 汇总表 `function_subscribe_stat`

与 `function_property` **分开存储**（订阅明细与汇总解耦；不扩 property 表宽）。

每个 `function_id` **一行**，仅 **用户维度** 两个计数：

| 字段 | 类型 | 说明 |
|------|------|------|
| `function_id` | BIGINT | 技能 id，唯一 |
| `user_dedup_count` | INT | **按用户去重**：有效订阅中 `COUNT(DISTINCT user_id)` |
| `subscribe_row_count` | INT | **不去重**：有效订阅 `COUNT(*)`（即订阅总行数） |

**语义示例**：同一用户对同一技能在不同 `group_id` 下各订一次 → `user_dedup_count=1`，`subscribe_row_count=2`。

**维护规则**（与写 `function_subscribe` 同一事务）：

| 事件 | `subscribe_row_count` | `user_dedup_count` |
|------|----------------------|-------------------|
| 有效订阅新增一行（`status` 0→1 或 INSERT） | `+1` | 若该 `user_id` 在该 `function_id` 下**此前无**其他有效行，则 `+1` |
| 有效订阅减少一行（`status` 1→0） | `-1` | 若退订后该 `user_id` 在该 `function_id` 下**再无**有效行，则 `-1` |

首次订阅某技能时若 stat 行不存在则 INSERT。

### 4.3 与 `virtual_num` 的关系

| 字段 | 来源 | 用途 |
|------|------|------|
| `virtual_num`（property） | 管理端运营维护 | 门户展示加成，非真实数据 |
| `user_dedup_count` / `subscribe_row_count`（stat） | 订阅写路径维护 | 真实订阅统计 |

两者 **不合并存储**；展示可选用 `virtual_num + user_dedup_count` 等，由业务决定。

### 4.4 增量 SQL

脚本路径：`docs/sql/sqlupdate/2026/2026-06-26-skill-subscribe.sql`

```sql
-- [2026-06-26] 技能订阅主表 + 用户维度汇总表

CREATE TABLE `function_subscribe` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id`     BIGINT       NOT NULL COMMENT '技能 function_detail.id',
  `user_id`         BIGINT       NOT NULL COMMENT '用户 boId',
  `enterprise_id`   BIGINT       NOT NULL DEFAULT 0 COMMENT '企业 id；无上下文时为 0',
  `group_id`        BIGINT       NOT NULL DEFAULT 0 COMMENT '集团 id；无上下文时为 0',
  `status`          TINYINT      NOT NULL DEFAULT 1 COMMENT '1有效 0已取消',
  `create_by`       BIGINT       DEFAULT NULL COMMENT '操作人 boId',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by`       BIGINT       DEFAULT NULL COMMENT '更新人 boId',
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fn_user_ent_group` (`function_id`, `user_id`, `enterprise_id`, `group_id`),
  KEY `idx_user_fn` (`user_id`, `function_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能订阅（与权限中心无关；一行=技能+用户+企业+集团上下文）';

CREATE TABLE `function_subscribe_stat` (
  `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id`         BIGINT       NOT NULL COMMENT '技能 function_detail.id',
  `user_dedup_count`    INT          NOT NULL DEFAULT 0 COMMENT '真实订阅用户数(去重)',
  `subscribe_row_count` INT          NOT NULL DEFAULT 0 COMMENT '真实订阅行数(不去重)',
  `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_function_id` (`function_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='技能订阅数汇总(仅用户维度)';
```

---

## 5. 订阅匹配策略

通过 Apollo 或常量配置（如 `function.subscribe.match.mode`）：

| 模式 | 值 | `isSubscribed` 语义 |
|------|-----|---------------------|
| 全上下文匹配（**默认**） | `ALL_CONTEXT` | 存在四元组且 `status=1` |
| 仅用户（预留） | `USER_ONLY` | 存在 `function_id + user_id` 且 `status=1` |

切换策略 **只改 Service 查询**，不改表结构。

---

## 6. 核心服务

新增 `FunctionSubscribeService` / `FunctionSubscribeServiceImpl`。

### 6.1 方法

| 方法 | 说明 |
|------|------|
| `subscribe` | 写主表；维护 stat 两计数 |
| `unsubscribe` | 主表 `status=0`；反向维护 stat |
| `isSubscribed` / `batchSubscribeStatus` | 查主表 |
| `getSubscribeCount` | 读 stat 两字段 |
| `batchSubscribeCount` | 批量读 stat |

### 6.2 入参与校验

同前：`SubscribeContext`（userId、enterpriseId、groupId）；写操作 userId 必须为登录用户；技能须存在且已发布。

### 6.3 事务

`subscribe` / `unsubscribe`：`@Transactional`，主表与 stat **同事务**。

---

## 7. 门户 API

前缀：`/api/portal/v1/skill/subscribe`

| 接口 | 路径 | 说明 |
|------|------|------|
| 订阅 | `POST .../subscribe` | body: functionId, enterpriseId?, groupId? |
| 退订 | `POST .../unsubscribe` | 同上 |
| 状态 | `POST .../status` | 返回 subscribed + matchMode |
| 批量状态 | `POST .../status/batch` | functionIds[] |
| 计数 | `POST .../count` | 见下 |
| 批量计数 | `POST .../count/batch` | functionIds[]，上限 100 |

**SubscribeCountVo**

| 字段 | 说明 |
|------|------|
| `userDedupCount` | 对应 `user_dedup_count` |
| `subscribeRowCount` | 对应 `subscribe_row_count`（不去重） |

---

## 8. 架构示意

```mermaid
flowchart TB
  Portal[门户前端]
  Ctrl[FunctionSubscribePortalController]
  Svc[FunctionSubscribeService]
  Main[(function_subscribe)]
  Stat[(function_subscribe_stat)]
  Future[后续业务接口]

  Portal --> Ctrl --> Svc
  Svc --> Main
  Svc --> Stat
  Future -.-> Svc

  Prop[function_property.virtual_num] -.->|展示层自行组合| Portal
```

---

## 9. 后续接入指引（本期不实现）

- 过滤：调用 `isSubscribed`。
- 展示人数：读 stat 的 `userDedupCount` 或 `subscribeRowCount`，或与 `virtual_num` 组合。

---

## 10. 测试要点

1. 同用户多上下文：dedup=1，row 数随上下文增加。
2. 退订后 dedup 仅在「该用户无任何有效行」时减 1。
3. stat 与主表聚合一致（抽样对账）。
4. `USER_ONLY` 策略切换。
5. 写操作鉴权。

---

## 11. 实现清单（概要）

| 层级 | 内容 |
|------|------|
| SQL | CREATE 两表 |
| Domain | `FunctionSubscribe`、`FunctionSubscribeStat` |
| DAO + XML | 两表 Mapper |
| Service | 订阅逻辑 + stat 维护 + 匹配策略 |
| Controller | 门户 API |
| 文档 | http 样例 / 接口说明 |

---

## 12. 决策记录

| 决策 | 结论 |
|------|------|
| 与权限中心 | 完全解耦 |
| 明细表 | `function_subscribe`（`function_id` + 用户/企业/集团上下文） |
| 汇总存储 | **独立 `function_subscribe_stat`**（不放 property） |
| 统计维度 | **仅用户维度**；去重 + 不去重两个数 |
| 订阅发起 | 仅用户发起 |
| 已订阅判断（当前） | `ALL_CONTEXT` |
| 已订阅判断（预留） | `USER_ONLY` |
| 现有列表接口 | 本期不改 |
| `virtual_num` | 保留，与 stat 分离 |
| 索引 | 主表：`uk_fn_user_ent_group` + `idx_user_fn`；stat：`uk_function_id` |
