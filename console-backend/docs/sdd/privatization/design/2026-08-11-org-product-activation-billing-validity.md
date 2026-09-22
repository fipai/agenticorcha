# org_product_activation 计费与有效期

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-11 |
| **SQL** | `docs/sql/sqlupdate/2026/2026-08-11-org-product-activation-billing-validity.sql` |
| **关联** | openfree.manage `isFree`/`TrialDay`；配额包 `valid_until` 只管用量 |

---

## 字段

| 列 | 含义 |
|----|------|
| `is_free` | 1 免费 / 0 计期 |
| `trial_day` | 天数快照；免费 0 |
| `valid_until` | NULL=永久；非空=截止日 23:59:59（含开通当日） |
| `customer_id` | 开通人用户中心 ID |

## 规则

- 免费：`trial_day=0`，`valid_until=NULL`
- 计期：默认 365 天；`valid_until = activatedAt 日 + (trialDay-1)` 的 23:59:59
- 取「最新有效开通」：`status=1` 且未过 `valid_until`
- 与配额包有效期分离：本表管产品/菜单是否仍属开通态
