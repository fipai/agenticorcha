# 聊天机器人服务定时任务方案（Redis 延迟队列版）

## 1. 背景与目标

基于当前 `agenticorcha-console-service` 项目框架（`Spring Boot 3.5.x + Redis + MySQL + MyBatis + Redisson + 多实例部署`），设计一套轻量、可扩展的定时任务能力，用于替代“纯数据库轮询”或“单点任务调度”模式。

核心目标：
- 支持一次性任务与周期任务（Cron）。
- 支持多实例部署下的安全并发消费（避免重复触发）。
- 在高并发下保持低延迟（百毫秒级触发）。
- 任务状态可追踪、可重试、可审计。
- 与现有代码体系兼容（`core` 模块、`RedisService`、`Redisson`、现有 job-center 可并存）。

### 1.1 术语级别约定（统一执行口径）

本文所有要求按以下级别解释：
- **MUST（必须）**：强制要求，不满足即不允许上线。
- **SHOULD（应）**：默认应满足；若不满足，必须说明原因并评审通过。
- **MAY（可选）**：按场景选择，不作为上线阻断项。

### 1.2 Redis Stream 术语速查表（代码评审统一口径）

| 术语/命令 | 定义 | 在本方案中的使用规则 |
|---|---|---|
| `Consumer Group` | Stream 的消费组机制；同一组内消息只会被某个消费者处理一次（至少一次语义） | **MUST** 使用固定组（如 `schedule-worker-group`），多实例共享该组并行消费 |
| `XREADGROUP` | 以消费者身份从组读取消息；读取后消息进入 PEL | Worker 主消费入口，读取后必须进入“CAS 抢占 + 执行 + ACK/补偿”流程 |
| `XACK` | 显式确认消息处理完成；确认后该消息从 PEL 移除 | **仅**在“可安全结束本条消息处理”时调用（成功、已终态、确认被他节点抢占等） |
| `PEL`（Pending Entries List） | 消费组内“已投递但未确认”的消息列表 | 用于崩溃恢复与重放；监控项必须包含 PEL 大小、最大空闲时长 |
| `XPENDING` | 查看 PEL 概览/明细（数量、空闲时长、所属消费者） | 巡检与回收前置查询；用于识别长期未确认消息 |
| `XCLAIM` / `XAUTOCLAIM` | 把超过最小空闲时长的 PEL 消息转移给当前消费者处理 | **SHOULD** 优先 `XAUTOCLAIM`（Redis 6.2+）；回收后仍需按 DB 状态判断是否执行业务 |
| `deliveryCount` | 消息被投递/回收的次数 | 超过阈值（如 `maxDeliveryCount`）应转 `dlq:stream` 并告警 |
| `DLQ`（Dead Letter Queue） | 死信队列，存放超过重试上限或不可恢复失败消息 | 本文为 `chatbot:schedule:dlq:stream`；进入后需人工处理或专项重放 |

术语约束（MUST）：
- `XACK` 不是“业务成功”的同义词，而是“当前消费者对该消息处理闭环已结束”的确认动作；
- 任何回收（PEL reclaim）都不得绕过 DB 状态判断与 CAS 规则；
- 评审时若看到“先 ACK 再执行业务”实现，直接判为不合规。

## 2. 方案总览

采用“**MySQL 保存任务定义与执行记录 + Redis ZSet 负责触发时序 + Redis Stream 负责就绪队列**”的混合架构（设计阶段已确定为优化后基线）。

- **任务定义层（MySQL）**：保存任务元数据、Cron、重试策略、路由策略、**执行人、绑定技能、推送渠道（聊天/邮件）及收件信息**、租户信息。
- **触发层（Redis ZSet）**：按执行时间排序，调度器轮询到期任务并原子摘取。
- **分发层（Redis Stream）**：将到期任务推入 Consumer Group，由执行器消费与确认。
- **执行层（Worker）**：按 **ExecutionChannelService** 解析的通道调用 **TaskHandler**（技能 / 数字人 / 业务接口）；**`task_type` 仅作监控与分类**，不用于通道选择。
- **状态层（MySQL + Redis）**：更新实例状态、失败原因、重试次数、执行耗时。

### 2.1 核心流程（代码实现唯一口径）

以下顺序 **MUST** 作为代码生成与联调的主线，与后文编号章节一一对应：

| 阶段 | 行为 | 关键状态 / Redis |
|------|------|------------------|
| **A 注册** | 校验 **4.2.3** → 写 `schedule_task_def` → 插入实例 **INIT** → 从定义**全量快照**拷贝 → **ZADD** `delayed` | 实例：INIT；member=`instanceId`，score=`nextTriggerTs` |
| **B 到期入队** | **Lua** 自 `delayed` 摘取并 **XADD** `ready:stream`（同脚本内完成）→ 批量将实例 **INIT→READY** | 不得先删 ZSet 再在应用层补 XADD |
| **C 执行** | **XREADGROUP** → **CAS** `READY→RUNNING` → **ExecutionChannelService**（**12.1.1**）→ **TaskHandler** → 按需 **Push**（`push_type`）→ 写终态 → **XACK** | CAS 失败按 **2.2.3** 分支处理：终态/RUNNING/READY 可 `XACK`；`INIT` 修复失败 **MUST NOT** 直接 `XACK` |
| **D 周期/重试** | Cron：成功结束后**新建实例**并从**当前**定义再快照；重试：按策略**新建实例**并入 `delayed` | 不覆盖历史实例行 |
| **E 公司同步** | 与 C 并行或异步：**Outbox** + `company_status_seq` 单调；失败**不**回滚本地终态 | 见 **4.2.4**、**12.7** |

**禁止歧义（MUST）**：通道路由只读实例快照里的 **`execute_mode`/`skill_id`/`task_source`/`digital_human_code`**，当前版本仅实现 Agent 链路；`task_type` 仅用于业务分类，不参与通道选择。

### 2.2 Redis 与 MySQL 交互：次序、冗余与风险隙（核对结论）

本节回答：**缓存（Redis）与库（MySQL）谁权威、写序如何保证、是否存在冗余与漏洞**。实现与代码生成 **MUST** 按本节约束处理边界情况。

#### 2.2.1 权威来源（单一事实）

| 数据 | 权威（Source of Truth） | 说明 |
|------|-------------------------|------|
| 实例业务状态（INIT/READY/RUNNING/终态） | **MySQL** | 执行权、审计、与公司同步序列均以 DB 为准 |
| 到期调度顺序、谁已到期 | **Redis `delayed` ZSet** | 仅表达「何时可入队」，**不是**最终状态机 |
| 就绪待消费、至少一次投递 | **Redis Stream** | 与 Consumer Group / PEL 配合；**允许**与 DB 短暂不一致，靠补偿闭合 |
| 任务定义与快照内容 | **MySQL** | Redis **不**缓存定义行；Worker 执行前 **MUST** 读 DB 实例快照 |

**结论**：不存在「Redis 里再存一份业务状态替代 DB」的设计；Redis 承担 **调度索引 + 传输队列**，DB 承担 **状态机与持久化**。这是本方案的最优分工，**非冗余**。

#### 2.2.2 三类写路径的标准次序（最优解）

| 场景 | 推荐次序 | 设计意图 |
|------|----------|----------|
| **注册（阶段 A）** | DB 事务提交 **成功** → 再 **`ZADD delayed`** | 若 `ZADD` 失败：实例已存在但未入队 → **MUST** 告警 + **补偿 ZADD**（重试或修复任务），避免「库里有实例、永不触发」 |
| **到期入队（阶段 B）** | **Lua 内** `ZREM` + `XADD` **原子完成** → 应用线程 **立即** `batchMarkReady(INIT→READY)` | Lua 已保证「不会只删 ZSet 不入 Stream」（对比旧风险 **7.1**）。若 **`batchMarkReady` 失败**：Stream 中已有消息，DB 仍为 **INIT** → 见 **2.2.3 风险隙 #1** |
| **执行（阶段 C）** | `XREADGROUP` → **CAS `READY→RUNNING`**（读 DB）→ 业务 → 终态 → **`XACK`** | CAS 为分布式下执行唯一性核心；**禁止**仅以 Stream 是否消费判断「是否执行过」 |

#### 2.2.3 已知风险隙与 MUST 缓解

| # | 现象 | 根因 | MUST 缓解 |
|---|------|------|-----------|
| **1** | Stream 已有消息，DB 仍为 **INIT**（调度批量写 READY 失败/进程崩溃） | Redis 与 MySQL **无原子事务** | Worker 在 **`CAS READY→RUNNING` 失败**且查询为 **INIT** 时：**MUST** 先 **`INIT→READY`**（条件更新，仅当仍为 INIT）再 **重试一次 CAS**；仍失败则 **不 XACK**（或入 DLQ 并告警），**禁止**直接 XACK 丢弃。**SHOULD**：巡检任务扫描「Stream 已投递久未终态 + DB=INIT」并修复或告警 |
| **2** | 业务已 SUCCESS，**XACK** 丢失 | 网络/进程崩溃 | 依赖 **PEL 回收**；回收时若 DB 已终态 → **仅 XACK**，**禁止**再执行业务（读 DB 判断） |
| **3** | **重复投递**（同实例多条 Stream 消息） | 重试脚本 bug、人工重复入队 | **DB CAS** + 下游 **`taskInstanceId` 幂等**；同实例第二条消息 CAS 失败 → 按 #1 或 **XACK** 吞掉（视状态） |
| **4** | **取消/删任务** 与 **Lua 摘取** 竞态 | 两路并发 | 取消路径 **MUST** `ZREM delayed` +（可选）**终态标记**；Worker **MUST** 在 CAS 前或业务前校验实例是否 **CANCELLED**；若已取消则 **XACK** 并不执行 |
| **5** | **ZADD** 成功，DB **回滚**（若未来合并为同一事务的反向） | 当前文档为「先 DB 后 ZADD」，一般无此问题 | 保持 **先持久化实例再 ZADD**；禁止「仅 ZADD 无实例行」 |

#### 2.2.4 「冗余」辨析（避免过度删设计）

- **`delayed` + `ready:stream` 双结构**：**非冗余**。前者按 **时间** 做 O(logN) 到期扫描；后者按 **消费组** 做并行与 **PEL/ACK**。职责不同，**MUST** 同时保留。
- **DB 状态与队列消息**：DB 为权威状态机；Stream 为 **至少一次** 传输层。短暂不一致由 **2.2.3** 闭合，**不得**删掉 DB 仅用 Stream 存状态。
- **`chatbot:schedule:ready` List（调试）**：与 Stream **二选一**；生产 **MUST NOT** 与 Stream 并行写同一业务，避免双通道重复执行。

#### 2.2.5 与 §6.2 状态机的补充

在 **2.2.3 #1** 场景下，允许由 **持有 Stream 消息的 Worker** 将实例从 **INIT 补写为 READY**（单次、条件更新），再参与 **READY→RUNNING**。**禁止**随意插入非法跃迁；该路径仅用于 **修复调度落库失败**，且 **MUST** 记录日志/指标。

## 3. 与当前项目框架的适配点

结合现有代码现状，实施要求如下：

- 已有 `spring-boot-starter-data-redis` 与 `Redisson` 依赖，可直接实现调度与分布式锁。
- 现有 `RedisService` 已封装 `zSetAdd/zSetGet/listRightPush/listLeftPopSingle` 等基础能力；**MUST** 新增“Lua 原子弹出/迁移”能力（避免 `ZRANGEBYSCORE + ZREM` 分离导致并发重复）。
- 项目已有 `JobConfig`（基于 `job-center-client`），本方案可与其并存：
  - `job-center` 继续承载历史任务或平台级任务；
  - Redis 调度中心承载“对话业务相关、触发频繁、低延迟”的任务。
- 配置来源 **SHOULD** 继续复用 Apollo（轮询间隔、批量大小、开关、降级策略）。

## 4. 核心数据结构设计

### 4.1 Redis Key 设计

- `chatbot:schedule:delayed`（ZSet）  
  - member: `taskInstanceId`
  - score: `nextTriggerTs`（毫秒时间戳）
- `chatbot:schedule:ready:stream`（**Redis Stream，生产 MUST 使用**）  
  - message: `taskInstanceId`、`statusSeq`、`createdAt`
- `chatbot:schedule:ready`（List，开发调试 MAY 使用，生产 MUST NOT 使用）  
  - value: `taskInstanceId`
- `chatbot:schedule:processing:{instanceId}`（String/Hash，MAY 用于补偿标记）  
  - 执行中标记，用于故障恢复扫描
- `chatbot:schedule:lock:dispatch`（分布式锁，MAY 使用）  
  - 仅用于全局串行调度场景；默认 **SHOULD** 无全局锁 + Lua 原子抢占
- `chatbot:schedule:dlq:stream`（**死信队列 Stream**，生产 **SHOULD** 启用）  
  - message：`taskInstanceId`、`reason`、`deliveryCount`、`lastErrorAt`（投递超限或不可恢复失败时 **XADD** 入队，供人工/重放）

#### 4.1.1 两类序列号语义（避免混用）

| 名称 | 作用域 | 含义 |
|------|--------|------|
| Stream 消息中的 `statusSeq` / Lua 内 `nowTs` | 入队追踪 | **SHOULD** 视为调度批次时间戳或追踪字段；**MUST NOT** 与 `company_status_seq` 混为一谈。若需全局唯一入队序号，**SHOULD** 改为实例维度单调序列（DB 生成后写入 XADD）。 |
| `company_status_seq`（实例表） | 对外同步 | **MUST** 单调递增，用于公司工作任务状态更新防乱序。 |

### 4.2 MySQL 表设计（实施规范）

#### 4.2.1 推送方式枚举（`push_type`）

| 值 | 含义 | 说明 |
|----|------|------|
| 1 | 聊天消息 | 将任务执行结果（或模板内容）推送到 IM/会话侧，通常与**执行人**、**会话/机器人上下文**关联 |
| 2 | 邮件 | 向**待推送邮件地址**发送邮件；可多地址 |

后续若扩展：3=站内信、4=Webhook 等。字段正交关系：`task_type` 仅描述业务分类（HTTP/INTERNAL 等），`push_type` 表示“结果往哪送”；`execute_mode` 当前版本仅用于 Agent 链路与后续扩展预留。

#### 4.2.2 任务定义与推送相关字段说明

- **执行人 ID（`executor_user_id`）**  
  - 业务含义：该定时任务的责任人/归属用户，也是**聊天推送**时的默认接收用户（与现有用户体系主键一致，如 `user_id`）。  
  - 用途：权限校验（仅创建人或管理员可改）、审计、聊天消息路由到该用户下的会话或待办列表。

- **绑定技能 ID（`skill_id`）**  
  - 到期执行时，调度器/Worker 根据该 ID 调用对应**技能**（或数字人能力），生成待推送内容（文本/HTML/卡片等）。  
  - 若任务为纯 HTTP 回调而不走技能，可将 `skill_id` 置空并在 `payload_json` 中说明。

- **推送方式（`push_type`）**  
  - 决定执行成功后的**投递渠道**：见上表。

- **待推送邮件地址（`email_to`）**  
  - 当 `push_type=2` 时**必填**；支持多个地址时使用英文逗号分隔，或存 JSON 数组字符串（实现层二选一并统一校验）。  
  - 当 `push_type=1` 时通常为空；若业务需要“同时抄送邮件”，**MAY** 另加 `email_cc` 或扩展 `push_type` 为组合位（**SHOULD NOT** 首版做组合位）。

1) `schedule_task_def`（任务定义表）
- `id` bigint PK
- `task_code` varchar(64) 唯一编码
- `task_name` varchar(128)
- **`task_desc_md` text NULL**（任务描述，Markdown 格式；用于任务说明、执行注意事项、SOP 链接等）
- **`execute_mode` varchar(16) NOT NULL DEFAULT 'AGENT'**（**MUST**：未传时按 `AGENT` 落库；当前版本按 `AGENT` 实现；`BIZ_API` 仅预留，不纳入本期代码生成）
- **`task_source` varchar(32) NULL**（取值建议：`AGENT_CREATED` \| `MANUAL_CREATED`；当前不与 `execute_mode` 做强制绑定，见 4.2.3）
- **`digital_human_code` varchar(64) NULL**（创建任务时指定的数字人编码；无技能且走数字人通道时使用）
- `task_type` varchar(32)（HTTP/INTERNAL/SCRIPT/MQ/SKILL 等，业务分类，**非路由权威**）
- `system_id` int（业务系统 ID，默认 1；用于执行链路 `WebhookVo.systemId` 对齐）
- `cron_expr` varchar(64)（可空，一次性任务为空）
- `once_trigger_time` datetime（可空，一次性任务使用）
- `payload_json` text（业务参数 JSON；除会话 ID、机器人 ID、模板编码外，**SHOULD** 包含 `groupId`、`enterpriseId` 等归属业务信息（可按域扩展如 `deptId`、`orgId`、`orgPath`），与表字段 `tenant_id` 一并用于数据隔离、权限校验与审计）
- **`executor_user_id` bigint NOT NULL**（执行人/负责人用户 ID，聊天推送默认接收方）
- **`skill_id` varchar(50) NULL**（绑定 `function_detail.code`；历史命名沿用 `skill_id`，实际语义为技能编码）
- **`push_type` tinyint NOT NULL DEFAULT 1**（1=聊天消息，2=邮件）
- **`email_to` varchar(1024) NULL**（待推送邮件地址；多地址逗号分隔或 JSON，见上）
- `route_strategy` varchar(32)（固定节点/标签路由/随机）
- `retry_max` int
- `retry_backoff` varchar(64)（如 `5s,30s,120s`）
- `status` tinyint（0禁用 1启用）
- **`is_deleted` tinyint NOT NULL DEFAULT 0**（逻辑删除：0=未删除，1=已删除）
- `deleted_by` bigint NULL
- `deleted_time` datetime NULL
- `tenant_id` varchar(64)
- `created_by/created_time/updated_by/updated_time`

2) `schedule_task_instance`（任务实例表）
- `id` bigint PK
- `task_def_id` bigint
- `plan_trigger_time` datetime
- `actual_trigger_time` datetime
- `status` tinyint（INIT/READY/RUNNING/SUCCESS/FAILED/CANCELLED）
- `retry_count` int
- `worker_id` varchar(64)
- **`executor_user_id` bigint NULL**（快照：触发时从定义拷贝，定义变更不影响已生成实例）
- **`skill_id` varchar(50) NULL**（快照；绑定 `function_detail.code`）
- **`push_type` tinyint NULL**（快照）
- **`email_to` varchar(1024) NULL**（快照）
- **`payload_json` text NULL**（快照：从定义整份拷贝，含 `groupId`、`enterpriseId` 等归属业务参数，与定义变更解耦；其中若含 `conversationId`，仅表示**来源/创建侧**会话，见 **11.2.1**）
- **`execute_mode` varchar(16) NULL**（快照，与定义一致）
- **`task_source` varchar(32) NULL**（快照）
- **`digital_human_code` varchar(64) NULL**（快照）
- **`system_id` int NULL**（快照：从定义拷贝，执行时优先用于 `WebhookVo.systemId`）
- `result_code` varchar(32)
- `result_msg` varchar(1024)
- `cost_ms` bigint
- `trace_id` varchar(64)
- **`company_work_task_id` varchar(64) NULL**（公司工作任务模块的任务 ID，同步成功后回填）
- **`company_sync_status` tinyint DEFAULT 0**（同步状态：0未同步 1同步中 2已同步 3同步失败）
- **`company_sync_msg` varchar(512) NULL**（同步失败原因/最近同步结果）
- **`company_status_seq` bigint DEFAULT 0**（公司任务状态同步序列号，防乱序覆盖）
- **`result_conversation_id` varchar(64) NULL**（本实例**执行阶段**产生的**任务结果会话** ID；与 `payload_json` 内来源会话 ID 区分，见 **11.2.1**）
- `created_time/updated_time`

实例表增加快照字段的目的：周期任务在运行过程中若用户修改了定义，已排队实例仍按**创建时的推送对象、渠道及归属业务参数（含 groupId、enterpriseId 等）**执行，避免错发。
会话追溯口径（MUST）：
- 实例侧会话/问题追溯字段仅保留 `trace_id` 与 `result_conversation_id`；
- **MUST NOT** 另增 `execute_question_id`、`execute_conversation_id`，避免与 `trace_id` / `result_conversation_id` 语义重叠。

3) `chat_message_conversation`（会话表增量字段）
- **`conversation_type` tinyint NOT NULL DEFAULT 1**（会话类型：`1=正常会话`，`2=任务会话`）
- 任务执行链路创建的会话 **MUST** 标记 `conversation_type=2`；普通对话保持 `1`。

建议增量 SQL（实施必须落地）：

```sql
ALTER TABLE chat_message_conversation
  ADD COLUMN conversation_type TINYINT NOT NULL DEFAULT 1 COMMENT '会话类型：1-正常会话，2-任务会话' AFTER role_type;

ALTER TABLE chat_message_conversation
  ADD KEY idx_user_type_status_update (user_id, conversation_type, status, update_time DESC);
```

同步公司工作任务模块目的：实例状态与“公司工作任务”状态保持一致，便于统一看板与跨系统跟踪。

#### 4.2.3 创建/更新校验规则（MUST）

| 条件 | 校验 |
|------|------|
| `push_type = 1` | `executor_user_id` 必须有效；若聊天需绑定具体会话，则要求在 `payload_json` 中携带 `conversation_id`（或业务规定的会话标识），否则仅推送到用户消息中心 |
| `push_type = 2` | `email_to` 非空；按多地址规则拆分并做邮箱格式校验 |
| `skill_id` 非空 | 按 `function_detail.code` 校验技能存在且可用（`state=1` 发布态），并对当前租户/执行人可见 |
| `push_type = 2` 且同时需要聊天留痕 | **MAY** 允许 `executor_user_id` + `email_to` 同时存在，由执行器决定是否双通道（首版 **SHOULD** 单通道） |
| 归属业务信息 | 若产品要求按组织/企业维度隔离，则 `payload_json` 中的 `groupId`、`enterpriseId` 等须与创建人上下文一致，或由服务端强校验（防越权创建/查询他人任务） |
| `task_desc_md` | 可空；**若非空**则长度上限（如 <= 20KB）且渲染侧 XSS 过滤 |
| `execute_mode` | 当前版本仅实现 `AGENT`；若传入 `BIZ_API`，**SHOULD** 作为预留值落库但不进入执行主链路（返回“暂不支持”或转人工） |
| `execute_mode = AGENT` 且 `skill_id` 为空 | **SHOULD** 提供 `task_source`；`task_source=AGENT_CREATED` 时 **SHOULD** 提供 `digital_human_code`；`MANUAL_CREATED` 场景可走租户默认数字人编码 |
| `skill_id` 与 `task_source` | 当前不做互斥强限制；以“可执行且可追踪”为校验目标，避免过早绑定业务规则 |
| 删除态任务 | `is_deleted=1` 的任务定义**MUST NOT**被编辑、暂停、恢复或触发“立即执行” |

> **路由与校验关系（现实现）**：`execute_mode=AGENT` 时统一路由到 **`AGENT_CHANNEL`**；`skill_id`、`task_source`、`digital_human_code` 仅用于 `AgentTaskHandler` 内部执行策略，不再作为外层通道枚举分叉依据。

#### 4.2.4 任务实例状态与公司工作任务状态映射

| 本系统实例状态 | 公司工作任务状态 | 触发时机 |
|---|---|---|
| `INIT` / `READY` | `创建` | 任务实例创建后，同步创建公司工作任务 |
| `RUNNING` | `进行中` | Worker 抢占成功并开始执行时 |
| `SUCCESS` | `完成` | 任务执行成功并回写后 |
| `FAILED` | `完成`（失败结果）或 `异常`（按对方系统支持） | 重试终止或不可重试失败后 |
| `CANCELLED` | `取消`（若对方不支持则标记完成并备注取消原因） | 人工取消或任务删除后 |

同步语义（MUST / SHOULD）：

- **MUST**：本地实例状态以 DB 为准；执行成功/失败判定**不依赖**公司侧接口返回。
- **MUST**：首次需要对接公司侧时，若 `company_work_task_id` 为空则调创建接口并回填；后续状态变化走同步接口；请求体中的 **`statusSeq` 与实例表 `company_status_seq` 同值递增**，对端仅接受更大序列。
- **SHOULD**：同步在 SLA 内完成；长期失败进入告警与人工队列。
- **MAY**：同步暂时失败时标记 `company_sync_status=3`，由 Outbox 补偿重试，**MUST NOT** 反向改回本地终态。

3) `schedule_task_log`（MAY，明细日志表）
- 记录每次执行步骤与异常栈，便于审计与排障。

## 5. 调度流程设计

### 5.1 任务注册/更新

1. 用户创建任务定义（API/后台）。
2. 服务端校验 Cron 合法性、`task_type`（业务分类）、重试配置；  
**并按 4.2.3 校验 `execute_mode`、`executor_user_id`、`skill_id`、`push_type` 与 `email_to` 的组合**。
3. 计算 `nextTriggerTs`：
   - 一次性：取 `once_trigger_time`
   - 周期性：解析 `cron_expr` 取下一次
4. 写入 `schedule_task_def`。
5. 创建一条 `schedule_task_instance`（INIT），  
**将执行人、技能、推送方式、邮件地址、`execute_mode`/`task_source`/`digital_human_code` 及 `payload_json`（含 groupId、enterpriseId 等）从定义拷贝至实例快照字段**。
6. `ZADD chatbot:schedule:delayed score=nextTriggerTs member=instanceId`。

### 5.2 到期扫描与原子摘取

调度器线程每 `100~200ms` 扫描一次，通过 Lua 一次完成（**生产强约束：原子迁移**）：
- `ZRANGEBYSCORE delayed -inf now LIMIT 0 batchSize`
- `ZREM delayed member...`
- `XADD chatbot:schedule:ready:stream * taskInstanceId=... statusSeq=...`
- 返回已迁移的实例 ID 列表

说明：到期摘取与进入就绪队列必须在同一 Lua 中完成，避免“从 delayed 删除后应用崩溃导致任务丢失”。

### 5.3 执行与回写

执行器消费 `ready` 队列（与 **2.1 阶段 C** 一致）：
1. **CAS** `READY → RUNNING`（防重复）；成功后异步触发公司侧「进行中」同步（**不阻塞**执行主链路，失败走 Outbox）。
2. **ExecutionChannelService** 按 **12.1.1** 选择通道，委派 **TaskHandler** 执行（技能 Agent / 数字人 Agent），**不得**按 `task_type` 选通道。
3. **按实例快照的 `push_type` 投递结果**（`push_type` 与执行通道正交）：
   - **`push_type=1`（聊天消息）**：将内容投递至 `executor_user_id` 对应用户（及 `payload_json` 中的会话/机器人上下文）；失败时记录 `result_msg`，可按重试策略重试。
   - **`push_type=2`（邮件）**：向快照中的 `email_to` 发信；SMTP/邮件服务异常时计入失败并重试（注意邮件幂等：主题或正文可带 `taskInstanceId` 防重复发）。
4. 回写 SUCCESS/FAILED、耗时、错误信息。
   - 回写后触发公司工作任务状态同步：成功->`完成`，失败->`完成(失败)`或`异常`。
5. 如果为 Cron 任务，计算下一次并重新入队（**新建实例并再次从当前定义拷贝快照**，以使用最新配置）。
6. 如果失败且可重试，按退避策略生成重试实例并入 `delayed`。

#### 5.3.1 微服务唯一消费机制（重点补充）

在多实例微服务部署下，采用“三层防重 + 一层兜底”保证同一实例只被一个节点成功执行：

1. **调度层唯一摘取（Redis Lua）**  
   到期任务从 `delayed` 进入 `ready` 必须通过 Lua 原子脚本完成（查询+删除一体），天然避免多个调度节点重复摘取同一 `taskInstanceId`。

2. **执行层唯一抢占（DB CAS）**  
   Worker 消费 `ready` 后，先执行条件更新：`update ... set status=RUNNING where id=? and status=READY`。  
   只有返回 `1` 的节点获得执行权；返回 `0` 说明已被其他节点抢占，当前节点立即丢弃。

3. **业务层幂等键（下游防重复）**  
   对外调用（聊天网关、邮件网关、HTTP 回调）**MUST** 统一传递 `taskInstanceId` 作为幂等键（**SHOULD** 放请求头 `X-Idempotency-Key`），下游以该键去重。

4. **异常兜底（MAY：Redis 短锁）**  
   若存在极端并发或消息重复投递风险，可在执行前增加短期锁：`lock:schedule:exec:{taskInstanceId}`（TTL 30~120s）。  
   未拿到锁直接跳过，避免网络抖动或重复投递造成双执行。

实施结论：**Redis 原子摘取 + DB CAS + 下游幂等 为 MUST；短锁按风险 MAY 开启**。

### 5.4 调度与执行总流程图

```mermaid
flowchart TD
    A[用户创建/编辑任务] --> B[保存 schedule_task_def]
    B --> C[生成 schedule_task_instance INIT]
    C --> D[ZADD delayed]
    D --> E[调度器轮询]
    E --> F[Lua 原子摘取到期任务]
    F --> G[XADD ready:stream]
    G --> H[执行器消费]
    H --> I[DB CAS: READY->RUNNING]
    I -->|成功| J[ExecutionChannelService + TaskHandler]
    I -->|失败| K[放弃执行/已被抢占]
    J --> L{push_type}
    L -->|1 聊天| M[ChatPushAdapter]
    L -->|2 邮件| N[EmailPushAdapter]
    M --> O[回写 SUCCESS/FAILED]
    N --> O
    O --> P{是否 Cron}
    P -->|是| Q[计算下次触发并新建实例]
    Q --> D
    P -->|否| R[流程结束]
```

## 6. 原子性与幂等保障

### 6.1 Redis 原子摘取与入队

必须使用 Lua 脚本，避免并发下重复触发。

Lua 脚本示例（批量摘取并原子写入 Stream）：

```lua
-- KEYS[1]: delayed zset, 如 chatbot:schedule:delayed
-- KEYS[2]: ready stream, 如 chatbot:schedule:ready:stream
-- ARGV[1]: 当前时间戳(毫秒)
-- ARGV[2]: 本次最多摘取数量
local delayedKey = KEYS[1]
local readyStreamKey = KEYS[2]
local nowTs = tonumber(ARGV[1])
local batchSize = tonumber(ARGV[2])

local tasks = redis.call('ZRANGEBYSCORE', delayedKey, '-inf', nowTs, 'LIMIT', 0, batchSize)
if #tasks > 0 then
    redis.call('ZREM', delayedKey, unpack(tasks))
    for i = 1, #tasks do
        redis.call('XADD', readyStreamKey, '*', 'taskInstanceId', tasks[i], 'statusSeq', tostring(nowTs))
    end
end
return tasks
```

调用约定（MUST/SHOULD）：
- 应用层每 `100~200ms` 执行一次该脚本；
- 返回列表用于批量将实例 **INIT→READY**（与 **2.1 阶段 B** 一致）；**禁止**在应用层对同一实例二次 XADD；
- 单批 `batchSize` **SHOULD** 取 `50~200`，根据实例吞吐压测后调整。

### 6.2 DB 状态机防重

实例状态流转限制：
- INIT -> READY -> RUNNING -> SUCCESS/FAILED/CANCELLED
- **INIT -> READY** 正常由 **Dispatcher** 在 Lua 成功后批量写入；**仅**在 **2.2.3 #1 / 2.2.5** 修复场景下 **MAY** 由持消息的 **Worker** 条件更新补写
- READY -> CANCELLED（人工取消）
- RUNNING -> CANCELLED（仅支持“标记取消”，不中断型任务在完成后落终态）
- 非法流转直接拒绝（`where id=? and status=?` 条件更新）

### 6.3 业务幂等

执行器调用下游业务时传递 `taskInstanceId` 作为幂等键；下游接口需要支持幂等消费（至少一次语义下避免副作用重复）。

## 7. 故障恢复设计

### 7.1 调度器崩溃恢复

风险点（历史表述）：实例已从 `delayed` 移除但尚未写入 `ready`。**当前 Lua 已把 `ZREM` 与 `XADD` 放在同一脚本内，该条在实现正确时不成立**；剩余风险见 **2.2.3**（Lua 成功而 DB 未 READY）。

生产默认方案（强约束）：
- **方案B（必选）**：`ready` 使用 Redis Stream + Consumer Group，通过 `XPENDING/XCLAIM` 回收未确认消息。

兼容方案（仅开发/低风险环境）：
- **方案A（可选）**：Lua 摘取后先写 `processing` 标记，再推 `ready`，完成后删除标记；定时扫描超时标记回补。

### 7.2 执行器崩溃恢复

- 执行开始时写入 `worker_id + start_time`；
- 守护任务扫描 RUNNING 超时实例，执行“重试或标记失败”；
- 对幂等要求高的任务，优先“补偿重放”而非直接失败。

#### 7.2.1 Stream 未确认消息回收参数（生产规范）

基于 `XPENDING + XCLAIM/XAUTOCLAIM` 执行回收，参数基线如下（SHOULD）：

- `pendingScanIntervalMs`：`5000`（每 5 秒扫描一次待确认消息）
- `minIdleTimeMs`：`60000`（消息空闲超过 60 秒才允许被接管）
- `claimBatchSize`：`100`（每次回收最多 100 条）
- `maxDeliveryCount`：`10`（超过投递次数转人工或死信）
- `stuckMessageEscalationMs`：`900000`（15 分钟仍未终态触发告警）

回收原则：
- 优先使用 `XAUTOCLAIM`（Redis 6.2+），低版本使用 `XPENDING + XCLAIM`；
- 认领消息后：**若实例为 `READY`**，**MUST** 与正常消费相同，走 **CAS `READY→RUNNING`** 再执行；**若已为 `RUNNING`**（上次 Worker 已抢占后崩溃），**MUST NOT** 再次 CAS 为 RUNNING，应交给 **RunningRecoverJob** 超时回收或人工处理，避免双执行；
- 成功处理后 `XACK`，失败按重试策略处理；超过 `maxDeliveryCount` **SHOULD** `XADD` 至 `chatbot:schedule:dlq:stream`（见 **4.1**），并 **MUST** 将实例落终态或人工队列。

## 8. 模块划分与代码落地规范

在 `core` 模块新增如下包（实施清单）：

- `com.nxin.chatbot.schedule.controller`
  - `ScheduleTaskController`（创建/启停/查询）
- `com.nxin.chatbot.schedule.service`
  - `ScheduleTaskService`（任务定义管理，含执行人/技能/推送方式校验）
  - `ScheduleDispatchService`（扫描摘取）
  - `ScheduleExecuteService`（执行与重试；编排技能调用与投递）
  - `SchedulePushService`（MAY 拆分：按 `push_type` 调用**聊天消息**与**邮件**网关，便于单测与切换供应商）
- `com.nxin.chatbot.schedule.job`
  - `DelayedScanJob`（短周期扫描）
  - `RunningRecoverJob`（超时恢复）
- `com.nxin.chatbot.schedule.dao`
  - `ScheduleTaskDefDao`
  - `ScheduleTaskInstanceDao`
- `com.nxin.chatbot.schedule.domain`
  - `ScheduleTaskDef` / `ScheduleTaskInstance` / `ScheduleEnums`（含 `PushType`：CHAT=1、EMAIL=2）

实现规范：
- 扫描器可先用 `ScheduledExecutorService` 或 Spring `TaskScheduler`；
- 后续如需统一平台调度，可接入现有 `job-center` 触发扫描任务。

## 9. 配置项规范（Apollo 或 yml）

新增配置基线（MUST）：

- `schedule.dispatch.enabled=true`
- `schedule.dispatch.interval-ms=200`
- `schedule.dispatch.batch-size=100`
- `schedule.execute.thread-pool-size=32`
- `schedule.execute.timeout-ms=60000`
- `schedule.stream.key=chatbot:schedule:ready:stream`
- `schedule.stream.group=schedule-worker-group`
- `schedule.stream.consumer-prefix=${hostName}`
- `schedule.stream.pending-scan-interval-ms=5000`
- `schedule.stream.min-idle-time-ms=60000`
- `schedule.stream.claim-batch-size=100`
- `schedule.stream.max-delivery-count=10`
- `schedule.retry.default-max=3`
- `schedule.retry.default-backoff=5s,30s,120s`
- `schedule.recover.running-timeout-ms=300000`
- `schedule.outbox-replay-batch-size=200`
- `schedule.company-sync-client-enabled=false`（保留公司任务同步入口，默认关闭真实 HTTP 分支）
- （若启用邮件）`schedule.mail.enabled`、`spring.mail.*` 或独立邮件服务地址，与现有基础设施对齐

## 10. 监控与告警

接入日志与指标，至少覆盖：
- `delayed` 队列长度
- `ready` 队列长度
- 触发延迟（`now - plan_trigger_time`）
- 执行成功率、重试率、最终失败率
- 平均执行耗时、P95/P99
- RUNNING 超时实例数
- Pending 回收指标日志（`reclaimed`、`exceeded`、`dlq`、`executed`、`errors`、`costMs`）

告警基线（SHOULD）：
- 连续 5 分钟失败率 > 5%
- 队列积压超过阈值（按业务设定）
- 调度器心跳丢失

## 11. 交互逻辑设计

### 11.1 任务创建、编辑、删除

#### 创建任务
本期拆分为两个独立创建接口（MUST）：

1) **用户端表单创建接口**（`task_source=MANUAL_CREATED`）
- 前端提交任务定义（含 **`task_source`、`digital_human_code`**、`executor_user_id`、`skill_id`、`push_type`、`email_to`、`payload_json`、`task_desc_md`）；**`execute_mode` 可省略，省略时服务端按 `AGENT` 落库**。
- `digital_human_code` 为必填（至少在无 `skill_id` 时必填），用于后续会话构建与路由。
- 为保证与 Agent 路径参数一致，用户端提交时 **SHOULD** 在 `payload_json` 中补齐 `WebhookVo/env` 关键字段：
  - 基础：`boId`、`enterpriseId`、`groupId`
  - 场域：`farmName`、`factoryId`、`systems`
  - 位置：`locationInfo`（若有）
  - 扩展：`expert_channel`、`exId`
  - 兼容：历史透传字段（如 `factoryKey`）仅作为兼容保留，新增实现以 `WebhookVo` 字段优先
- 若用户端未传完整 `env`，服务端 **SHOULD** 结合登录态与组织信息补齐后再落库，确保后续任务触发时组参一致。

2) **Agent 创建接口**（`task_source=AGENT_CREATED`）
- 必传：`feedback_id`（由对话链路反馈，格式与 `LLMCallback.concatFeedbackId(conversationId, questionId)` 一致）。
- `env` 改为**服务端优先解析**，不要求 Agent 端强制透传完整对象；
- 服务端根据 `feedback_id` 解出 `conversation_id`、`question_id`（**MUST** 与项目内 `LLMCallback.concatFeedbackId` / 既有**反解析**实现一致，禁止各模块自行约定分隔规则）；
- 再通过 `conversation_id` 反查对应数字人和用户（填充 `digital_human_code`、`executor_user_id`）；
- 通过 Redis 缓存优先还原问答环境参数：`RedisConstants.getWebhookVoByFeedbackIdKey(feedback_id)`；
- 从缓存中的 `WebhookVo` 提取并重建执行所需 `env/authorization`（参考 `Zxh2Channel` 组参逻辑），将 `conversation_id`、`question_id`、`env` 与业务扩展参数一并写入 `payload_json`（作为审计与执行输入）。

Agent 创建接口环境参数简化规则（MUST/SHOULD）：
- **MUST**：以 `feedback_id` 作为主键恢复上下文，不再要求 Agent 端提交完整 `env` 结构；
- **SHOULD**：缓存命中时直接使用缓存 `WebhookVo` 组装 `env`（如 `boId/enterpriseId/groupId/farmName/factoryId/systems/locationInfo` 及 `expert_channel/exId`）；
- **MAY**：缓存未命中时允许 Agent 端补传最小 `env`（如 `enterpriseId/groupId/factoryId/systems`），并记录降级日志；
- **MUST**：缓存恢复失败且补传参数不足时，拒绝创建并返回“上下文缺失”错误，避免生成无法执行的任务。
- **MUST**：若**首次计划触发**时间距创建时刻已超过 `WebhookVo` 在 Redis 中的**有效缓存时长**（与 `Zxh2Channel` 等写入缓存策略一致，如约 20 分钟），则**后续执行**必须**完全依赖**已归一化落库的 `payload_json`（含 `env/authorization` 等）；**MUST NOT** 假设执行时仍可通过 `feedback_id` 命中缓存。

`payload_json` 存储口径（统一理解）：
- **MUST**：`payload_json` 最终落库内容应为“本实例执行时用于调用 `Zxh2Channel` 的标准化参数快照”（而非仅保存原始入参）。
- **MUST**：创建阶段完成参数归一化后再入库（含 `question_id`、`messages`、`msgInput`、`env/authorization` 等执行必需字段）。
- **MUST**：若 `payload_json` 内存在 `conversationId`（或 `conversation_id`），其语义为**创建/来源侧上下文会话**（如 Agent 流程带来的原会话），**不得**与执行时新建的任务结果会话混用；执行 `WebhookVo` 的 `conversationId` **MUST** 每次执行新生成，执行成功后写入实例表 **`result_conversation_id`**。
- **SHOULD**：优先级为“缓存恢复值 > 显式补传值 > 默认值”，并将最终合并结果写入 `payload_json`，保证定时触发与实时触发参数一致。
- **MAY**：为审计保留原始请求字段，但执行链路只读取标准化后的 `payload_json`。

通用处理：
1. 后端校验：
   - Cron 与时间合法；
  - **4.2.3** 全量规则（含 `execute_mode` 预留值保护与技能可见性）；
   - 归属信息合法（`groupId`、`enterpriseId` 等）；
   - 渠道配置合法（如邮件地址格式）。
2. 写入 `schedule_task_def`。
3. 生成首条 `schedule_task_instance` 并入 `delayed`。
4. 返回 `task_def_id + next_trigger_time`。

#### 编辑任务
1. 仅允许创建人/管理员编辑（按租户与归属信息鉴权）。
2. 若任务处于启用状态，编辑后重新计算下一次触发时间。
3. 已生成实例不回写，后续新实例按新配置生成（通过实例快照保证一致性）。

#### 暂停任务
1. 仅允许创建人/管理员操作。
2. 将定义状态置为停用（`status=0`），并从 `delayed` 清理尚未触发实例。
3. 已 `RUNNING` 实例不强杀，由执行链路自然结束。

#### 恢复任务
1. 仅允许创建人/管理员操作。
2. 将定义状态置为启用（`status=1`），前提 `is_deleted=0`。
3. 重新计算下一次触发时间并补入 `delayed`（防止恢复后无待触发实例）。

#### 删除任务
采用“软删除 + 取消后续调度”策略：
- `schedule_task_def.is_deleted=1`，并回填 `deleted_by/deleted_time`；
- 同时将 `status=0`（停用）；
- 清理 `delayed` 中未触发实例；
- 运行中实例不强杀，完成后进入终态；
- 审计日志记录删除人和删除时间。

#### 立即执行 / 取消执行（我的任务）

立即执行机制（MUST）：
1. 仅允许当前用户对“我的任务”发起（`executor_user_id = currentUserId`；管理员可代操作）。
2. 不修改任务定义，不改 `cron_expr/once_trigger_time`。
3. 系统新增一条“立即执行实例”：`plan_trigger_time = now`，快照从当前定义拷贝。
4. **不入 delayed 队列**：实例落库后直接进入执行器执行（同步触发 `ExecutionChannelService`）。
5. 立即执行 **SHOULD** 建立旁路 SSE 连接：使用 `trace_id` 作为 `questionId/sender`，保障 Agent 通道回包可实时推送给用户端。
6. 旁路会话方案：可先建会话与问题，再调用立即执行；会话名可用任务名，且该会话 **MUST** 记 `conversation_type=2`。
7. 即时实例执行完成后，不影响周期任务后续自然调度。
8. 立即执行不改变任务定义启停状态；定义 `status=0`（暂停）时默认禁止立即执行（管理员可按开关放行）。

取消执行机制（MUST）：
1. 取消对象是“实例”，不是任务定义。
2. 当前实现仅允许实例执行人取消：`operator_user_id = schedule_task_instance.executor_user_id`。
3. `INIT/READY` 实例：允许取消，状态更新为 `CANCELLED`，并从 `delayed` 移除（若尚在 ZSet）。
4. `RUNNING` 实例：允许“标记取消”，置 `CANCELLED`（执行器若不支持中断，则按当前能力在安全点停止或自然结束）。
5. `SUCCESS/FAILED/CANCELLED` 终态实例不可重复取消。

### 11.2 任务执行（端到端）

与 **2.1 阶段 B/C** 一致：  
1. Lua 将到期实例自 `delayed` 迁入 `ready:stream`，实例 **INIT→READY**。  
2. Worker **CAS READY→RUNNING**；公司侧「进行中」**异步/Outbox**，不阻塞。  
3. **ExecutionChannelService + TaskHandler** 执行业务（通道见 **12.1.1**）。  
4. 按快照 **`push_type`** 投递。  
5. 回写终态；公司同步与重试/Cron 续约见 **4.2.4**、**5.3**。

#### 11.2.1 任务实例执行的会话构建规则（WebhookVo 对齐）

**来源会话 vs 结果会话（MUST 区分）**  
- 实例快照 `payload_json` 中若出现 `conversationId`（或 `conversation_id`），仅表示**创建/来源侧**关联会话（如 Agent 流程透传），**不得**作为本次调用的 `WebhookVo.conversationId` 复用。  
- 每次实例执行 **MUST** 新建 **1 个**任务**结果**会话；会话创建成功后，**MUST** 将新会话 ID 写入实例表 **`result_conversation_id`**。  
- 结果会话写入会话表时 **MUST** 标记 `conversation_type=2`；普通会话为 `1`，避免任务结果污染普通会话列表。

`payload_json` / 执行入参 -> `WebhookVo` 关键映射（参考 `ConversationChatChannelService.chatChannelWebhookConversation(webhookVo, userVo)`）：

| 来源 | WebhookVo 字段 | 要求 |
|---|---|---|
| 实例快照/上下文 | `boId` | **MUST**，对应执行用户（与 `executor_user_id` 一致；**类型映射 MUST 统一**，如 `String.valueOf(executor_user_id)`，禁止多实现各写一套） |
| 定义/数字人配置 | `code` | **MUST**，取实例快照 `digital_human_code`（或技能解析结果） |
| 定义/固定值 | `type` | **MUST**，消息类型（与现有接口约定一致） |
| 执行器 | `conversationId` | **MUST** 与 `payload_json` 内来源会话**脱钩**：执行前留空或生成新值，**禁止**复用 `payload_json` 中的旧 `conversationId` |
| 执行器 | `questionId` | **MUST** 与实例 `trace_id` 一致（`questionId = traceId`），保证链路追溯一致 |
| 实例快照 | `payload_json` 内原会话 | 仅作追溯；不参与本次 `WebhookVo.conversationId` |
| `payload_json` | `messages.title` | **MUST**，命名规则：`任务名称+yyyyMMdd` |
| `payload_json` | `messages.payload` | MAY，扩展透传 |
| `payload_json` | `msgInput` | SHOULD，建议包含 `functionCode`、业务参数等 |
| `payload_json` | `systemId` | MAY，未传走默认值 |
| `payload_json` / 缓存恢复 | `env` | **SHOULD**，优先由 `feedback_id` 对应缓存 `WebhookVo` 重建（与 `Zxh2Channel` 组参一致） |
| 请求上下文/执行器 | `ipAddress`、`reqUrl` | SHOULD，便于审计追踪 |
| 执行成功回写 | `result_conversation_id`（实例表） | **MUST**，与新建结果会话的 `conversationId` 一致 |

实现约束：
- **MUST**：从实例快照 `payload_json` 装配**本次**调用的 `WebhookVo` 时，**禁止**将其中**来源/创建侧**的 `conversationId`（或 `conversation_id`）**原样**赋给 `WebhookVo.conversationId`；**MUST** 先置空或显式生成新值后再进入对话入口。
- **MUST**：`WebhookVo.questionId = instance.trace_id`，来源侧 `questionId` **MUST NOT** 复用。
- **MUST**：`WebhookVo.systemId` 优先取实例快照 `system_id`，其次定义 `system_id`，最后再回退到 `payload_json.systemId` 或默认值。
- 执行器调用对话入口前必须完成上述字段组装，确保 `boId/code/type` 不为空；
- 每个实例仅创建一个**结果**会话；重试实例再建新会话，不复用上一次；  
- `result_conversation_id` 在会话成功创建后回写；失败则保持 NULL 并记录 `result_msg`；  
- “取消执行”后的实例不得再创建新会话。
- `messages.title` 按 `task_name + format(now,'yyyyMMdd')` 生成，避免与人工对话标题混淆。
- 若实例来源为 Agent 创建且携带 `feedback_id`，执行时 **SHOULD** 再次尝试按 `feedback_id` 补全 `env`（缓存命中优先），保证触发式问答参数与原会话一致。

#### 11.2.2 任务结果对话历史拉取（用户端 API）

**目标**：通过会话表 `conversation_type=2` 与实例表 `result_conversation_id` 关联，供执行人拉取**任务结果**会话的问答历史，并支持**按执行人**浏览可拉取结果的实例列表。

##### （1）按实例拉取单条历史消息

- **MUST** 入参含 `task_instance_id`；当前实现校验当前用户为 `executor_user_id`（仅执行人可访问该实例结果会话）。
- **MUST** 读取 `schedule_task_instance.result_conversation_id`；若为 NULL 则返回“尚未产生结果会话”或空历史。
- **MUST** 复用项目既有“按 `conversationId` 查询消息/历史”的读接口或 DAO；任务结果视图 **SHOULD** 增加 `conversation_type=2` 过滤条件。
- **SHOULD** 支持分页、按时间倒序、与 `trace_id` 关联排障。
- 当前实现接口：
  - 全量：`POST /api/portal/v1/schedule/task-record/instance/messages`
  - 分页：`POST /api/portal/v1/schedule/task-record/instance/messages/page`

建议路径（示例）：`GET /api/.../schedule/task-instance/{taskInstanceId}/result-conversation-messages`

##### （2）按执行人拉取“可查看结果”的实例列表

- **MUST** 默认以当前登录用户为执行人：`schedule_task_instance.executor_user_id = currentUserId`（**我的任务**口径）；管理员 **MAY** 传 `executorUserId` 代查并做强鉴权。
- **SHOULD** 列表列包含：`task_instance_id`、`task_def_id`、`任务名称`（联表定义或快照）、`status`、`plan_trigger_time/actual_trigger_time`、**`result_conversation_id`（有则展示，无则标明未产出结果会话）**、`trace_id`。
- **MUST** 单条历史仍走（1）：列表仅做导航与筛选项，不替代按 `conversationId` 的既有读能力；前端在选中某行后，用 `result_conversation_id` 或再次调（1）拉全量消息。
- **SHOULD** 支持分页、按 `plan_trigger_time` 倒序、按 `status` 过滤；仅看“已有结果会话”时加条件 **`result_conversation_id IS NOT NULL`**。
- **SHOULD** 为列表查询在实例表上建立组合索引，例如：`(executor_user_id, plan_trigger_time)`、必要时 `(executor_user_id, result_conversation_id)`（以实际 SQL 压测为准）。
- 当前实现接口：`POST /api/portal/v1/schedule/task-record/list/my-executed-instances`

建议路径（示例）：`GET /api/.../schedule/task-instance/my-executed-instances?hasResultOnly=true&page=&size=`

### 11.3 “我创建的任务”与“我的任务”

建议区分两个视图：

- **我创建的任务**：`created_by = currentUserId`
  - 用于任务资产管理（谁创建谁维护）；创建者可执行：修改、删除、暂停、恢复（即控制任务定义 `status` 启用/禁用）。
- **我的任务**：`executor_user_id = currentUserId`
  - 用于执行归属视图（谁负责谁跟进）；执行人可执行：立即执行、取消实例执行。

可支持“并集”筛选：`created_by = me OR executor_user_id = me`，并可按状态、技能、推送方式、企业维度过滤。

列表与查询约束（MUST）：
- 任务定义列表默认过滤 `is_deleted=0`；
- 管理端可提供“包含已删除”开关用于审计查询；
- 删除态任务仅可查看，不可操作（编辑/暂停/立即执行均禁用）。

### 11.4 我的任务执行记录、当次执行状态

#### 查询范围
- 仅展示当前用户有权限查看的实例（创建者、执行人、管理员）。
- 支持按 `task_def_id`、时间范围、状态、`trace_id` 检索。
- 需拉取**任务结果对话**时：先走 **11.2.2（2）** 按执行人列表，再点进 **11.2.2（1）** 或直接用 `result_conversation_id` 调既有消息查询。

#### 当次执行状态定义（建议前端展示）
- `INIT`：实例已创建，未入就绪队列
- `READY`：已到期，待执行器消费
- `RUNNING`：执行中
- `SUCCESS`：执行成功
- `FAILED`：执行失败（可查看错误信息与重试次数）
- `CANCELLED`：人工取消/任务删除导致取消

#### 详情字段（建议）
- 基础：`task_instance_id`、`task_def_id`、任务名称、执行人、技能、推送方式
- 结果会话：`result_conversation_id`（有值时可跳转结果历史，见 **11.2.2**）
- 描述：`task_desc_md`（Markdown 描述，前端按安全策略渲染）
- 时间：计划触发时间、开始时间、结束时间、耗时
- 结果：状态、`result_code`、`result_msg`
- 跟踪：`trace_id`、重试次数、worker 节点

### 11.5 交互流程图（列表与详情）

```mermaid
flowchart LR
    U[当前用户] --> A[查询我创建的任务]
    U --> B[查询我的任务]
    U --> C[查询我的执行记录]

    A --> A1[条件: created_by = me]
    B --> B1[条件: executor_user_id = me]
    C --> C1[条件: 创建者/执行人/管理员可见]

    A1 --> D[任务列表页]
    B1 --> D
    D --> E[任务详情]
    E --> F[实例记录列表]
    F --> G[实例详情]

    C1 --> F
    G --> H[展示状态 INIT/READY/RUNNING/SUCCESS/FAILED/CANCELLED]
    G --> I[展示 result_code/result_msg/trace_id/耗时]
```

## 12. 执行器详细设计

### 12.1 组件职责拆分

- `ScheduleExecuteService`：执行主流程编排（状态流转、超时控制、重试判定）
- `TaskHandlerRegistry`：按执行通道枚举注册具体 `TaskHandler`；通道由 `ExecutionChannelService` 依据实例快照解析
- `SkillTaskHandler`：根据 `skill_id` 生成业务内容
- `ExecutionChannelService`：执行通道决策（技能通道/数字人通道/业务接口通道；原“Router”职责，命名与 Spring 惯例一致）
- `SchedulePushService`：按 `push_type` 分发
  - `ChatPushAdapter`
  - `EmailPushAdapter`
- `ExecutionLogService`：记录每步日志与异常栈

### 12.1.1 执行器内部通道设计（细化）

#### 通道定义

- `AGENT_CHANNEL`：统一 Agent 执行通道（在处理器内按 `skill_id` 细分“技能执行/数字人执行”）
- 业务接口通道（`BIZ_API`）暂不纳入本期实现，后续按扩展章节新增

#### 路由规则（按优先级）

| 优先级 | 判定条件 | 执行通道 | 说明 |
|---|---|---|---|
| P1 | `execute_mode=AGENT` | `AGENT_CHANNEL` | 外层统一通道；内部再按 `skill_id`/`task_source`/`digital_human_code` 细分策略 |
| P2 | `execute_mode=BIZ_API` | `BIZ_API_CHANNEL` | 预留值，当前不进入主执行业务链路 |
| P3 | `execute_mode` 为空或非 `AGENT/BIZ_API` | `UNSUPPORTED` | 当前版本不执行业务，记录日志并进入人工/补偿队列 |

约束说明：
- 当前仅支持 Agent 链路；`BIZ_API` 属于预留扩展，不纳入本期执行链路。
- `AGENT_CHANNEL` 内部策略：
  - `skill_id` 非空：按技能执行（注入 `functionCode`）；
  - `skill_id` 为空：按数字人执行（优先实例/定义 `digital_human_code`，否则租户默认值）。
- 调度侧调用 `LLMChannel.webhookChatChannel(...)` 返回即记为“触发成功”；不等待模型最终消息完成。

#### 路由相关字段与配置（与 4.2 对齐）

- `execute_mode`、`task_source`、`digital_human_code` 等**表字段**见 **4.2**；租户级默认数字人编码 **SHOULD** 走 `ScheduleProperties`（或租户扩展表），**MAY** 与实例 `digital_human_code` 组合使用。

### 12.2 执行状态机（实例级）

`INIT -> READY -> RUNNING -> SUCCESS/FAILED/CANCELLED`

关键约束：
- 仅允许单向流转；
- 状态更新必须 CAS（`where id=? and status=?`）；
- 失败重试生成新实例，避免覆写历史记录。

### 12.3 并发模型与线程池

建议线程池分层：
- `dispatchPool`：只负责摘取/入队，线程数较小（2~4）
- `executePool`：真正执行任务，线程数按机器核数和下游吞吐配置（如 16~64）
- `pushPool`（可选）：投递层隔离，防止邮件或聊天网关抖动拖垮执行主链路

限流建议：
- 每租户并发上限；
- 每技能并发上限；
- 邮件通道 QPS 限流与失败熔断。

### 12.4 执行流程细化（伪时序）

1. `ready` 出队获得 `instanceId`
2. 加载实例快照（含 `execute_mode`/`task_source`/`digital_human_code`、`payload_json` 与 `groupId`/`enterpriseId` 等）
3. CAS 更新 RUNNING；失败则丢弃（已被其他节点处理）
4. `ExecutionChannelService.resolve(inst)` 按 **12.1.1** 表路由（输入均为实例快照字段）。
5. 按路由结果执行 `TaskHandler`
6. 按 `push_type` 调用 Push Adapter（仅当该任务需要消息投递）
7. 更新 SUCCESS/FAILED
8. 若失败且可重试 -> 生成重试实例
9. 若 Cron 任务 -> 生成下一周期实例

### 12.4.1 执行器时序图（微服务多实例）

```mermaid
sequenceDiagram
    participant D as Dispatcher
    participant R as Redis
    participant W1 as Worker-A
    participant W2 as Worker-B
    participant DB as MySQL
    participant S as Skill/业务服务
    participant P as Push网关

    D->>R: Lua摘取到期任务并移出 delayed
    D->>R: XADD ready:stream(taskInstanceId,statusSeq)
    W1->>R: XREADGROUP 获取消息
    W2->>R: XREADGROUP 获取消息(并发消费组)
    W1->>DB: CAS更新 READY->RUNNING
    W2->>DB: CAS更新 READY->RUNNING
    DB-->>W1: 1(抢占成功)
    DB-->>W2: 0(抢占失败)
    W2-->>W2: 放弃执行
    W1->>S: 执行任务并生成内容
    W1->>P: 按push_type投递(携带幂等键taskInstanceId)
    P-->>W1: 投递结果
    W1->>DB: 回写SUCCESS/FAILED
    W1->>R: XACK 确认消费
    W1->>DB: 需要时创建重试/下一周期实例
```

### 12.5 失败分类与重试策略

- **可重试失败**：网络超时、下游 5xx、临时限流
- **不可重试失败**：参数非法、技能不存在、权限不足

重试策略建议：
- 指数退避或固定序列（`5s,30s,120s`）
- 最大重试次数可按任务单独配置
- 到达上限后标记 FAILED 并告警

### 12.6 可观测性埋点（执行器重点）

- 任务总量、成功量、失败量、重试量
- 各 `execute_mode`、`task_type` 与 `push_type` 成功率
- 外部依赖耗时（技能服务、聊天网关、邮件网关）
- 执行队列积压与 oldest message age
- 单任务链路日志按 `trace_id` 贯通
- 公司工作任务同步成功率、同步延迟、失败重试次数
- Stream PEL（Pending Entries List）大小、回收成功率、超阈值投递次数

### 12.6.1 SSE 通道合并与任务执行推送

> **2026-07-06 代码核对**：**不存在** `SseEmitterBypassServer`。BYPASS 与 CHAT_BOT 共用 `SseEmitterServer`（`SseChannelRegistry` 映射）；ASYNC 使用 `SseEmitterAsyncServer`。推送已统一经 `SsePushServiceImpl`。

**历史方案目标**（部分已实现，部分仍为规划）：

现状（代码层，2026-07-06）：
- `SseEmitterServer` 承载 CHAT_BOT 与 BYPASS；`SseEmitterAsyncServer` 承载 ASYNC；
- `SseChannelRegistry` 按 `SSEChannel` 映射 emitter 容器与 topic 前缀；
- `SsePushServiceImpl` 已统一「直连 emitter → 失败降级 Redis」；
- 监听器 `LLMMessageListener` / `LLMMessageAsyncListener` / Bypass 相关逻辑仍分散。

合并目标（规划，MUST）：
1. 统一为单一 Hub 或 `SseEmitterManager`，按 `SSEChannel` 管理连接容器、topic 前缀与 listener 绑定；
2. ~~`SseEmitterBypassServer` 不再保留~~ — **当前即无此类**；旁路仅 `SSEChannel.BYPASS` 枚举 + 同一 Server；
3. 任务执行链路统一使用 `trace_id` 作为 SSE `targetId`（`ScheduleTaskSseNotifier` 等已部分使用）；
4. push 侧继续经 `SsePushService`，避免新增静态 map 分支。

统一模型（建议）：
- Key：`targetId = questionId = trace_id`
- Topic：`{channelPrefix}{targetId}`
- 连接容器：`Map<SSEChannel, Map<String,SseEmitter>>`
- 监听器映射：`Map<SSEChannel, MessageListener<PublishDTO>>`
- 本实例 listenerId 映射：`Map<SSEChannel, Map<String,Integer>>`

任务执行推送流程（立即执行，MUST）：
1. 创建立即执行实例并生成 `trace_id`；
2. 组装执行会话（`conversation_type=2`），令 `questionId=trace_id`；
3. 建立 SSE 连接（旁路优先：`SSEChannel.BYPASS`），`sender=questionId`；
4. 执行器触发 `webhookChatChannel`；
5. 回调事件通过统一 `SsePushService` 推送到 `{channelPrefix + trace_id}`；
6. `FINISH` 事件后关闭 emitter，回收 listener 引用。

兼容策略（MUST）：
- 保留 `/api/sse/v1/channels/bypass/stream` 与 `/api/con/bypass/v1/webhooks/rest/webhook` 路径，不改客户端接入方式；
- 上述旁路入口内部统一委托 `SseEmitterServer` 建连，topic 前缀收敛为 `chat_bot_llm_sse_channel:`；
- `SSEChannel.BYPASS` 在推送侧仍可保留枚举值，但路由与 `CHAT_BOT` 指向同一 emitter 容器与 topic 前缀（逻辑等价）。

复测要点（MUST）：
- 同一 `targetId` 重复连接会踢旧连并建立新连；
- 连接完成/超时/异常均会回收本实例 listenerId，避免 topic 监听泄漏；
- `SsePushService` 在本地直推失败时可降级 Redis publish；
- BYPASS 与 CHAT_BOT 仅通道前缀不同，消息协议（`ChatChannelEvent`）保持一致；
- 定时任务/立即执行链路都遵循 `questionId = trace_id`，日志可按 `trace_id` 串联。

### 12.7 公司工作任务模块同步机制

#### 同步动作

1. **实例创建同步**：实例创建后调用公司工作任务“创建接口”，写入 `company_work_task_id`。
2. **运行中同步**：实例状态变为 RUNNING 后调用“进行中接口”。
3. **完成态同步**：实例进入 SUCCESS/FAILED/CANCELLED 后调用“完成/取消接口”。

#### 可靠性策略

- 采用 Outbox/补偿任务机制：同步请求失败先落库（或消息表），异步重试；
- 重试采用指数退避，超过阈值进入人工处理队列；
- 同步接口调用携带幂等键：`taskInstanceId + targetStatus + statusSeq`，避免重复更新。
- 对端按 `statusSeq` 做顺序控制：仅当新序列大于当前序列时更新状态，防止乱序覆盖终态。
- “创建公司任务”接口幂等键固定使用 `taskInstanceId`，若重复请求应返回同一 `company_work_task_id`。
- 当前代码状态：Outbox 回放入口已保留，受 `chatbot.schedule.company-sync-client-enabled` 控制；默认 `false` 时不执行真实同步客户端分支。

#### 同步流程图

```mermaid
flowchart TD
    A[实例创建 INIT] --> B[调用公司任务创建接口]
    B -->|成功| C[回填 company_work_task_id]
    B -->|失败| D[标记 company_sync_status=失败]
    D --> E[补偿任务重试]

    C --> F[实例进入 RUNNING]
    F --> G[同步状态: 进行中]
    G --> H[实例结束 SUCCESS/FAILED/CANCELLED]
    H --> I[同步状态: 完成/异常/取消]
    I --> J[更新同步结果]
```

### 12.8 Java 伪代码模板（Dispatcher / Worker / Sync补偿）

以下伪代码与 **§2.1、§2.2、§5.3、§7.2.1** 一致：**DB 为状态权威**；公司同步 **走 Outbox**，不在执行热路径同步阻塞 HTTP。

```java
// Dispatcher：Lua 原子 delayed -> ready:stream 后，批量 INIT→READY（§2.2.2 阶段 B）
public List<Long> dispatchDueTasks(long nowTs, int batchSize) {
    List<Long> instanceIds = redisLua.moveDueToReadyStream(nowTs, batchSize);
    if (instanceIds.isEmpty()) {
        return instanceIds;
    }
    try {
        taskInstanceDao.batchMarkReady(instanceIds, nowTs);
    } catch (Exception e) {
        // MUST：告警 + 指标；SHOULD：立即重试 batchMarkReady 或异步补偿，避免长期「Stream 已入队、DB 仍 INIT」（§2.2.3 #1）
        metrics.dispatchMarkReadyFailed(instanceIds.size());
        throw e;
    }
    return instanceIds;
}
```

```java
// Worker：XREADGROUP 后抢占执行权；对齐 §2.2.3 #1（INIT 修复）、§5.3.1、§7.2.1
public void consumeAndExecute(StreamMessage msg) {
    Long instanceId = msg.getTaskInstanceId();
    ScheduleTaskInstance inst = taskInstanceDao.selectById(instanceId);
    if (inst == null) {
        redisStreamClient.xack(msg);
        return;
    }
    if (inst.isTerminal()) {
        redisStreamClient.xack(msg);
        return;
    }

    int acquired = casReadyToRunning(instanceId);
    if (acquired == 0 && inst.getStatus() == INIT) {
        // 修复：Lua 已成功 XADD，但 batchMarkReady 未落库（§2.2.3 #1 / §2.2.5）
        int repaired = taskInstanceDao.casUpdateStatus(instanceId, INIT, READY, now());
        if (repaired == 1) {
            acquired = casReadyToRunning(instanceId);
        }
    }
    if (acquired == 0) {
        inst = taskInstanceDao.selectById(instanceId);
        if (inst.isTerminal()) {
            redisStreamClient.xack(msg);
            return;
        }
        if (inst.getStatus() == RUNNING) {
            // 他节点已抢占，或 PEL 回收见 §7.2.1：不得再次执行业务，仅确认消息
            redisStreamClient.xack(msg);
            return;
        }
        if (inst.getStatus() == READY) {
            // 他节点已先得 RUNNING；本消息为重复投递
            redisStreamClient.xack(msg);
            return;
        }
        // 仍为 INIT 且修复失败：不 XACK，留待 PEL 回收或巡检（§2.2.3 #1）
        metrics.workerRepairInitFailed(instanceId);
        return;
    }

    inst = taskInstanceDao.selectById(instanceId);
    try {
        companyTaskSyncService.enqueueInProgress(inst); // Outbox，异步（§5.3、§4.2.4）
        executionChannelService.execute(inst);
        schedulePushService.deliverIfNeeded(inst);       // 按快照 push_type；若已并入 execute 可省略（§5.3）
        taskInstanceDao.markSuccess(instanceId, now());
        companyTaskSyncService.enqueueTerminal(inst, COMPLETED);
        redisStreamClient.xack(msg);
    } catch (NonRetryableException ex) {
        taskInstanceDao.markFailed(instanceId, ex, now());
        companyTaskSyncService.enqueueTerminal(inst, FAILED);
        redisStreamClient.xack(msg);
    } catch (RetryableException ex) {
        taskInstanceDao.markFailed(instanceId, ex, now());
        companyTaskSyncService.enqueueTerminal(inst, FAILED);
        scheduleRetryIfNeeded(inst);
        redisStreamClient.xack(msg);
    }
}

private int casReadyToRunning(Long instanceId) {
    return taskInstanceDao.casUpdateStatus(instanceId, READY, RUNNING, now());
}
```

```java
// PEL 回收消费者（可与主 Worker 同组不同逻辑，或独立 consumer）：§7.2.1
public void consumeReclaimedMessage(StreamMessage msg) {
    Long instanceId = msg.getTaskInstanceId();
    ScheduleTaskInstance inst = taskInstanceDao.selectById(instanceId);
    if (inst == null || inst.isTerminal()) {
        redisStreamClient.xack(msg);
        return;
    }
    if (inst.getStatus() == RUNNING) {
        // 上次 Worker 已 CAS 成功但崩溃：MUST 不重执行业务；交 RunningRecoverJob 统一处理并由其决定确认策略
        runningRecoverJob.handleOrAck(instanceId, msg);
        return;
    }
    // READY / INIT：走与主消费相同的抢占与修复逻辑
    consumeAndExecute(msg);
}
```

```java
// Sync 补偿：Outbox 重放（§4.2.4、§12.7）
public void replayCompanySyncOutbox() {
    List<OutboxRecord> records = outboxDao.listRetryable(200);
    for (OutboxRecord r : records) {
        try {
            companyTaskApi.syncStatus(
                r.getCompanyWorkTaskId(),
                r.getTargetStatus(),
                r.getStatusSeq(),
                r.getIdempotencyKey()
            );
            outboxDao.markSuccess(r.getId());
        } catch (Exception ex) {
            outboxDao.markRetry(r.getId(), ex.getMessage());
        }
    }
}
```

### 12.9 状态迁移矩阵（含操作者/权限）

| From | To | 触发者 | 权限要求 | 说明 |
|---|---|---|---|---|
| INIT | READY | Dispatcher | 系统任务 | 入就绪队列 |
| READY | RUNNING | Worker | 系统任务 | CAS 抢占成功后 |
| RUNNING | SUCCESS | Worker | 系统任务 | 执行成功 |
| RUNNING | FAILED | Worker | 系统任务 | 执行失败且达到终态 |
| READY | CANCELLED | 执行人 | 执行归属权限 | 尚未执行可直接取消 |
| RUNNING | CANCELLED | 执行人 | 执行归属权限 | 标记取消，是否中断取决于执行器能力 |
| FAILED | INIT（新实例） | 系统补偿任务 | 系统任务 | 仅在重试策略允许时创建新实例并入队；原 FAILED 实例保持终态 |
| 任意非终态 | 任意非法状态 | 任意 | 拒绝 | DB CAS 防止非法跃迁 |

## 13. 与 Quartz/纯DB轮询/现有 job-center 对比

- 相比 Quartz：本方案对业务侧可控性更高、分布式抢占更轻量。
- 相比纯 DB 轮询：显著降低数据库压力，触发延迟更低。
- 相比仅依赖 job-center：本方案更适合“高频短任务 + 业务动态参数 + 对话场景驱动”。

建议策略：
- 平台级固定任务继续可放在 job-center。
- 业务动态任务（用户触发、会话触发、策略触发）优先走 Redis 调度中心。

## 14. 分阶段实施计划

### 阶段1（主链路落地，1~2 周）
- 建表（任务定义/实例/Outbox）与索引
- 实现 ZSet 到 Stream 的 Lua 原子迁移
- 实现 Stream Consumer Group 消费、CAS 抢占、XACK
- 提供创建/编辑/暂停/删除/查询 API、立即执行/取消执行实例 API、**任务结果对话历史**查询 API（单实例 + **按执行人列表**，见 **11.2.2**），以及“我创建的任务、我的任务”列表

### 阶段2（一致性增强，1~2 周）
- 引入 Cron 周期任务自动续约与重试实例策略
- 增加执行超时恢复、`XPENDING/XAUTOCLAIM` 回收与死信策略
- 接入“执行记录 + 当次状态”查询
- 完成公司任务同步的 `statusSeq` 顺序控制与 Outbox 补偿

### 阶段3（治理自动化，1~2 周）
- 完成 Stream 参数调优（回收、死信阈值、消费并发）
- 完成故障回补闭环与人工补偿入口
- 灰度上线并压测（QPS、延迟、失败注入）
- 落地 CI 自动门禁与 SLO 告警分级

> 执行治理说明：本节仅保留“可执行计划 + 代码生成 + 验收门禁”。详细周排期、角色分工与风险措施已并入第 16 节基线方案，避免双份描述。

### 14.5 代码生成计划（按产物拆解）

#### 14.5.1 代码目录与文件清单（目标产物）

以 `core/src/main/java/com/nxin/chatbot/schedule/` 为根，分批生成以下代码：

- `domain`
  - `ScheduleTaskDef.java`
  - `ScheduleTaskInstance.java`
  - `TaskStatusEnum.java`
  - `PushTypeEnum.java`
  - `ExecuteModeEnum.java`
  - `TaskSourceEnum.java`
  - `ExecutionChannelEnum.java`
  - `CompanySyncStatusEnum.java`
- `dao`
  - `ScheduleTaskDefDao.java`
  - `ScheduleTaskInstanceDao.java`
  - `ScheduleOutboxDao.java`
- `service`
  - `ScheduleTaskService.java`
  - `ScheduleDispatchService.java`
  - `ScheduleExecuteService.java`
  - `ExecutionChannelService.java`
  - `CompanyTaskSyncService.java`
- `service/impl`（参考 `llm` 目录结构，接口与实现分离）
  - `ScheduleTaskServiceImpl.java`
  - `ScheduleDispatchServiceImpl.java`
  - `ScheduleExecuteServiceImpl.java`
  - `ExecutionChannelServiceImpl.java`
  - `CompanyTaskSyncServiceImpl.java`
- `service/handler`
  - `TaskHandler.java`
- `service/handler/impl`（参考接口实现分离风格）
  - `AgentTaskHandler.java`（统一 Agent 通道；内部按 `skill_id` 分技能/数字人策略）
  - `BizApiTaskHandler.java`
- `job`
  - `DelayedScanJob.java`
  - `PendingReclaimJob.java`
  - `OutboxReplayJob.java`
  - `RunningRecoverJob.java`
- `controller`
  - `ScheduleTaskController.java`
  - `ScheduleTaskRecordController.java`
- `config`
  - `ScheduleProperties.java`
  - `ScheduleStreamConfig.java`

SQL 产物（放 `docs/sql/sqlupdate/<年>/`）：
- `2026-04-21-schedule-core-tables.sql`
- `2026-04-21-schedule-indexes.sql`
- `2026-04-21-schedule-migration.sql`

测试产物（放 `core/src/test/java/com/nxin/chatbot/schedule/`）：
- `ScheduleDispatchServiceTest.java`
- `ScheduleExecuteServiceTest.java`
- `ExecutionChannelServiceTest.java`
- `CompanyTaskSyncServiceTest.java`
- `ScheduleStreamConsumeIntegrationTest.java`
- `ScheduleFailoverIntegrationTest.java`

#### 14.5.2 生成顺序（必须按依赖）

1. 先生成 `domain + dao + sql`（保证编译基础）。
2. 再生成 `service` 核心（调度、执行、路由、同步）。
3. 再生成 `handler + job`（可运行链路）。
4. 最后生成 `controller + dto + mapper`（对外接口层）。
5. 每一步完成后立即补对应单测，禁止“先堆代码后补测试”。

#### 14.5.3 每模块代码完成定义（Definition of Done）

- 编译通过：`core` 模块无编译错误。
- 单测通过：新增模块单测覆盖主流程与异常分支。
- 日志完整：关键路径必须有 `trace_id`、`taskInstanceId`。
- 幂等生效：重复调用不产生重复副作用。
- 配置可控：关键参数走 `ScheduleProperties`，支持 Apollo 覆盖。

#### 14.5.4 代码评审门禁（PR Checklist）

- 是否遵循状态机合法迁移与 CAS 更新？
- 是否所有外部调用都带幂等键？
- 是否在“可安全闭环”的消费分支均正确 `XACK`（成功、已终态、已被他节点抢占等），且不存在“先 ACK 后执行”？
- 是否回收任务再次经过 CAS 判定？
- 是否覆盖 `execute_mode` 预留值（如 `BIZ_API`）的“不执行主链路”保护逻辑？
- 是否补齐单元测试与必要集成测试？

### 14.6 复查验收计划（按阶段门禁）

#### 14.6.1 开发完成复查（Dev Self-Check）

每个模块提交前完成：
- 本地单测通过；
- 关键日志与指标可观测；
- 异常分支可复现（超时、重试、幂等冲突）；
- 代码审查清单逐项打勾。

#### 14.6.2 联调验收（QA + 前后端）

按用例集执行：
- 创建/编辑/暂停/删除任务全链路；立即执行与取消执行实例链路；任务结果会话 `result_conversation_id` 回写；**单实例历史拉取**与**按执行人实例列表**联调；
- 我创建的任务、我的任务、执行记录查询；
- 四类执行通道命中正确；
- 公司任务状态同步（创建/进行中/完成/失败）一致。

输出：联调用例报告、缺陷清单、修复回归记录。

#### 14.6.3 稳定性验收（压测 + 故障注入）

必须覆盖：
- 多实例并发消费（重复执行率应为 0）；
- 节点宕机恢复（Pending 回收后可继续执行）；
- 下游慢调用与失败重试；
- 外部同步乱序注入（`statusSeq` 不回退）。

输出：压测报告（吞吐/延迟/P95/P99）、故障注入报告、容量建议。

#### 14.6.4 灰度与上线验收（SRE Gate）

灰度阶段门禁：
- 告警正常（失败率、PEL、同步失败率）；
- 无 P1/P2 缺陷；
- 回滚脚本可演练成功。

上线后一周复查：
- 每日检查核心指标趋势；
- 每日抽样核对公司任务状态一致性；
- 周报输出“问题-修复-预防”闭环。

#### 14.6.5 最终签收标准（Go/No-Go）

满足以下全部条件才可签收：
- 第 15 节验收标准全部达标；
- 14.5 产物清单全部交付并归档；
- 14.6 各阶段报告齐全；
- 关键链路可回放（日志+trace）且可审计。

### 14.7 代码生成质量门禁清单（PR 模板版）

> 用法：每个与定时任务相关的 PR 必须附此清单，未全部满足不得合并。

#### A. 设计一致性门禁（必选）

- [ ] 字段与枚举命名与方案一致（`taskInstanceId/status/traceId/statusSeq`）。
- [ ] `execute_mode` 非 `AGENT` 时，已实现“预留值保护”（不进入执行主链路）。
- [ ] 状态迁移仅允许矩阵内路径，非法迁移明确拒绝并记录日志。
- [ ] 任务实例快照字段（`payload_json`、执行人、渠道）创建时完整拷贝。

#### B. 并发与幂等门禁（必选）

- [ ] 状态更新全部使用 CAS（`where id=? and status=?`），无直接覆盖写。
- [ ] Stream 消费主流程遵循“`XREADGROUP -> CAS/修复判定 -> 执行(如获执行权) -> 可安全闭环后 XACK`”，并覆盖 `INIT` 修复分支。
- [ ] 回收流程（`XPENDING/XAUTOCLAIM`）回收后再次走 CAS。
- [ ] 对外调用统一携带幂等键（最少 `taskInstanceId`，同步场景含 `statusSeq`）。
- [ ] 公司任务同步实现顺序控制（仅接受更大 `statusSeq`）。

#### C. 异常与补偿门禁（必选）

- [ ] 可重试失败与不可重试失败分类清晰，分支行为不同。
- [ ] Outbox/补偿任务可重放，失败会进入重试或人工队列。
- [ ] 外部接口超时、5xx、限流场景均有降级/重试策略。
- [ ] 运行中任务崩溃恢复路径可触发并验证通过。

#### D. 测试门禁（必选）

- [ ] 单元测试覆盖正常、异常、边界输入（含 `execute_mode` 预留值保护分支）。
- [ ] 集成测试覆盖多实例并发消费与唯一执行。
- [ ] 故障注入测试覆盖：Worker 宕机、消息回收、外部同步乱序。
- [ ] 回归测试覆盖“我创建的任务/我的任务/执行记录”查询链路。

#### E. 可观测与运维门禁（必选）

- [ ] 关键日志字段齐全：`taskInstanceId`、`traceId`、`channel`、`status`。
- [ ] 指标齐全：成功率、失败率、重试次数、PEL、同步成功率/延迟。
- [ ] 告警规则已配置并验证可触发（至少一条演练记录）。
- [ ] 回滚方案与开关降级方案可执行并演练通过。

#### F. 交付物门禁（必选）

- [ ] SQL 脚本、接口文档、配置说明与代码版本一致。
- [ ] 新增配置项有默认值、说明和环境差异说明。
- [ ] 变更说明包含影响范围、风险点、验证结果。
- [ ] PR 中附本清单勾选结果与测试报告链接。

## 15. 验收标准

- 调度准确性：触发偏差 <= 300ms（P95）
- 稳定性：多实例下无重复触发（业务幂等校验通过）
- 可恢复性：单节点故障后 1 分钟内自动恢复消费
- 可观测性：关键指标齐全且可告警
- 可运营性：支持“我创建的任务/我的任务/我的执行记录”全链路查询

## 16. 最优解基线实施方案（设计阶段定版）

### 16.1 方案定位

本章节内容不再作为“后续可选优化”，而是当前方案设计阶段的**定版基线**，第 14 节实施计划默认按本章节执行。

### 16.2 优化目标

- 可靠性上限：默认“不丢任务、不重复执行、可回放恢复”。
- 复杂度下限：去除兼容分支，统一一条生产主链路。
- 运维效率最大化：指标驱动扩缩容与自动化处置。

### 16.3 三阶段实施原则（精简）

- **阶段A：可靠性收敛**  
  Stream 单主链路、ACK 规范、DLQ 与回收参数固化。
- **阶段B：一致性增强**  
  状态机中心化、`statusSeq` 顺序控制、Outbox 补偿与巡检。
- **阶段C：治理自动化**  
  CI 门禁、SLO 告警分级、自动扩缩容与灰度回滚闭环。

对应的代码清单与验收门禁请以第 14.5~14.7 节为准，避免重复维护两套实施描述。

### 16.6 发布策略

- 小流量灰度（5% -> 20% -> 50% -> 100%）
- 每个阶段至少观察 3 天核心指标后再扩容
- 任一核心指标触发红线立即回滚至上阶段稳定版本

### 16.7 退出条件（达成即收敛）

满足以下条件可判定 V2 完成：
- 连续 30 天无重复执行与任务丢失事件；
- 外部状态乱序导致回退事件为 0；
- 所有 PR 均通过自动门禁且无人工豁免；
- 关键 SLO 指标稳定达标。

## 17. 结论

在当前项目技术栈下，采用“Redis ZSet 调度 + MySQL 持久化 + 执行器分层 + 状态机防重”的方案是最平衡的选择：实现成本可控、性能与扩展性较好，并且可与现有 job-center 体系平滑共存，适合作为 `agenticorcha-console-service` 的统一定时任务底座。

## 18. Cursor 最小生成提示词（硬规则）

> 用途：将以下文本作为 Cursor 生成代码时的固定约束，降低实现分叉。  
> 范围：`core/src/main/java/com/nxin/chatbot/schedule/` 及相关 SQL/测试代码。

### 18.1 生成前置约束（复制给 Cursor）

1. 严格按本文 **2.1 核心流程** 与 **2.2 交互约束** 生成，冲突时以 **2.2.3** 为准。
2. 任务状态权威在 MySQL；Redis 仅用于 `delayed`（时间索引）和 `ready:stream`（传输队列），不得在 Redis 存业务状态真值。
3. 执行通道路由只读实例快照字段：`execute_mode`、`skill_id`、`task_source`、`digital_human_code`；外层通道当前统一为 `AGENT_CHANNEL`（内部再细分策略）；`task_type` 仅用于分类和监控。
4. `execute_mode` 当前仅实现 `AGENT`；`BIZ_API` 为预留值，创建/更新可落库，但执行链路必须做“暂不支持”保护。
5. 调度阶段必须使用 Lua 原子完成 `ZREM delayed` + `XADD ready:stream`；禁止应用层二次补 `XADD`。
6. Worker 主链路必须遵循：`XREADGROUP -> CAS/修复判定 -> 执行(获执行权) -> 可安全闭环后 XACK`。
7. CAS 失败时必须按状态分支处理：终态/RUNNING/READY 可 `XACK`；若为 INIT，先尝试 `INIT->READY` 修复并重试 CAS；修复失败不得直接 `XACK`。
8. PEL 回收时若实例状态为 RUNNING，禁止重执行业务，交 `RunningRecoverJob` 处理；READY/INIT 才走抢占与修复流程。
9. 重试必须创建新实例（INIT）并入队；原 FAILED 实例保持终态，禁止原地改回 READY。
10. 公司侧同步必须走 Outbox（`enqueueInProgress`/`enqueueTerminal`）；同步失败不得回滚本地终态。
11. 所有外部调用必须携带幂等键（至少 `taskInstanceId`；公司同步含 `statusSeq`）。
12. 生产环境只允许 Stream 主链路；`chatbot:schedule:ready` List 仅调试可用，生产不得并行写。
13. 创建任务时 `execute_mode` 未传则按 `AGENT`；执行时**新建**任务结果会话，ID 写入实例表 `result_conversation_id`，**禁止**复用 `payload_json` 内来源 `conversationId` 作为本次 `WebhookVo.conversationId`；调度链路调用 `webhookChatChannel` 返回即视为“触发成功”。
14. 任务结果历史通过实例 `result_conversation_id` 关联既有会话消息查询；会话表允许新增 `conversation_type` 且任务会话必须标记 `2`，普通会话为 `1`。
15. 问题追溯标识统一：`WebhookVo.questionId = schedule_task_instance.trace_id`；实例层不新增 `execute_question_id`、`execute_conversation_id`，仅保留 `trace_id` 与 `result_conversation_id`。

### 18.2 代码产出要求（强制）

- 必须同时生成接口与实现：`service` + `service/impl`，并保持命名一致（如 `ExecutionChannelService` / `ExecutionChannelServiceImpl`）。
- 必须补齐核心单测：
  - `INIT` 修复分支（Lua 成功但 DB 未 READY）；
  - PEL 回收分支（RUNNING 不重执行业务）；
  - `execute_mode` 预留值保护分支（如 `BIZ_API` 不进入执行主链路）；
  - 重试创建新实例分支。
  - 任务结果会话创建与 `result_conversation_id` 回写；来源会话 ID 与执行会话 ID 不混用。
- 必须输出关键日志字段：`taskInstanceId`、`traceId`、`status`、`channel`、`deliveryCount`。

### 18.3 禁止生成的实现（反例约束）

- 禁止“先 `XACK` 再执行业务”。
- 禁止“`task_type` 决定执行通道”。
- 禁止“FAILED 原地改回 READY”。
- 禁止“同步公司侧失败后把本地 SUCCESS/FAILED 回滚”。