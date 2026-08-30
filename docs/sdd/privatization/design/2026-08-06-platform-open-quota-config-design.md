# 平台端开通 · 授额度 · 系统配置（实现设计）

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-06 |
| **状态** | 实施中（S1/S2 骨架） |
| **范围** | agenticorcha-console-service `:core` + nxin-manage-back-ui 运营台 |
| **关联** | 归档 v17.9 §5.1 / §11.1；控额 [`../../digital/statistics/2026-07-28-org-usage-quota-design.md`](../../digital/statistics/2026-07-28-org-usage-quota-design.md) |

---

## 1. 测试产品

| 项 | 值 |
|----|----|
| 产品逻辑名 | 大脑-only（试用默认） |
| **产品 ID / code** | `2608060929265766701` |
| 菜单包 | `PKG_BRAIN_ONLY` |
| 默认可选作用域 | `GROUP` / `ENTERPRISE` |
| 默认 `permission.mode` | `legacy` |

Apollo 可覆盖：`chatbot.privatization.default-product-code`。

---

## 2. 三块流程

```text
① 企业开通（产品规格） → ② 系统配置（权限 + 数字人 + 属性开关） → ③ 授额度（Token/次数/总额，由配额开关控制）
```

| 步骤 | 表 | API 前缀 |
|------|----|----------|
| ① 开通 | `org_product_activation` | `/api/manage/v1/privatization/open` |
| ② 系统配置 | `org_tenant_system_config` | `/api/manage/v1/privatization/system-config` |
| ③ 授额度 | `org_usage_activation` + `org_usage_quota_config` | `/api/manage/v1/privatization/quota/save` |

编排：`POST /api/manage/v1/privatization/open` 一次完成①+默认②+③骨架；②失败标 `quota_grant_status=PENDING_QUOTA` 可重试；③数字人失败不回滚开通。

停用：`PUT .../status` 产品主档 `status=0` **同步** `org_usage_activation.status=0`。

---

## 3. 语义隔离

- **产品套餐开通** ≠ `activation_record`（技能×数字人）
- **用量开通** 可独立存在（`product_activation_id=0`），但开通台默认联动创建
- `scope_type`：**GROUP / ENTERPRISE**（对齐 D01；早期控额稿 `BLOC` 废弃）

---

## 4. 管理端

- 视图：`views/digital/privatization/open/index.vue`
- 菜单 path：`privatizationOpen`；权限字 `privatization:open:*`
- 不进租户产品包（运营台菜单）

---

## 5. 应用市场

内网开通已封装：`AppMarketOpenFreeClient` → `nxin.qlwbase.openfree.manage/1.0`（无签名，见 [`2026-08-11-app-market-openfree-manage.md`](./2026-08-11-app-market-openfree-manage.md)）。  

`POST .../privatization/open` 在无 `externalOrderNo` 时先调市场再落本地主档；已有外部单号则跳过。

SQL：`docs/sql/sqlupdate/2026/2026-08-06-privatization-open-quota-config.sql`
