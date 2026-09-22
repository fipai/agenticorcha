# 企业自维护编排台 · 实施计划（2026-08-12）

| 项 | 内容 |
| -- | ---- |
| **日期** | 2026-08-12 |
| **依据** | [拍板结论](./2026-08-12-enterprise-gap-decisions.md) · [缺口清单](./2026-08-12-enterprise-gap-checklist.md) |
| **大方向** | 平台开通初始化 → **企业自维护**编排数字人 |
| **不做** | A-01、A-05、B-01、C-04 独立 Tab、G-01、G-02 |

---

## 包 1 · 安全与归属（先做）

### 1.1 A-02 只认 BizEnv

- `EnterpriseContextResolver`：去掉离散头 / query / body 回退；无有效 Token → `EnterpriseContextMissingException`
- 签发接口、`GET /api/ent/v1/config`（A-05 不做）保持可不带 Token
- 前端继续只注 `X-Biz-Env-Token`

### 1.2 A-07 human/add 403

- `add()` 抛 `EnterpriseForbiddenException`，由 `EnterpriseExceptionHandler` 返回 FORBIDDEN

### 1.3 A-03 技能/工具/指令加企业·集团字段

**规则（覆盖原 D03）**：表级 `enterprise_id` + `group_org_id`；企业端 create 写入 Token 值；list/写强制本企业。
（`command.group_id` / `command_group.group_id` 仍是分类主键，归属集团一律 `group_org_id`。）

**可执行增量 SQL**（上线文件名建议：`docs/sql/sqlupdate/2026/2026-08-12-enterprise-skill-tool-command-org.sql`）：

以正式脚本为准：`docs/sql/sqlupdate/2026/2026-08-12-enterprise-skill-tool-command-org.sql`。

四表均加 `enterprise_id` + **`group_org_id`**（归属集团）。`command` / `command_group` 已有业务字段 `group_id`（分类主键），勿混用。

**后端贯通**：

| 表 | 实体 / Param | Mapper | 企业 Controller |
| -- | ------------ | ------ | --------------- |
| `function_detail` | `FunctionDetail.groupOrgId` | `group_org_id` | list/insert 强制 Token 企业·集团 |
| `skill_detail` | `SkillDetail.groupOrgId` | 同上 | 同上 |
| `command` / `command_group` | `groupOrgId`（分类仍 `groupId`） | 同上 | 同上 |

平台 manage 端：list **不默认**加企业过滤（仍可看全量）；新建平台资源保持 `0`。

### 1.4 A-04 归属校验

- 扩展 `EnterpriseBindingScopeSupport`：`assertSkillOwned` / `assertToolOwned` / `assertCommandOwned` / `assertMcpOwned` / `assertChannelOwned`
- skill/tool/command/mcp/agent 的 info·update·delete·credentials 先 assert 再调 digital

### 1.5 A-06 权限码

- 企业 Controller 校验登录人 permissions 含对应 `aisi:{module}:list`（与现网管理端权限装载方式对齐）
- 前端 `v-hasPermi`

---

## 包 2 · 数字人自维护

| ID | 动作 |
| -- | ---- |
| C-04 形态 | **基础信息 Tab** 合入头像/声音；去掉独立形象 Tab |
| C-01 | 列表列：公众号、绑定通道、常用指令等 |
| C-02 | update 白名单（含形象相关允许字段） |
| C-03 | 读开通/属性开关控 Agent·MCP 等 Tab |
| C-05～C-08 | 通道保存；技能/知识库/MCP 绑解 |
| C-09 | 指令分类下拉 |
| C-10 | 确认开通台调 `human/init`；企业页无入口 |
| B-02 | 无 Token 统一提示 |
| B-03 | Home factory 字段对齐 |

---

## 包 3 · P0 四页

| ID | 动作 |
| -- | ---- |
| D-01 | 技能：编辑/启停/详情（替换薄 EntCrudList） |
| D-02 | 工具：API 注册 + 代理认证；文案「供技能」 |
| D-03 | 指令 + 分类 CRUD |
| D-04 | 知识库编辑/绑人；删除验归属；zsk 导入按拍板 |
| D-05 | 默认引擎：实施时再确认 zsk/ragflow（清单勾选未写死，默认下拉可配） |

---

## 包 4 · 观测与 MCP

| ID | 动作 |
| -- | ---- |
| E-01 | `quota/overview` → usage-quota / PrivatizationOpen 只读 |
| E-02 | 统计页汇总 + 日明细（非 JSON） |
| E-03 | **收敛**企业统计 API：去掉平台型全量 ranking/structure 或不对企业暴露 |
| E-04 | MCP 凭证/探测/绑人企业级管理页 |

---

## 包 5 · Agent / 模型

| ID | 动作 |
| -- | ---- |
| F-01 | Agent **只读**列表 |
| F-02 | 模型只读 + 绑定说明/跳转通道 |
| F-03 | 企业侧通道 info 密钥脱敏 |

---

## 包 6 · 测试与文档

| ID | 动作 |
| -- | ---- |
| H-01 | 无 Token、跨企业 403、add 403、init 幂等、A-03 企业过滤、归属 IDOR、权限码 |
| H-02 | 修正爱思 API 文档：壳 ✅ / 规则·UI 按包更新 |
| H-03 | 修正 S4/S5 实施文档：薄 CRUD → 自维护目标 |

---

## 建议研发顺序（单线程）

```text
1) A-02 + A-07
2) A-03 SQL + 实体 Mapper + 企业 Controller 写入/过滤
3) A-04 + A-06
4) C 数字人详情合并基础信息 + 绑解
5) D 四页
6) E 控额/统计/MCP
7) F + H
```

每完成一包：`:core:test` 相关用例 + 编译；前端对应页联调。

---

## 进度（2026-08-12）

> 任务及进度：[2026-08-12-私有化方案任务及进度.md](./2026-08-12-私有化方案任务及进度.md)

**包 1 已完成（后端）**

| ID | 落点 |
| -- | -- |
| A-02 | `EnterpriseContextResolver` 只认 `X-Biz-Env-Token` |
| A-07 | `human/add` → `EnterpriseForbiddenException` |
| A-03 | SQL `2026-08-12-enterprise-skill-tool-command-org.sql`；实体/Mapper；企业 Controller list/insert 强制 `enterpriseId` + `groupOrgId`（列 `group_org_id`） |
| A-04 | `EnterpriseBindingScopeSupport` 扩展 skill/tool/command/mcp/channel/knowledge；写路径先 assert |
| A-06 | `EnterpriseMenuPermissionSupport` + 各企业 Controller `requirePermi`；`qlw_menu_id` 空时菜单存在即放行 |

单测：`EnterpriseContextResolverTest` / `EnterpriseBindingScopeSupportTest` / `EnterpriseMenuPermissionSupportTest`。

**上线前**：执行 A-03 SQL；企联网回填 aisi 菜单 `qlw_menu_id` 后 A-06 才按套餐硬拦。

**下一包**：本迭代包 1～6 已完成；后续按 gap 延后项（S6 / A-01 等）另开。

### 包 6 进度（2026-08-12）

| ID | 落点 |
| -- | -- |
| H-01 | 补 `human/add` 403、init 幂等、通道脱敏副本单测；既有 Resolver/归属/权限/控额用例 |
| H-02 | `2026-08-12-enterprise-api-status.md` + API 文档附录三列状态 |
| H-03 | 更新 `nxin-manage-back-ui/docs/aisi/2026-08-06-S4-S5-企业端页面接入实施.md` §2 |

### 包 5 进度（2026-08-12）

| ID | 落点 |
| -- | -- |
| F-01 | `aisi/agent`：只读列表 + 详情抽屉；跳转数字人绑定 |
| F-02 | `aisi/model`：只读模型表 + 跳转通道/数字人绑定说明 |
| F-03 | `EnterpriseChannelDesensitizeSupport`：`agent/{id}/info` 脱敏 appKey/authValue |

### 包 4 进度（2026-08-12）

| ID | 落点 |
| -- | -- |
| E-01 | `quota/overview` → `PrivatizationOpenService.getConfigBySelectedEnterprise` + `EnterpriseQuotaOverviewSupport` |
| E-02 | `aisi/statistics`：汇总卡片 + 控额表 + 问答/Token 日明细 |
| E-03 | 企业统计 API 收敛：移除 ranking/structure/model/channel 汇总端点 |
| E-04 | `aisi/mcp`：注册/编辑/凭据/探测/绑数字人；平台 MCP 只读 |

### 包 3 进度（2026-08-12）

| ID | 落点 |
| -- | -- |
| D-01 | `aisi/skill`：列表+编辑抽屉+启停，替换 EntCrudList |
| D-02 | `aisi/tool`：API URL/方法/鉴权字段，文案「供技能调用」 |
| D-03 | `aisi/command`：分类 CRUD + 指令 CRUD，分类下拉 |
| D-04/D-05 | `aisi/knowledge`：编辑/删除归属/绑数字人；新建默认引擎读开通 `kbType` |

### 包 2 进度（2026-08-12）

| ID | 落点 |
| -- | -- |
| B-02 | `request.js`：`/api/ent` 缺 Token 统一提示并阻断请求 |
| B-03 | `aisiOrgContext`：`factory.ID` / `Systems`，兼容 `childEnterpriseId` |
| C-01 | `aisi/human/index`：公众号、通道数、常用指令列 |
| C-02 | `EnterpriseHumanServiceImpl.update` 白名单 + 单测 |
| C-03 | 详情 Tab 读 `/api/ent/v1/config` attrSwitches |
| C-04 | 形象/声音并入基础信息（去掉独立形象 Tab） |
| C-05～C-09 | 详情通道/技能/知识库/MCP/指令分类可交互 |
| C-10 | 开通台已接 `initHuman`；企业页无 init 入口（维持） |
