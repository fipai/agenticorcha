# 企业权限模式 · 对话侧数据集 / ApiSet 兼容

| 项 | 内容 |
| -- | ---- |
| **日期** | 2026-08-12 |
| **状态** | 已落地 |
| **关联** | [`2026-08-06-system-config-attr-switches.md`](../../privatization/design/2026-08-06-system-config-attr-switches.md) · `Zxh2Channel` · `FunctionSkillServiceImpl` |

---

## 1. 背景

开通台系统配置 `permission_mode`：

| 值 | 产品名 | 对话侧数据集行为 |
| -- | ------ | ---------------- |
| `legacy` | 旧版权限 | **不走** PDPI 数据集权限树、**不调** ApiSet 拉 `dataset_meta_list` |
| `data-space` | 新版权限 | **当前实现**：PDPI `listUserDatasetCodesWithCache` + `ApiSetClient.getDatasetMetaListForSkillMetabase` |

技能 `skill_meta_list` 始终来自本库 `skill_detail`（与权限模式无关）。

---

## 2. 判定规则

`PrivatizationOpenService#isDataSpacePermission(enterpriseId, groupId)`：

```text
无有效开通主档 → true（存量未开通企业，保持历史 ApiSet 行为）
有开通 + legacy → false
有开通 + data-space → true
```

命中开通：优先 `ENTERPRISE`+`enterpriseId`，否则 `GROUP`+`groupId`（与 `GET /api/ent/v1/config` 一致）。

---

## 3. 代码落点

| 位置 | legacy（`loadDatasetViaApiSet=false`） |
| ---- | --------------------------------------- |
| `Zxh2Channel#assembleAiBrainParams` | 跳过 `atMetadataIds` / 自动 PDPI 数据集分支；技能 meta 不传 ApiSet |
| `FunctionSkillServiceImpl#getFunctionSkillMetaInfo` | 有 token 也不调 `apiSetClient` |
| `FunctionSkillServiceImpl#listPublishedGeneralSkillsMetaInfo` | 批量 miss/merge 均跳过 ApiSet |

---

## 4. 与日志现象对照

| 日志 | legacy 下 |
| ---- | --------- |
| `ed.t.nxin.com/apiset/batch 403` | **不再出现**（已跳过 ApiSet） |
| `listUserDatasetCodesWithCache 未查询到数据集` | **不再出现**（已跳过 PDPI 自动补数据集） |
| `functionProperty不存在 functionId:123` | 仍可能出现（数据问题，与权限模式无关） |

---

## 5. 验收

1. 开通台将企业设为 **旧版权限** → 对话 webhook 日志无 `[apiset-batch]` / `listUserDatasetCodesWithCache`（AI 大脑场景）。
2. 改为 **新版权限** → 恢复 PDPI + ApiSet（需 datasetToken 与 ED 权限正常）。
3. 会话标题审核：`sensitive_word_check_result.user_id` 有值（`conversation.userId` 优先）。
