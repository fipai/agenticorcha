# 多配额包 · 使用优先级 · 关旧开新 · 购买扩展

| 项 | 内容 |
|----|------|
| **状态** | P0 CRUD + P1 Checker/Redis 分桶已落地；日/月与校准仍为后续 |
| **关联 UI** | [`2026-08-06-open-console-ui-optimization.md`](./2026-08-06-open-console-ui-optimization.md) |
| **关联控额** | [`../../digital/statistics/2026-07-28-org-usage-quota-design.md`](../../digital/statistics/2026-07-28-org-usage-quota-design.md) |

---

## 1. 目标

1. **多次配额**：同一企业/集团可并存多份「配额包」，互不覆盖。
2. **使用与校验按优先级**：热路径按包优先级扣减 / 判定。
3. **关闭 ≠ 改方案**：配额包可关闭；**按次 → 按 Token（或反过来）不可改已有包方案**，须**关闭旧包 + 新建包**。
4. **购买扩展**：包带来源字段（平台授额 / 用户购买 / 试用），为后续商城下单开通配额预留。

---

## 2. 核心概念：配额包（Quota Package）

| 概念 | 说明 |
|------|------|
| 配额包 | 一次授额或一次购买产生的配额实体，含方案类型、有效期、优先级、状态、来源 |
| 方案类型 `scheme` | **`REQUEST`（按次）** 或 **`TOKEN`（按 Token）**，包创建后**不可变** |
| 配置行 | 包下挂 **仅 `TOTAL`（总额）** 窗口：硬上限 / 软阈值 / 策略 / 启用。**不做日/月控速** |
| 产品开通 | `org_product_activation` 1 : N 配额包（开通台可授第一包；后续可再授/购买） |

> 取代「单作用域唯一 `org_usage_activation` + 原地改行」心智。现网 `uk_scope` 唯一键需演进为「多包」。

---

## 3. 数据模型（建议）

### 3.1 配额包表 `org_usage_quota_package`（新）

| 字段 | 说明 |
|------|------|
| `id` | 主键 |
| `product_activation_id` | 关联产品开通；购买可为空或关联当时开通 |
| `scope_type` / `scope_id` / `scope_name` / `parent_group_id` | 作用域 |
| `scheme` | `REQUEST` \| `TOKEN`（创建后不可 UPDATE） |
| `priority` | 正整数，**数值越小优先级越高**（1 最高） |
| `status` | `1` 有效 / `0` 已关闭 |
| `valid_until` | `NULL`=永久；非空=截止时刻（含当日） |
| `source` | `PLATFORM` 平台授额 / `PURCHASE` 用户购买 / `TRIAL` 试用（扩展） |
| `external_order_no` | 对账：购买单号或平台授额单号 |
| `remark` | 备注 |
| `activated_by` / `activated_at` / 审计字段 | 同现网风格 |

索引建议：`(scope_type, scope_id, status, priority)`；`(valid_until)`；`(external_order_no)`。

**不再**对 `(scope_type, scope_id)` 做唯一约束。

### 3.2 配额配置行

沿用 `org_usage_quota_config`，`activation_id` **语义改为包 ID**（或新增 `package_id`，实现期二选一；推荐 rename/迁移为 `package_id`）。

- `scheme=REQUEST` 时仅允许 `metric_type=REQUEST_COUNT` + `window_kind=TOTAL`
- `scheme=TOKEN` 时仅允许 `metric_type=TOKEN_TOTAL` + `window_kind=TOTAL`
- **不写入** `DAY` / `MONTH` 行；开通台与购买扩展均无日/月控速
- 唯一键：`(package_id, metric_type, window_kind)`

### 3.3 与旧表关系

| 旧 | 新 |
|----|----|
| `org_usage_activation` 一作用域一条 | 迁移为「包」或多包；或保留表改名/扩列去掉 `uk_scope` |
| 开通时 `grantOrRefreshQuota` 删行重插 | **禁止**对已有包改 `scheme`；改限额仅允许同方案下调参；改方案 → 关包 + 新包 |

实现期写迁移：存量每条 activation → 一个 package（`scheme` 若同时有次与 Token 行，拆成两包或定 `MIXED` 过渡；**新开禁止 MIXED**，只允许纯 REQUEST 或纯 TOKEN）。

---

## 4. 使用与校验优先级

### 4.1 候选集

同一请求（企业维度）：

1. 取该企业 `status=1` 且（`valid_until IS NULL` 或 `valid_until >= now`）的包；
2. 若企业挂集团：再取集团侧同条件包；
3. 按指标过滤：请求次数只看 `scheme=REQUEST`，Token 只看 `scheme=TOKEN`。

### 4.2 排序

```text
ORDER BY priority ASC, activated_at ASC, id ASC
```

### 4.3 扣减策略（推荐：瀑布）

```text
remaining = delta
for package in sorted(candidates):
  if package.剩余容量 >= remaining:
    在该包 Redis 计数上 incr remaining
    return PASS
  else if package.剩余容量 > 0:
    incr 全部剩余；remaining -= 剩余
  else:
    continue
if remaining > 0:
  按当前命中包（或最后一包）的 policy_on_exceed：
    REJECT → 拒绝
    NOTIFY_ONLY → 告警后放行（仍记超出部分到指定溢出桶，实现期定）
```

软阈值：任一参与扣减的包越过 soft → 通知，不单独阻断（硬限才 REJECT）。

### 4.4 企业 vs 集团

保持既有：**先企业包链，再集团包链**（企业消耗可同时累加集团计数的规则另文；本期多包优先把「同作用域多包瀑布」定清）。

### 4.5 关闭与过期

| 状态 | Checker |
|------|---------|
| `status=0` 关闭 | 不参与候选 |
| 过期 `valid_until < now` | 不参与候选（可异步标 EXPIRED 展示） |
| 作用域下**无任何有效包** | 等同未授额 → **放行**（仅记账） |

---

## 5. 业务规则（开通台）

| 动作 | 规则 |
|------|------|
| 首次授额 | 新建 1 个包：选 scheme、priority（默认 100）、有效期、窗口限额 |
| 追加授额 | 「新建配额」再插一包；priority 默认 = 当前同 scope 最大 priority + 10 |
| 改限额 | 仅允许改**同包**窗口数值 / 启停 / 策略；**禁止**改 scheme |
| 改方案（次↔Token） | UI 引导：关闭当前包 → 新建另一 scheme 的包 |
| 关闭配额 | `status=0`；历史 used 保留；不可再打开后改 scheme（可「重开」同 scheme，或新建） |
| 平台关闭全部 | 对该 scope 有效包批量关闭（产品开通停用时可联动） |

---

## 6. 购买扩展（预留）

| 扩展点 | 用法 |
|--------|------|
| `source=PURCHASE` | 用户下单回调创建包 |
| `external_order_no` | 商城订单号对账，防重复开通 |
| `priority` | 购买包可低于平台包（如平台 10、购买 100）或产品另定 |
| 幂等 | `(source, external_order_no)` 唯一 |

本期开通台只写 `source=PLATFORM`（或试用 `TRIAL`）；购买链路后续另立接口，**复用同一包表与 Checker**。

---

## 7. 开通台 Step4 UI（与 UI 方案对齐）

```text
配额总开关（本作用域是否参与控额；关=本步可跳过且不新建包）
  ↓ 开
【配额包列表】
  包#1  按次 · 优先级 10 · 永久 · 有效 · 已用/总额
  包#2  Token · 优先级 20 · 至 2026-11-04 · 有效
  [关闭] [调整限额]
[+ 新建配额] → 右侧抽屉
[调整限额] → 同一右侧抽屉（方案类型禁用）

右侧抽屉字段：
  · 方案类型（新建可选；编辑禁用）
  · 优先级
  · 有效期 永久 | 截止 + 7/30/90/1年
  · 总额硬/软 + 超额策略（仅 TOTAL，无日/月控速）
  · 保存 → 新包 或 更新限额
```

> **已确认**：新建与编辑配额包一律使用**右侧抽屉**（`el-drawer`），不用页内展开表单。  
> **已确认**：**不做日/月控速**，每包仅配置总额（TOTAL）。
改方案入口文案：「当前为按次方案，改为 Token 请先关闭本包并新建 Token 配额」。

---

## 8. API 草图（实现期）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `.../privatization/{productActivationId}/quota-packages` | 列表 |
| POST | `.../quota-packages` | 新建包 + 配置行 |
| PUT | `.../quota-packages/{id}/limits` | 仅改限额行 |
| PUT | `.../quota-packages/{id}/status` | 关闭/重开（重开不可改 scheme） |
| GET | 企业配置聚合 | 带上 packages[] + used |

旧 `quota/save` 整表覆盖接口废弃或仅兼容迁移期。

---

## 9. 验收要点

- [ ] 同一企业可存在两个有效包（按次 + Token）
- [ ] Checker 按 priority 瀑布扣减，单测覆盖「高优耗尽后落到次优」
- [ ] 无法把已有包 scheme 从 REQUEST 改为 TOKEN（API 拒绝 + UI 无入口）
- [ ] 关闭后不再参与校验；新建 Token 包后按次关闭包不占优先级
- [ ] `source`/`external_order_no` 字段落库，购买可后续只加写入路径
- [ ] 有效期挂在包上；过期包不参与候选

---

## 10. 实现分期

| 期 | 内容 |
|----|------|
| P0 | 表结构 + 迁移 + 开通台多包 CRUD UI |
| P1 | Checker 瀑布 + Redis 按 packageId 分桶 |
| P2 | 购买回调创建 `source=PURCHASE` 包 |
