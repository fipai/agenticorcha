# 开通台三步向导 · 产品交互方案

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-06 |
| **状态** | 已定（交互重做） |
| **页面** | `views/digital/privatization/open/index.vue` |
| **产品 ID（测试）** | `2608060929265766701` |

---

## 1. 问题

旧页以「开通列表」为中心，把「新建开通」塞进弹窗，割裂了：

选组织 → 选规格开通 → 系统配置 → 授额度

运营无法按固定业务路径操作。

---

## 2. 主路径（向导）

```text
选组织 → 选规格开通 → 系统配置 → 授额度（由配额开关控制）
```

| 步 | 用户动作 | 接口 |
|----|----------|------|
| 1 | 选企业或集团（单次一个）；企业必带所属集团 | 用户中心 `org.find` / `org/detail` |
| 2 | 按产品 ID 拉规格列表 → 勾选一条 → 执行开通（不限免费/付费；默认不授额） | `getoperateproductdetailinfo` → `openfree`/`opentrial`；本地 `/privatization/open` |
| 3 | 选权限版本（默认旧版）→ 初始化数字人 → 属性开关（通道/声音/知识库/MCP/技能） | `/privatization/system-config`；知识库开则 `kbType=ZSK\|Ragflow`；声音用现有语音配置 |
| 4 | 由「配额开关」控制：开则编辑 Token/次数/总额并保存；关则跳过 | `/privatization/quota/save` |

企业配置输出：`GET /privatization/enterprise-config`（数字人 code、权限、属性、配额用量、开通记录）。详见 [`2026-08-06-system-config-attr-switches.md`](./2026-08-06-system-config-attr-switches.md)。

开通成功后写本地主档 `/api/manage/v1/privatization/open`（`productCode`=规格 `RecordId`，`externalOrderNo` 对账）。

---

## 3. 辅路径

页底「已开通记录」：查列表、停用/重开、跳回 Step3/4 改额或改配置。不作为主入口。

---

## 4. 应用市场字段

| 业务 | 字段 |
|------|------|
| 产品 ID | `numericalorder` = `2608060929265766701` |
| 规格列表 | `data.Standards[]`：`RecordId`/`StandardName`/`IsFree`/`SIsTrial`/`PriceMode` |
| 免费开通 | `NumericalOrder`=规格 RecordId，`EnterpriseIds`=[组织ID]，`CustomerId`，`IsFree:1` |
| 试用开通 | 同上 + `PriceMode` + `IsTrial:1` |

---

## 5. 约束

- 一次只开通 **一个** 企业或集团
- 企业开通必须记录 `parentGroupId`
- 停用规格同步停控额（既有逻辑）
