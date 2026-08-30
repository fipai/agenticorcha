# 配额包 · 配置 → 校验 → 用量闭环

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-06 |
| **状态** | 已落地（P1 Checker + Redis 分桶） |
| **关联** | [`2026-08-06-multi-quota-package-design.md`](./2026-08-06-multi-quota-package-design.md)、[`../../digital/statistics/2026-07-28-org-usage-quota-design.md`](../../digital/statistics/2026-07-28-org-usage-quota-design.md) |

---

## 1. 结论（回答产品问题）

| 问题 | 结论 |
|------|------|
| 每个配额包的使用量是否有记录？ | **有**。按 `packageId` 在 Redis 分桶：`usagequota:pkg:{packageId}:{metric}:TOTAL` |
| 管理端展示是现查还是落库？ | **现查 Redis**（列表/enterprise-config 回填 `usedValue`/`remainValue`）；明细仍在 `chat_message_*` |
| 关闭的包是否还记用量？ | **不参与校验/扣减**；**历史 Redis 计数保留**，开通台列表仍展示「已用」 |
| 配置→校验是否闭环？ | **是**：授额建包 → 对话入口预占次数 / Token 事后累加 → 管理端读 used |

---

## 2. 闭环链路

```text
开通台授额（建包 + TOTAL 行）
        │
        ▼
对话入口 UsageQuotaChecker.checkAndConsumeRequest
  · 候选：status=1 且未过期；quotaEnabled=true
  · 关闭包 / 过期包：不进候选
  · 先企业包链，再集团包链；priority ASC 瀑布预占 REQUEST
  · Token 已触硬限（REJECT）→ 阻断新提问
        │
        ▼
LLM / TokenUsageRecorder.recordRequestUsage
  · recordTokenUsage → 同瀑布写入 TOKEN 包桶
        │
        ▼
GET quota-packages / enterprise-config
  · 含关闭包；used 从 Redis 现查
```

---

## 3. 开关分层

| 层 | 行为 |
|----|------|
| Apollo `chatbot.usage-quota.enabled` | 总开关，默认 `true`；关则全部放行 |
| `attr_switches.quotaEnabled` | 该产品开通不参与校验/扣减 |
| 包 `status=0` | 不参与候选；Redis 不清零 |
| 配置行 `enabled=false` | 该 TOTAL 行不参与 |

---

## 4. 关键类

- `UsageQuotaChecker` / `UsageQuotaCheckerImpl`
- `UsageQuotaUsageStore` + `UsageQuotaRedisKeys`
- 钩子：`ConversationServiceImpl`、`ConversationChatChannelServiceImpl`、`TokenUsageRecorderImpl`
- 拒绝码：`42901`

---

## 5. 后续（非本期）

- Lua `checkAndIncr` 原子化；Redis 丢失后按明细 SUM 校准
- 日/月窗口（当前仅 TOTAL）
- 购买来源 `PURCHASE` 写包
