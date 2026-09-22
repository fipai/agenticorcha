# Conversation 对话封装优化方案

## 1. 背景与目标

当前对话链路在 `conversation`、`mall`、`sse`、`llm` 多个模块中实现，功能完整，但存在多处重复实现和边界分散问题。  
本方案目标是：在不影响线上能力的前提下，统一封装、减少重复、降低维护成本并提升扩展性。

核心目标：

- 统一 Controller 入口逻辑，减少 CAS 与商城双通道重复代码
- 统一 SSE 连接与消息推送封装，减少多套 Server/Listener 重复
- 梳理会话服务层职责边界，提取公共能力
- 保持对外 API 向后兼容（路径与返回结构不破坏）

---

## 2. 现状问题

### 2.1 Controller 重复

- `ConversationChatChannelController` 与 `ExConversationChatChannelController` 业务基本一致，仅认证来源不同
- `ChatMessageChatChannelController` 与 `ExChatMessageChatChannelController` 接口基本一致，仅路径与登录校验细节不同
- `PortalChatMessageChatChannelController` 与消息管理能力部分重叠

### 2.2 SSE 组件（2026-07-06 核对）

- `SseEmitterServer`：承载 **CHAT_BOT** 与 **BYPASS** 连接（**不存在** `SseEmitterBypassServer` 类）
- `SseEmitterAsyncServer`：承载 **ASYNC** 连接
- `LLMMessageListener`、`LLMMessageAsyncListener`、`LLMMessageBypassListener` 逻辑高度相似（Bypass 相关逻辑亦在 `AbstractChannel` / `AsyncLLMServiceImpl` 中）

### 2.3 推送逻辑分散

- 直连 emitter 与 Redis 发布的分支在多个类中重复实现
- FINISH 收尾与异常处理策略不完全一致

### 2.4 服务层公共逻辑重复

- 问题文本构建（如 `getQuestion`）在多个 service impl 中重复
- `conversationId`/`questionId` 生成逻辑分散
- 敏感词拦截后的回复流程有可收敛空间

---

## 3. 设计原则

- 兼容优先：先不改变外部路径与协议，再做内部收敛
- 最小改动分阶段：先收敛重复，再做结构升级
- 单一职责：认证、会话编排、SSE 推送、模型回调分别归位
- 可观测：每阶段都有日志与指标可验证

---

## 4. 优化方案总览

### 方案 A（P0）：Controller 收敛（低风险高收益）

1. 统一登录用户获取入口为 `BaseController.getLoginUser(HttpServletRequest)`
2. 将 CAS/商城两套对话 Controller 收敛为一套（支持双路径映射）
3. 将 CAS/商城两套消息管理 Controller 收敛为一套（支持双路径映射）
4. 未登录返回统一为 `code=10011`、`msg=未登录`

预期收益：

- 删除重复代码约 150~250 行
- 新功能只改一处 Controller
- 降低线上行为差异风险

---

### 方案 B（P1）：SSE 连接管理统一

引入统一管理器：`SseEmitterManager`（**规划项，尚未实现**；当前已有 `SseChannelRegistry` 映射 CHAT_BOT/BYPASS → `SseEmitterServer`、ASYNC → `SseEmitterAsyncServer`）。

统一抽象维度：

- `SSEChannel`（`CHAT_BOT`、`BYPASS`、`ASYNC`）
- `targetId`（`questionId` / `boId`）
- `topicPrefix`
- `timeoutMs`

能力接口建议：

- `connect(channel, targetId, webhookVo)`
- `getEmitter(channel, targetId)`
- `removeEmitter(channel, targetId)`
- `publishOrDirectPush(channel, targetId, event)`

预期收益：

- 替代 3 套 emitter server 的重复连接逻辑
- 统一连接生命周期管理（建立、发送、超时、关闭）

---

### 方案 C（P1）：Listener 与推送出口统一

统一消息监听与推送出口：

1. 引入 `SsePushService`
2. 将“直连 emitter 优先，失败再 Redis”逻辑收敛到单入口
3. 统一 FINISH 事件处理和异常日志格式

预期收益：

- 发送策略一致，减少边缘场景漏处理
- 更方便做链路埋点（发送成功率、重试率、延迟）

---

### 方案 D（P2）：Conversation Service 公共能力提取

建议提取以下公共组件：

- `ConversationIdGenerator`：`questionId`/`conversationId` 生成
- `QuestionBuilder`：问题构建逻辑（包含 title/payload 兼容）
- `ConversationValidationService`：参数与业务规则校验
- `SensitiveReplyOrchestrator`：敏感词命中后的统一回复编排

预期收益：

- ServiceImpl 职责更清晰
- 新增渠道时复用基础流程，减少复制粘贴

---

## 5. 目标架构（简化）

```text
Controller (统一路径映射)
  -> Auth Context (CAS 或 MallFilter 注入 UserVo)
  -> Conversation Orchestrator Service
       -> Session/History Service
       -> LLMChannelFactory
       -> SsePushService
            -> SseEmitterManager (直连)
            -> MsgSendService (Redis Pub/Sub)
```

---

## 6. 分阶段实施计划

### 阶段 1（1~2 天）✅ 已完成（2026-03-03）

- [x] 收敛 `ConversationChatChannelController` + `ExConversationChatChannelController`
  - `ConversationChatChannelController` 新增 `/api/ex/chat/v1/` 双路径映射
  - 统一用 `getLoginUser(request)` 获取用户，ex 路径要求用户非空
  - 删除 `ExConversationChatChannelController.java`
- [x] 收敛 `ChatMessageChatChannelController` + `ExChatMessageChatChannelController`
  - 新增 `/api/ex/v1/message/channel/` 双路径映射
  - 统一 null 守卫，统一返回 `Constants.UN_LOGIN_CODE`
  - 删除 `ExChatMessageChatChannelController.java`
- 不改 service 逻辑，不改外部协议 ✅

交付物：

- 合并后的 Controller 代码（删除 2 个重复文件，减少约 150 行）
- 回归清单（对话、会话列表、消息列表、会话创建/删除/已读）

### 阶段 2（2~3 天）✅ 已完成（2026-03-03）P1 推送出口收敛

- [x] 引入 `SsePushService`（`sse/service/SsePushService.java`）
  - 统一接口：`push(SSEChannel, targetId, ChatChannelEvent)`
  - 策略：优先直连本实例 emitter，失败/不在线降级 Redis Pub/Sub
  - 实现：`SsePushServiceImpl`，按 channel 分派到对应 `onlineUserEmitters` 和 topicPrefix
- [x] 更新 `AbstractChannel`：`sendSSEMessageByChannel` / `sendSSEMessageByChannel2` 替换为 `ssePushService.push`，删除约 60 行重复代码
- [x] 更新 `AsyncLLMServiceImpl`：`sendChatChannelMessage` 末尾的重复推送分支（约 50 行）替换为 `ssePushService.push`，ASYNC_REPLY 使用 boId 作为 targetId

> SseEmitterServer / Listener 结构保持不变（低风险），可在后续独立迭代。

交付物：

- `SsePushService` + `SsePushServiceImpl`（新增）
- `AbstractChannel`、`AsyncLLMServiceImpl` 精简（共减少约 110 行）

### 阶段 3（2 天）待排期

- 提取 Conversation Service 公共组件
- 清理重复方法与历史兼容代码

交付物：

- 新增公共组件
- ServiceImpl 代码瘦身与单测补齐

---

## 7. 风险与回滚

### 主要风险

- `/api/ex/*` 与 `/api/con/*` 在认证过滤顺序上的行为差异
- SSE 重构后连接生命周期处理不一致导致断流
- Redis topic 监听收敛后订阅边界误配

### 控制措施

- 分阶段发布，每阶段仅改一个层面
- 为核心路径增加灰度开关（建议 Apollo 开关）
- 保留原实现一段时间（双实现可切换）

### 回滚策略

- Controller 收敛失败：回滚到双 Controller 实现
- SSE 收敛失败：回切旧 emitter/listener 组件
- Service 提取失败：仅回滚提取层，不影响 API 对外行为

---

## 8. 验收标准

- 功能一致性：
  - `/api/con/chat/v1/webhooks/rest/webhook` 正常
  - `/api/ex/chat/v1/webhooks/rest/webhook` 正常
  - 消息管理相关接口行为一致
- SSE 稳定性：
  - `start/generating/reply/end/finish` 全链路正常
  - FINISH 后连接可正确释放
- 代码质量：
  - 重复 Controller 显著减少
  - 推送逻辑单一出口
  - 新增或变更类具备基本单测

---

## 9. 建议优先落地项

若只做一轮快速优化，建议优先执行：

1. P0 Controller 收敛
2. P1 推送出口统一（先不动 emitter server）

这样可以在较低风险下获得最大收益，并为后续 SSE 深度重构打基础。

---

## 10. 潜在风险深度分析（补全）

### 10.1 认证与路由风险

| 风险项 | 触发条件 | 影响 | 监控信号 | 缓解措施 |
|---|---|---|---|---|
| `/api/ex/*` 未命中 MallAuthFilter | 路径合并后 mapping 与 filter pattern 不一致 | 商城请求被当作 CAS 请求，返回未登录或用户为空 | `UN_LOGIN_CODE=10011` 比例突增；ex 路径 401/200 fail 增加 | 保持 `/api/ex/*` 独立 pattern；上线前做 ex 路径冒烟 |
| `/api/con/*` 被 MallAuthFilter 误拦截 | Filter 条件放宽或 URI 判断错误 | CAS 流程异常 | con 路径登录失败率升高 | Filter 保持 `startsWith("/api/ex/")` 严格判断 |
| 双路径合并后权限边界不清 | 同一 Controller 同时承载 con/ex，但校验遗漏 | 越权访问或错误放行 | 审计日志异常、接口调用来源异常 | 在入口记录 path + authSource（CAS/MALL）并校验 |

### 10.2 SSE 连接与资源风险

| 风险项 | 触发条件 | 影响 | 监控信号 | 缓解措施 |
|---|---|---|---|---|
| 连接泄漏 | FINISH 未触发 complete / timeout 回收缺失 | JVM 内存与连接数持续增长 | 在线 emitter 数持续增长不回落 | 统一 onCompletion/onTimeout 清理；加连接上限告警 |
| 重复订阅 Redis Topic | 多实例/重连场景 listener 注册不当 | 重复推送、消息乱序 | 同 questionId 收到重复 event | listener 注册去重；topic 订阅幂等控制 |
| 断流 | 直连发送异常后无降级到 Redis | 客户端卡在 generating | end/finish 缺失率升高 | 推送统一入口，失败自动降级 publish |
| 慢消费者拖垮线程 | 大量长连接 + 发送阻塞 | 响应延迟升高 | 活跃线程异常、发送耗时飙升 | 异步发送池隔离；单连接发送超时控制 |

### 10.3 一致性与幂等风险

| 风险项 | 触发条件 | 影响 | 监控信号 | 缓解措施 |
|---|---|---|---|---|
| 会话重复创建 | 重试请求或并发请求时 conversationId 生成策略不稳 | 脏数据、会话分叉 | 同用户短时多条新会话 | conversationId 生成幂等；唯一索引或去重逻辑 |
| 历史消息重复写入 | 回调/流式分片多次落库 | 回复内容重复 | 同 questionId 多条重复 assistant 记录 | 以 questionId + role + seq 做幂等键 |
| 事件顺序错乱 | 多线程并行推送 start/generating/reply/end | 前端渲染异常 | end 先于 reply 出现 | 增加 event 序号或时间戳比较；统一发送队列 |

### 10.4 性能与容量风险

| 风险项 | 触发条件 | 影响 | 监控信号 | 缓解措施 |
|---|---|---|---|---|
| Redis pub/sub 压力突增 | 高并发 SSE + 大消息体 | 丢消息或延迟 | topic 延迟、publish 失败率上升 | 拆分 topic、限制单条 payload、必要时改 MQ |
| 对象拷贝过多 | DTO 转换链条冗长 | CPU 增加 | GC 频率上升 | 优先复用 `UserVo`、减少中间对象 |
| Thread.sleep 阻塞 | 回调链路中 sleep 控时 | 吞吐下降 | 线程池等待队列增长 | 改 ScheduledExecutor 或事件调度 |

### 10.5 运维与发布风险

| 风险项 | 触发条件 | 影响 | 监控信号 | 缓解措施 |
|---|---|---|---|---|
| 灰度开关缺失 | 统一改造一次性全量发布 | 回滚成本高 | 发布后错误率升高 | Apollo 开关按“路径/租户/比例”灰度 |
| 日志不可追踪 | 无统一 traceId/questionId | 故障排查慢 | 无法串联链路日志 | 全链路日志带 `traceId/questionId/conversationId` |

---

## 11. 上线前补充检查清单（必须项）

- 认证链路：
  - `/api/con/*` 仅走 CAS，`/api/ex/*` 仅走 MallAuthFilter
  - `getLoginUser(request)` 在两链路都能拿到正确 `UserVo`
- SSE 链路：
  - start/generating/reply/end/finish 顺序正确
  - onTimeout/onError/onCompletion 均可回收 emitter
- 数据一致性：
  - questionId、conversationId 不重复
  - assistant 回复无重复落库
- 兼容性：
  - 旧客户端无需改造即可消费
  - 返回码与错误文案兼容现网约定
- 可观测性：
  - 接口成功率、SSE 连接数、finish 完成率、推送失败率已有监控

---

## 12. 测试矩阵（建议纳入提测标准）

### 12.1 功能回归

- CAS 用户：con webhook、消息列表、会话 CRUD、已读上报
- 商城用户：ex webhook、消息列表、会话 CRUD、用户信息
- portal 入口：search result、read report

### 12.2 并发与稳定性

- 500/1000 并发连接下 SSE 建连成功率
- 30 分钟长连接稳定性与内存趋势
- Redis 故障注入（短暂不可用）下的降级行为

### 12.3 异常场景

- LLM 回调延迟、重复回调、乱序回调
- 客户端中途断开连接
- token 过期、systemId 缺失、header 不完整

---

## 13. 结论与建议

- 当前方案方向正确，可落地；但要把“架构收敛”升级为“可发布、可观测、可回滚”的执行方案。
- 推荐先做 **P0 + 监控补齐**，确认稳定后再推进 P1 的 SSE 统一。
- 在 P1 之前，先建立统一推送出口（`SsePushService`）可显著降低重构风险。

