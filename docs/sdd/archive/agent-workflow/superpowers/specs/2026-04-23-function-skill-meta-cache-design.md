# Function Skill Meta 缓存分层与 ApiSet 片段失效设计

**日期**：2026-04-23（**2026-04-23 修订**：数据集片段缓存不再与 JWT 绑定）  
**范围**：`com.nxin.chatbot.digital.service.impl.function.FunctionSkillServiceImpl#getFunctionSkillMetaInfo`（及类内批量加载实现）、`ApiSetClient` 数据集 metabase 片段缓存、绑定变更写路径上的缓存失效。  
**状态**：已评审需求与方案取舍，可进入实现计划。

---

## 1. 背景与问题

- `FunctionSkillMetaInfo` 同时包含：`skill_meta_list`（本库 `function_skill` + 技能详情）与 `dataset_meta_list`（`FunctionExternalBinding` 数据集绑定 + ApiSet 远程）。
- 现有 Redis 键 `RedisConstants.FUNCTION_Skill_META + functionId` 在多种写路径会删除，但「有 `datasetToken` 时仍可能命中整包缓存」与「基础信息与数据集片段混在同一 key」等实现不一致，易导致 **语义与注释不符** 或 **数据集段无法单独失效**。
- **权限**：原先曾考虑用 JWT 区分缓存以贴近鉴权；**现改为页面侧校验**，因此 **缓存层不再与 token 关联**（见 §5 前提）。
- 目标：**先**缓存与 token 无关的 **基础块**；**再**在有 `datasetToken` 时拉取并缓存 **接口集（ApiSet）按数据集 id 的片段**（key 仅与 `datasetId` 相关）；绑定变更时 **主动删除** 相关片段缓存（优先 **精确 DEL**；必要时允许 SCAN 兜底）。

---

## 2. 需求摘要（已定案）

| 项 | 结论 |
|----|------|
| Token 与缓存 | **缓存 key 不包含 token**。调用 ApiSet 时仍传 `Bearer`（业务需要），但 Redis 只按 **数据集 id** 存片段。 |
| 绑定变更 | **B**：除 function 级基础缓存外，对涉及的 **datasetId（external_id）** 删除对应 **per-dataset 片段 key**；推荐 **`DEL` 单 key**（前缀 + datasetId）；若历史上存在多形态 key，可 **SCAN + DEL** 兜底（仅管理写路径）。 |
| 管理端无 JWT | 片段 key 与 token 无关后，绑定时 **无需知道对话 JWT** 即可删除 `... + datasetId`，实现更简单。 |

---

## 3. 推荐架构：两层缓存

### 3.1 基础块（与 token 无关）

- **内容**：`functionId`、`skillExecuteType`、`skill_meta_list`；**不包含** ApiSet 拉取的 `dataset_meta_list`（或恒为空数组，读路径再填充）。
- **Redis key**：沿用 `chatbot:function:skill_meta:{functionId}`（即现有 `RedisConstants.FUNCTION_Skill_META + functionId`），或团队若需区分语义可另加后缀，但须同步调整所有失效点。
- **TTL**：与现网短期缓存一致（如 10 分钟），仅兜底；写路径主动删为主。

### 3.2 数据集片段（与 token 无关，仅与 datasetId 相关）

- **粒度**：每个 `datasetId`（trim 后 external_id）**至多一条**片段缓存。
- **建议 key 形态**（实现时定稿并写入 `RedisConstants` 注释，与代码一致）：  
  `chatbot:apiset:dataset_meta_skill_metabase:id:{datasetId}`  
  即现有 `RedisConstants.APISET_DATASET_META_SKILL_METABASE_ITEM + datasetId` 方向；**不再**在 key 中拼接 `sha256(token)` 等字段。
- **TTL**：与基础块同级短 TTL（如 10 分钟）；绑删为正确性主路径，TTL 防遗留。

### 3.3 组装规则

- `getFunctionSkillMetaInfo(functionId, datasetToken)`：  
  1. 读/回源 **基础块**；  
  2. `datasetToken` 为空：返回基础块 + 空 `dataset_meta_list`；  
  3. `datasetToken` 非空：读当前绑定列表 → 按 id **MGET** 片段缓存 → 未命中 id **合并** `fetchBatch`（请求头仍带 Bearer）→ 回写片段 → **按绑定顺序**组装 `dataset_meta_list`。
- 批量加载（类内私有）：**与单条语义一致**；批量 MGET/合并 HTTP 的优化保留；不得再保留「强制清空 MGET 结果」等调试逻辑。

---

## 4. 失效策略

| 事件 | 动作 |
|------|------|
| `function_skill` 增删改、排序、`functionProperty` 等与技能列表/执行类型相关 | 删除对应 `FUNCTION_Skill_META + functionId`（基础块）。 |
| `FunctionExternalBinding`（数据集绑定）增删改 | 删除对应 **基础块**；对本次涉及的每个 `datasetId`：**`DEL`（`APISET_DATASET_META_SKILL_METABASE_ITEM` + datasetId）**；若存在历史多前缀遗留，可对 `datasetId` 在 Apiset 命名空间下 **SCAN 匹配 `*:{datasetId}`** 后删除（实现阶段可选）。 |
| 若单次变更难以拿到「旧 external_id」 | 最小实现：对请求体中的 id + 删除操作时通过主键反查旧行 `external_id`；若仍不完整，可接受一次额外 DB 查询列出该 function 曾出现/当前绑定 id 集合并 **逐个 DEL**（实现阶段择优）。 |

---

## 5. 风险与约束

- **前提（与产品一致）**：权限已在 **页面** 侧保证；接受 **同一 `datasetId` 在不同 Bearer 下若 ApiSet 返回不同内容，缓存仍可能交叉命中** 的风险。若未来出现多租户同 id 不同视图，需重新引入租户维度进 key 或弃用片段缓存。
- **SCAN 耗时**：仅绑定写路径触发；优先精确 `DEL`，SCAN 仅兜底。
- **Pattern 字符**：若未来 `external_id` 含 Redis glob 特殊字符，需转义；当前 Mongo ObjectId 形态下风险低。
- **安全**：日志与对外响应不落完整 token；缓存 key 不含 token 故无 token 泄露于 key 的问题。
- **常量注释**：更新 `RedisConstants` / `ApiSetClient` JavaDoc，明确 **「片段 key 不含 token，依赖页面鉴权前提」**，避免与历史「含 SHA256(token)」描述混读。

---

## 6. 测试要点（实现验收）

- 同一 `datasetId` 在片段缓存命中后，**换 JWT 仍命中同一 Redis 条目**（符合新策略）；若 ApiSet 对 token 不敏感则结果一致。
- 绑定新增/删除/调整后：对应 `datasetId` 的片段 key 被 **DEL** 清除；再次读取走 miss 后数据与 ApiSet 一致。
- `datasetToken` 为空时不调用 ApiSet；基础块可命中。
- 批量接口与单条在「有/无 token、有/无绑定」组合下结果一致。

---

## 7. 范围外（本设计不展开）

- 按 JWT / 租户维度细分缓存（已明确不做，除非前提变化）。
- 跨服务缓存一致性（多实例下仅 Redis 删除幂等即可）。

---

## 8. 自检记录

- 无 TBD/占位符待填。
- 与修订后需求一致：**片段 key 不含 token**；绑定主动删片段；优先 `DEL`，SCAN 可选兜底。
- 单实现计划可覆盖：`FunctionSkillServiceImpl`、`ApiSetClient`、`RedisConstants` 注释、绑定相关 Service 失效调用；可抽小工具封装「按 datasetId 删除 Apiset 片段（DEL + 可选 SCAN）」避免重复。

