# 技能 process_desc 草稿/已发布分离 — 完整技术方案

> 文档版本：2026-06-25  
> 状态：待评审  
> 关联：`门户技能创建接口.md`、`技能同步第三方集成方案.md`、`FunctionCreatePortalController`、`ProcessDescCallbackController`

---

## 1. 背景

门户技能创建流程涉及三条链路：

1. **保存/再生成**：`FunctionCreatePortalController#saveOrUpdate` → 三方异步生成 MD
2. **回调落库**：`ProcessDescCallbackController#receiveCallback` → 写入 `function_property.process_desc`
3. **发布上线**：`publishSkill` → 读 `process_desc` 写沙箱 tar → `state=1`、`createState=5`

另有 **对外同步**（`SkillSync`）、**OpenClaw 部署**、**AIBrain 详情** 等读同一份 `process_desc`。

### 1.1 现状数据流

```
saveOrUpdate ──→ writeSkillMetaJson（通道）
                      │
                      ▼
              三方异步生成 processDesc
                      │
                      ▼
         receiveCallback(status=2) ──→ 覆盖 function_property.process_desc
                      │
                      ├──→ publishChanged → SkillSync（读 process_desc）
                      │
publishSkill ──→ 读 process_desc → 写沙箱 tar（运行时真正使用的 MD）
```

### 1.2 核心问题

**问题一：草稿与已发布混存**

| 时刻 | 沙箱（页面试用） | DB `process_desc` | 对外同步 |
|------|------------------|-------------------|----------|
| 已发布 v1 | v1 | v1 | v1 |
| 再编辑，回调成功 | 仍 v1 | **v2 草稿** | **误推 v2** |
| 再 publish | v2 | v2 | v2 |

根因：`process_desc` 同时承担 **草稿**、**已发布快照**、**对外同步源** 三种语义；回调直接覆盖唯一字段；`SkillSync` 用 `state==1` 判 `publish=true`，但 MD 读当前库字段。

**问题二：版本管理**

- 每次发布覆盖同一字段，无历史版本，无法回滚、对比、审计。

**问题三：大文档**

- `process_desc` 为 Base64 tar 的 `LONGTEXT`，体积大时：
  - 拖慢 MySQL 读写与备份
  - `SkillSync` 增量查询 `SELECT` 大字段加重 IO
  - 单行膨胀，不利于版本多份存储

---

## 2. 目标与非目标

### 2.1 目标

| # | 目标 |
|---|------|
| G1 | 对外系统 / OpenClaw / SkillSync **永远只读已发布** MD |
| G2 | 回调只写 **草稿**，不污染线上 |
| G3 | **发布**是草稿 → 线上的唯一关口（与写沙箱同一业务语义） |
| G4 | 数据模型支持 **版本历史**（至少数据层，API/UI 可分期） |
| G5 | 预留 **OSS 外置**，本期仍内联，避免二次大改 |
| G6 | **存量平滑迁移**，灰度期可回退 |

### 2.2 非目标（本期不做）

- OSS 上传与读取实现
- 门户「版本历史」UI
- 修改三方生成服务协议（仅扩展 meta 可选字段）
- 改造前端保存/发布交互（后端契约保持兼容）

---

## 3. 方案总览

### 3.1 设计原则

1. **单一真相源分层**
   - 运行时（沙箱）= 最近一次 `publishSkill`
   - 对外同步 = `published` 快照
   - 编辑预览 = `draft` 快照

2. **`function_property` 只存指针与摘要，不长期放大正文**
   - 正文进 `function_skill_md_snapshot`
   - `skill_md_description` 仍从 **已发布** 解析，供列表/搜索

3. **统一内容解析层**
   - 新增 `FunctionSkillMdSnapshotService`（或 `ProcessDescContentResolver`）
   - 业务方禁止直接读 `function_property.process_desc`

4. **事件语义与数据语义一致**
   - 回调成功（已发布技能再编辑）**不触发** definition 对外同步
   - 仅 `publishSkill` 成功视为 definition 变更

### 3.2 目标架构

```
                    ┌─────────────────────────────────────┐
                    │     function_skill_md_snapshot      │
                    │  draft (kind=1, ver=0)  单行 upsert │
                    │  published (kind=2, ver=1,2,3…)     │
                    └──────────────┬──────────────────────┘
                                   │
         ┌─────────────────────────┼─────────────────────────┐
         │                         │                         │
         ▼                         ▼                         ▼
  receiveCallback            publishSkill              SkillSync / OpenClaw
  只写 draft                 draft→published           只读 published
  不推 definition            + 写沙箱                  + version_no
```

---

## 4. 数据模型

### 4.1 新表：`function_skill_md_snapshot`

```sql
CREATE TABLE `function_skill_md_snapshot` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `function_id`     BIGINT       NOT NULL COMMENT 'function_detail.id',
  `version_no`      INT          NOT NULL DEFAULT 0 COMMENT 'draft 固定 0；published 从 1 递增',
  `snapshot_kind`   TINYINT      NOT NULL COMMENT '1=draft 2=published',
  `content_inline`  LONGTEXT     NULL COMMENT '内联 base64 tar（本期使用）',
  `storage_ref`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT 'OSS 路径（后续启用）',
  `content_sha256`  CHAR(64)     NULL COMMENT '正文 SHA-256',
  `content_size`    BIGINT       NOT NULL DEFAULT 0 COMMENT '字节长度',
  `create_by`       BIGINT       NULL,
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `remark`          VARCHAR(255) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_func_kind_version` (`function_id`, `snapshot_kind`, `version_no`),
  KEY `idx_func_kind_time` (`function_id`, `snapshot_kind`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
  COMMENT='技能 process_desc 草稿/发布版本快照';
```

**枚举 `snapshot_kind`：**

| 值 | 名称 | version_no | 写入策略 |
|----|------|------------|----------|
| 1 | draft | 固定 0 | 回调 upsert，每个 function 仅一行草稿 |
| 2 | published | 1, 2, 3… | 每次 `publishSkill` insert 新行，历史保留 |

### 4.2 `function_property` 增量字段

```sql
ALTER TABLE `function_property`
  ADD COLUMN `draft_snapshot_id`         BIGINT   NULL
    COMMENT '当前草稿快照 id' AFTER `process_desc`,
  ADD COLUMN `published_snapshot_id`     BIGINT   NULL
    COMMENT '当前线上发布快照 id' AFTER `draft_snapshot_id`,
  ADD COLUMN `published_version_no`      INT      NOT NULL DEFAULT 0
    COMMENT '当前线上版本号' AFTER `published_snapshot_id`,
  ADD COLUMN `process_desc_published_at` DATETIME NULL
    COMMENT '最近发布时间' AFTER `published_version_no`;
```

**字段职责：**

| 字段 | 职责 |
|------|------|
| `draft_snapshot_id` | 指向当前草稿 |
| `published_snapshot_id` | 指向当前线上版本 |
| `published_version_no` | 同步时可带给下游 |
| `process_desc_published_at` | 审计 / 版本列表展示 |
| `skill_md_description` | 保留；**仅从 published** 解析更新 |
| `process_desc` | **过渡期保留**；发布时双写=已发布内容；读路径逐步废弃 |

**`process_desc` 过渡期约束：**

- 第一期发布时必须双写 `process_desc`，用于灰度回退与旧链路兼容。
- 新增或改造后的业务代码禁止直接读取 `function_property.process_desc` 作为主数据源。
- 仅允许在 `resolvePublishedContent` 兼容存量、迁移遗漏或灰度回退时 fallback 读取。
- 第三期再评估字段废弃或清理策略。

### 4.3 可选：`function_detail` 编辑代次（防过期回调）

```sql
ALTER TABLE `function_detail`
  ADD COLUMN `edit_generation_id` VARCHAR(36) NOT NULL DEFAULT ''
    COMMENT '门户每次 saveOrUpdate 生成的 UUID，回调校验用';
```

写入通道 meta 与回调 payload 时携带；回调 generation 与库不一致则丢弃。

> 第一期若三方暂不支持回传 generation，可先不上线该字段校验；但应保留过期回调风险说明，避免把它作为本次止血的强依赖。

### 4.4 存量迁移脚本

```sql
-- 已有 process_desc → published v1
INSERT INTO `function_skill_md_snapshot` (
  `function_id`, `version_no`, `snapshot_kind`,
  `content_inline`, `content_size`, `create_time`
)
SELECT
  fp.`function_id`, 1, 2,
  fp.`process_desc`,
  CHAR_LENGTH(fp.`process_desc`),
  COALESCE(fp.`update_time`, NOW())
FROM `function_property` fp
WHERE fp.`process_desc` IS NOT NULL
  AND TRIM(fp.`process_desc`) != ''
  AND NOT EXISTS (
    SELECT 1 FROM `function_skill_md_snapshot` s
    WHERE s.`function_id` = fp.`function_id`
      AND s.`snapshot_kind` = 2 AND s.`version_no` = 1
  );

UPDATE `function_property` fp
INNER JOIN `function_skill_md_snapshot` s
  ON s.`function_id` = fp.`function_id`
 AND s.`snapshot_kind` = 2 AND s.`version_no` = 1
SET fp.`published_snapshot_id` = s.`id`,
    fp.`published_version_no` = 1,
    fp.`process_desc_published_at` = COALESCE(fp.`update_time`, NOW())
WHERE fp.`published_snapshot_id` IS NULL
  AND fp.`process_desc` IS NOT NULL
  AND TRIM(fp.`process_desc`) != '';
```

增量脚本文件建议：`docs/sql/sqlupdate/2026/2026-06-25-function-skill-md-snapshot.sql`

**迁移后校验 SQL：**

```sql
-- 有 process_desc 但没有 published v1 的记录
SELECT COUNT(*) AS missing_published_v1
FROM `function_property` fp
WHERE fp.`process_desc` IS NOT NULL
  AND TRIM(fp.`process_desc`) != ''
  AND NOT EXISTS (
    SELECT 1 FROM `function_skill_md_snapshot` s
    WHERE s.`function_id` = fp.`function_id`
      AND s.`snapshot_kind` = 2
      AND s.`version_no` = 1
  );

-- process_desc 非空但 published_snapshot_id 未回填的记录
SELECT COUNT(*) AS missing_published_pointer
FROM `function_property` fp
WHERE fp.`process_desc` IS NOT NULL
  AND TRIM(fp.`process_desc`) != ''
  AND fp.`published_snapshot_id` IS NULL;

-- 指针指向不存在的快照
SELECT COUNT(*) AS orphan_published_pointer
FROM `function_property` fp
LEFT JOIN `function_skill_md_snapshot` s ON s.`id` = fp.`published_snapshot_id`
WHERE fp.`published_snapshot_id` IS NOT NULL
  AND s.`id` IS NULL;

-- published 快照正文为空的记录
SELECT COUNT(*) AS empty_published_content
FROM `function_skill_md_snapshot`
WHERE `snapshot_kind` = 2
  AND (`content_inline` IS NULL OR TRIM(`content_inline`) = '')
  AND (`storage_ref` IS NULL OR TRIM(`storage_ref`) = '');
```

---

## 5. 内容读写契约（全链路）

### 5.1 统一解析 API（建议）

```
FunctionSkillMdSnapshotService
├── saveDraftFromCallback(functionId, processDesc, ...)     // 回调
├── publishDraft(functionId, operatorBoId, ...)             // 发布：返回已发布正文
├── savePublishedContentDirectly(...)                       // 管理端直写（若有）
├── resolvePublishedContent(functionId)                     // 对外 / OpenClaw
├── resolveDraftContent(functionId)                         // 编辑草稿
├── resolveContentForPortalSummary(detail)                  // 门户详情
└── deleteByFunctionId(functionId)                          // 物理删
```

### 5.2 解析优先级（兼容存量）

```
published:
  1. published_snapshot_id → snapshot
  2. resolveSnapshotContent(snapshot)：storage_ref 非空则读 OSS（后续实现），否则读 content_inline
  3. fallback → function_property.process_desc（仅兼容存量 / 灰度回退）

draft:
  1. draft_snapshot_id → snapshot
  2. resolveSnapshotContent(snapshot)
  3. 空（resolveDraftContent 不 fallback 到 published，避免误判「已有草稿」）

场景约束：
  - publishSkill：只允许发布 draft；draft 为空则失败，不 fallback published。
  - resolveContentForPortalSummary：编辑中优先 draft，draft 为空再 fallback published。
  - resolvePublishedContent：只读 published；仅兼容场景 fallback process_desc。
```

### 5.3 各消费方读写字段

| 消费方 | 写 | 读 |
|--------|----|----|
| `saveOrUpdate` | 主档、`edit_generation_id`；**不写** MD | — |
| `receiveCallback` status=2 | **draft** 快照；不得更新 `skill_md_description` | — |
| `receiveCallback` status=1/3/4 | 仅 `create_state` | — |
| `publishSkill` | draft→**published** 新版本；双写 `process_desc`；写沙箱 | draft |
| `SkillSync` | — | **published** + `published_version_no` |
| `OpenClawSkillDeploy` | — | **published**（`state=1`） |
| 门户 `GET detail` `processSummary` | — | 编辑中优先 draft，否则 published |
| 门户 `processDescEmpty` | — | 同上 |
| 试运行（沙箱） | — | 沙箱文件（= 上次 publish） |
| `skill_md_description` | 仅发布成功后从 **published** 解析并持久化 | — |
| AIBrain `processDesc` | — | **published** |
| `deleteSkill` 物理删 | 删 snapshot 行 | — |

---

## 6. 状态机

### 6.1 现有字段（保持不变）

**`function_detail.state`（lifecycle）：**

| 值 | 含义 |
|----|------|
| 3 | 创建中 |
| 1 | 已发布 |
| -1 | 已删除 |

**`function_detail.create_state`：**

| 值 | 含义 |
|----|------|
| 0 | 创建中 |
| 1 | 初步创建完成 |
| 2 | 完成创建（可发布） |
| 3/4 | 创建失败 |
| 5 | 已发布 |

### 6.2 首次创建

```
saveOrUpdate (新建)
  → state=3, createState=0
  → 回调 status=2 → draft + createState=2
  → publishSkill → published v1 + 沙箱 + state=1, createState=5
```

### 6.3 已发布再编辑

```
saveOrUpdate (编辑)
  → createState=0, state 保持 1
  → 回调 status=2 → 只更新 draft，createState=2
  → 此阶段：沙箱=published v(n)，对外=published v(n)，DB draft=v(n+1) 草稿
  → publishSkill → published v(n+1) + 沙箱更新 + createState=5
```

### 6.4 门户按钮逻辑（不变）

| 按钮 | 条件 |
|------|------|
| 试运行 | createState ∈ {1, 2, 5} |
| 发布 | createState=2 且 state ∈ {1, 3} |
| 更新 | createState=2 |

---

## 7. 事件与同步策略

### 7.1 现状问题

`ProcessDescCallbackServiceImpl#finishCreationComplete` 在回调成功时调用 `publishChanged` → `FunctionSkillSyncListener` 跑增量同步 → 读到已被覆盖的 `process_desc`。

### 7.2 推荐：事件语义拆分

| 事件 | 触发时机 | 同步行为 |
|------|----------|----------|
| `MetadataChanged` | save 主档、数据集、属性（不含 definition） | 推元数据；definition 用 **published** |
| `DefinitionPublished` | **仅 publishSkill 成功** | 推 definition + `published_version_no` |

**第一期最小实现（不拆事件类）：**

1. 回调成功且 `state=1`（已发布再编辑）→ **不调用** `publishChanged`
2. `SkillSyncQueryDao` 改读 **published** 快照
3. `publishSkill` 成功后照常 `publishChanged`

事件类拆分（`MetadataChanged` / `DefinitionPublished`）作为后续增强项；第一期只调整触发时机与读取源，降低止血改造范围。

### 7.3 SkillSync payload 扩展

```json
{
  "source_skill_id": "abc123",
  "publish": true,
  "published_version_no": 2,
  "definition": {
    "process_desc": "<published 正文>"
  }
}
```

**增量查询优化（建议同期做）：**

- 候选 SQL 只 join `published_snapshot_id`、`published_version_no`、`content_sha256`
- 组装 payload 时再按 id 加载 `content_inline`
- 避免每条候选 `SELECT` LONGTEXT

### 7.4 竞态说明

`saveOrUpdate` 与回调均可能触发同步。在改读 published 后：

- save 触发同步 → 推出仍是旧 published（正确）
- 回调不再触发（已发布场景）→ 无草稿泄漏
- 首次创建 `state=3` → 增量 SQL 已有 `det.state != 3` 过滤（正确）

---

## 8. 各接口改后行为

### 8.1 `POST /api/portal/v1/skill/create/saveAndUpdate`

- 逻辑基本不变
- 新建：`state=3, createState=0`
- 编辑已发布：`createState=0`，`state` 保持 1
- 生成并持久化 `edit_generation_id`，写入通道 meta
- 仍 `publishChanged`（元数据变更）

### 8.2 `POST /api/portal/v1/skill/create/process-desc/callback`

| status | 行为 |
|--------|------|
| 1 | `createState→1`，清缓存 |
| 2 | 校验 generation（可选）→ 写 **draft** → `createState→2`；**已发布技能不 publishChanged** |
| 3/4 | `createState→3/4` |

**不再**直接写 `function_property.process_desc`（发布时双写兼容）。

### 8.3 `POST /api/portal/v1/skill/create/publish`

1. 校验 `createState=2`
2. `resolveDraftContent`；空则失败，不能 fallback published
3. 开启事务，按 `function_id` 锁定 `function_property` 当前行（如 `SELECT ... FOR UPDATE`）
4. 基于锁内的 `published_version_no` 计算新版本号
5. insert published 快照 `version_no = published_version_no + 1`
6. 更新 `published_snapshot_id`、`published_version_no`、`process_desc_published_at`
7. 双写 `process_desc = 已发布正文`（灰度）
8. 从 published 更新 `skill_md_description`
9. `state→1, createState→5`
10. 提交事务
11. `writeTarFile` 写沙箱
12. `publishChanged`

并发约束：发布必须在同一事务内锁定当前 `function_property` 行；同时保留 `uk_func_kind_version` 唯一索引兜底，若发生唯一键冲突，应回滚并重试或返回明确失败。

> 沙箱文件与 DB 发布之间的一致性补偿本期暂不展开，后续可单独设计临时文件、原子替换或失败修复任务。

### 8.4 `GET /api/portal/v1/skill/create/detail/{code}`

| 字段 | 规则 |
|------|------|
| `processSummary` | `createState` 0~2：draft，无则 published；`createState=5`：published |
| `processDescEmpty` | 同上用于判空 |
| 不返回 `processDesc` 正文 | 保持现状 |

### 8.5 `POST /api/portal/v1/skill/create/delete`

- 个人级逻辑删：快照和 `published_snapshot_id` 保留；恢复后沿用原线上版本
- 系统级物理删：同一事务内删除 `function_skill_md_snapshot` + `function_property`，避免孤儿快照

---

## 9. 大文档与 OSS（设计预留，本期不实现）

### 9.1 分期策略

| 阶段 | 策略 |
|------|------|
| **本期** | 正文在 `content_inline`；同步按 id 二次加载 |
| **下期** | 超阈值（如 512KB）上传 OSS，`storage_ref` 赋值，`content_inline` 可空 |
| **长期** | 列表/同步只传 `sha256 + size + version_no + storage_ref` |

### 9.2 统一读取逻辑（预留）

```
resolveSnapshotContent(snapshot):
  if storage_ref 非空 → OSS.read(storage_ref)   // TODO 下期
  else → content_inline
```

### 9.3 SkillSync 与下游

- 下游支持 ref：传 `storage_ref` + `content_sha256`
- 不支持：发布时内联读取后推送（与现网一致）

---

## 10. 版本管理（数据层本期具备，API 分期）

### 10.1 本期（数据层）

- 每次 publish insert 新 published 行，历史不删
- `published_version_no` 单调递增

### 10.2 下期（可选 API）

| API | 说明 |
|-----|------|
| `GET .../versions` | 列表：`version_no`、`published_at`、`sha256`、`size` |
| `POST .../rollback` | `published_snapshot_id` 指回历史行 + 写沙箱 + 同步 |

回滚 = **切指针**，不复制 blob。

---

## 11. 代码改动清单

### 11.1 新增

| 路径 | 说明 |
|------|------|
| `docs/sql/sqlupdate/2026/2026-06-25-function-skill-md-snapshot.sql` | 建表 + 字段 + 迁移 |
| `FunctionSkillMdSnapshot.java` | 实体 |
| `FunctionSkillMdSnapshotKindEnum.java` | 枚举 |
| `FunctionSkillMdSnapshotDao.java` + `.xml` | 持久化 |
| `FunctionSkillMdSnapshotService.java` + `Impl` | 核心读写 |

### 11.2 修改

| 模块 | 文件 | 改动 |
|------|------|------|
| 回调 | `ProcessDescCallbackServiceImpl` | 写 draft；抑制已发布场景的 sync |
| 发布 | `FunctionPortalCreateServiceImpl` | publish 走快照服务 |
| 详情 | `FunctionPortalCreateServiceImpl#getDetailByCode` | processSummary 选源 |
| 属性 | `FunctionProperty.java` + `FunctionPropertyDao.xml` | 指针字段 |
| 同步 | `SkillSyncQueryDao.xml` + `SkillSyncServiceImpl` | 读 published；带 version_no |
| OpenClaw | `OpenClawSkillDeployQueryDao.xml` | 读 published |
| AIBrain | `FunctionAIBrainServiceImpl` | 读 published（若对外暴露 processDesc，一期必改） |
| 回填 | `FunctionPropertySkillMdServiceImpl` + 回填 SQL | 基于 published；不得从 draft 回填摘要 |
| 删除 | `FunctionPortalCreateServiceImpl#physicalDelete` | 删快照 |
| 保存 | `FunctionPortalCreateServiceImpl#saveOrUpdate` | generation_id（可选） |
| 事件 | `FunctionChangedEventPublisher` | 一期不拆事件类，仅调整触发时机；拆事件作为后续增强 |

### 11.3 不改

- 门户前端（`nxin-manage-back-ui`）保存/发布交互
- 三方回调 URL 与 status 语义
- `publishSkill` 对外 API 契约

---

## 12. 实施分期

```
┌─────────────────────────────────────────────────────────────┐
│ 第一期（止血，必做）约 2～3 人日                                │
├─────────────────────────────────────────────────────────────┤
│ • 快照表 + property 指针 + 存量迁移                           │
│ • SnapshotService 统一读写                                    │
│ • 回调 / 发布 / 同步 / OpenClaw / 详情 改造                    │
│ • 已发布回调不触发 definition 同步                             │
│ • process_desc 发布双写（灰度兼容）                            │
│ • 单测：已发布再编辑、回调竞态、首次发布                          │
└─────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────┐
│ 第二期（增强，按需）约 1～2 人日                                │
├─────────────────────────────────────────────────────────────┤
│ • OSS storage_ref + 大小阈值                                  │
│ • SkillSync 传 ref / 按需内联                                 │
│ • 同步 SQL 大字段二次加载优化                                  │
└─────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────┐
│ 第三期（产品化，按需）约 2～3 人日                              │
├─────────────────────────────────────────────────────────────┤
│ • 版本列表 / 回滚 API                                         │
│ • 门户版本历史 UI                                             │
│ • 废弃 function_property.process_desc                        │
└─────────────────────────────────────────────────────────────┘
```

---

## 13. 风险与应对

| 风险 | 应对 |
|------|------|
| 迁移遗漏导致 published 为空 | 读路径 fallback `process_desc`；迁移后校验脚本 |
| 回调 generation 三方不支持 | 第一期可不上线，仅抑制 sync + 快照分离 |
| 历史 published 行增多占空间 | 下期归档策略（如只保留最近 N 版）；OSS 后更明显缓解 |
| OpenClaw sha256 基于旧字段 | 改为对 **published** 快照内容算 sha256 |
| 管理端直写 `process_desc` | `FunctionPropertyServiceImpl` 改走 `savePublishedContentDirectly` |
| 并发发布生成重复版本号 | 发布事务内锁定 `function_property` 行；唯一键冲突时回滚重试或明确失败 |
| 草稿摘要污染线上 | 回调只写 draft，不持久化 `skill_md_description`；发布时才从 published 解析 |

---

## 14. 验收标准

1. **已发布再编辑**：回调成功后，SkillSync / OpenClaw 仍为 **上一版 published** MD
2. **再发布**：DB published 指针、对外同步切到新版本，`published_version_no` +1；沙箱沿现有发布流程写入
3. **首次创建未发布**：对外无 definition 或 `publish=false`（与现规则一致）
4. **门户详情**：编辑中 `processSummary` 展示草稿；已发布且未再编辑展示 published
5. **存量迁移**：迁移前后同步/OpenClaw 行为一致
6. **物理删除**：快照行随 function 清理，无孤儿数据；逻辑删除保留快照与 published 指针，恢复后沿用原线上版本

---

## 15. 不建议方案

| 方案 | 原因 |
|------|------|
| 仅加 `process_desc_draft` / `process_desc_published` 两列 | 能修 bug，但版本/回滚还要再改表 |
| 回调继续写 `process_desc`，靠 createState 判断同步 | 易漏（OpenClaw、AIBrain、竞态） |
| 第一期全上 OSS | 依赖与下游协议未齐，拖慢止血 |
| 发布只更新 DB 不写沙箱 | 与试运行语义冲突 |

---

## 16. 总结

本方案用 **`function_skill_md_snapshot`（draft 单行 + published 多版本）** + **`function_property` 指针** 一次性理清「草稿 / 已发布 / 对外同步」边界；`process_desc` 灰度双写保证兼容；`storage_ref` 预留 OSS；published 多行支撑版本与回滚。

**第一期即可修复「未发布 MD 被推到别的系统」**，且不阻塞后续 OSS 与版本产品化。
