# 工具入参 fromToken、相对默认值与 skill_detail.code — 设计补充

> 日期：2026-07-17  
> 版本：v1.4  
> 状态：已确认  
> 关联：主设计 v1.2.0  
> 决策：…；**v1.4：Agent 调 Proxy = 真实 HTTP 透传，非自定义 body 协议**  

---

## 1. 目标

1. 管理端工具「请求参数」可声明：参数是否从 `toolToken`/Session 取值、对应哪个 Session 字段。  
2. `skill_detail` 增加全局唯一 `code`，作为 Tool Proxy 的 `toolCode`。  
3. 下发 Agent 的必填入参 **不包含** `fromToken=true` 的参数；由 Proxy 注入。  
4. 业务参数支持**相对时间默认值**；Agent 未传时由 **Proxy/服务端解析**（方案 B），不下发时预计算。

---

## 2. `skill_detail.code`（唯一标识 = toolCode）

| 项 | 决策 |
|----|------|
| 列名 | `code`（库表 snake_case；Java/JSON `code`） |
| 语义 | 工具唯一编码；**与 Proxy `toolCode` 同一值** |
| 唯一性 | **全局唯一**（`uk_skill_detail_code`） |
| 命名 | **新建**：与 `function_detail.code` 相同（UUID 去横线、冲突重试）；**历史回填**：`tool_{id}`；试点可订正为语义化如 `goods_search` |
| 与 `function_detail.englishName` | **不同层**：后者是技能包；`code` 是工具（skill_detail） |
| 编辑 | **禁止用户填写/修改**；确需改走运维/订正脚本 |
| 历史数据 | 按 `id` 回填 `tool_{id}`；试点 5191 回填 `goods_search` |

### 2.1 完整 SQL（增量脚本草稿）

文件建议：`docs/sql/sqlupdate/2026/2026-07-16-skill-detail-code.sql`

```sql
-- [2026-07-16] skill_detail 增加全局唯一 code（Tool Proxy toolCode）
ALTER TABLE `skill_detail`
  ADD COLUMN `code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '工具唯一编码（Proxy toolCode）' AFTER `name`;

-- 历史回填：默认 tool_{id}；试点 goodsSearch
UPDATE `skill_detail`
SET `code` = CONCAT('tool_', `id`)
WHERE `code` = '' OR `code` IS NULL;

UPDATE `skill_detail`
SET `code` = 'goods_search'
WHERE `id` = 5191;

-- 唯一索引（回填后执行）
ALTER TABLE `skill_detail`
  ADD UNIQUE KEY `uk_skill_detail_code` (`code`);
```

### 2.2 Proxy 解析

```
POST /api/tool-proxy/v1/invoke/{toolCode}
  path.toolCode = skill_detail.code   // 例：goods_search；不在 body
  → SkillDetailDao.selectByCode(code)
  → 读 url/method/in_parameters → 按 location 拆参 → HTTP_FORWARD
```

内部 Bean（Search）仍可用 Registry 静态 `toolCode`（如 `search.conjunction`），**不占用** `skill_detail.code` 空间；约定 Search 前缀 `search.*`，与表内 code 不冲突。

---

## 2.3 调用方式：透传 Agent 真实 HTTP（对齐 skillMetaList）

Agent 读 `skillMetaList`：有 code 时 **`url` 已是 Proxy 入口**，`method` 仍为原方法；无 code 则 `url` 为下游直连地址。

```text
{method} {url}    # 例：POST /api/tool-proxy/v1/invoke/goods_search
X-Tool-Token: Bearer <toolToken>
Content-Type: application/json

{ ... 业务 body ... }
```

示例：

```http
POST /api/tool-proxy/v1/invoke/goods_search
X-Tool-Token: Bearer <toolToken>
Content-Type: application/json

{"nameLike":"温控器"}
```

Proxy：从 `HttpServletRequest` 还原各 location → 注入 fromToken → 转发 `skill_detail.url`。  
**废弃**：扁平 `args`、以及 `{header,query,body}` JSON 信封。

---
## 3. `in_parameters` 行扩展：fromToken / tokenField

落在每个请求参数对象上（方案 A），随 `inParametersList` 写入 `skill_detail.in_parameters`，**不改表结构**（JSON 内扩展）。

| 字段 | 类型 | 默认 | 说明 |
|------|------|------|------|
| `fromToken` | boolean | `false` | 是否从 toolToken Session 取值 |
| `tokenField` | string | — | `fromToken=true` 时必填；Session 字段名 |

### 3.1 `tokenField` 枚举

| 值 | Session 来源 | 注入下游时的 **键名** | 注入 **值** |
|----|--------------|----------------------|-------------|
| `userId` | `session.userId` | **本行 `name`**（常见 `boId`） | userId |
| `enterpriseId` | `session.enterpriseId` | 本行 `name` | enterpriseId |
| `groupId` | `session.groupId` | 本行 `name` | groupId |
| `humanId` | `session.humanId` | 本行 `name` | humanId |
| `humanCode` | `session.humanCode` | 本行 `name` | humanCode |
| `accountId` | `session.accountId` | 本行 `name` | accountId |
| `systems` | `session.systems` | 本行 `name` | systems |
| `factoryId` | `session.factoryId` | **`session.factoryKey`**（非本行 name） | factoryId |

### 3.2 厂级特殊规则（已确认）

- 配置写 **`tokenField: "factoryId"`**，**不要**写成 `pigFarmId`。  
- 运行时：`args.put(session.getFactoryKey(), session.getFactoryId())`。  
- `systems`→`factoryKey` 与 `WebhookVo#getFactoryKey()` 一致（1→pigFarmId … 8→duckFarmId）。  
- Session 缺 `systems`/`factoryId`/`factoryKey`：若该工具存在 `fromToken`+`factoryId` 行，视为 requiredContext 缺失 → **40302**。

### 3.3 落库示例

```json
[
  {
    "name": "boId",
    "type": "Long",
    "display_name": "用户ID",
    "location": "body",
    "required": true,
    "fromToken": true,
    "tokenField": "userId"
  },
  {
    "name": "pigFarmId",
    "type": "String",
    "display_name": "场ID",
    "location": "body",
    "required": true,
    "fromToken": true,
    "tokenField": "factoryId"
  },
  {
    "name": "nameLike",
    "type": "String",
    "display_name": "名称模糊",
    "location": "body",
    "required": true,
    "fromToken": false
  }
]
```

说明：第二行 `name` 可为文档占位（如 `pigFarmId`）；**实际注入键以 Session.factoryKey 为准**。

---

## 4. Agent 必填入参（已确认）

| 规则 | 说明 |
|------|------|
| 下发 skill-meta / 工具 schema | **过滤掉** `fromToken=true` 的参数 |
| Agent 可见/必填 | 仅 `fromToken=false`（或未声明）的业务参数 |
| 注入 | Proxy 验 Bearer toolToken 后按 `tokenField` 注入 |
| 剥离 | 客户端传入的身份键（含各类 `*FarmId`）一律丢弃后再注入 |

```
in_parameters（库）
  ├─ fromToken=false  → Agent 必填/可见 schema（可带相对默认配置，不下发时不算死日期）
  └─ fromToken=true   → 不进 Agent 必填；仅 Proxy 注入规则
```

---

## 4.1 相对时间默认值（方案 B：调用时解析）

挂在参数行上（与 `fromToken` 同级），**不改表列**。

| 字段 | 类型 | 默认 | 说明 |
|------|------|------|------|
| `defaultType` | string | `static` | `static`：沿用现有字面 `default`；`relative`：相对时间 |
| `default` | string | `""` | `static` 时的字面默认值；`relative` 时可空 |
| `defaultExpr` | string | — | `defaultType=relative` 时必填 |
| `defaultFormat` | string | `yyyy-MM-dd` | 输出格式：`yyyy-MM-dd` 或 `yyyy-MM-dd HH:mm:ss` |

### 表达式枚举（首批）

| `defaultExpr` | 含义（时区 `Asia/Shanghai`） | `yyyy-MM-dd` 示例（今天=2026-07-16） | `yyyy-MM-dd HH:mm:ss` 示例 |
|---------------|------------------------------|--------------------------------------|----------------------------|
| `today` | 今天 00:00:00 | `2026-07-16` | `2026-07-16 00:00:00` |
| `yesterday` | 昨天 00:00:00 | `2026-07-15` | `2026-07-15 00:00:00` |
| `now` | 当前时刻（仅 datetime 有意义） | 当日日期 | `2026-07-16 19:23:00` |
| `this_month_start` | 本月 1 日 00:00:00 | `2026-07-01` | `2026-07-01 00:00:00` |
| `this_month_end` | 本月最后一日 23:59:59 | `2026-07-31` | `2026-07-31 23:59:59` |
| `last_month_start` | 上月 1 日 00:00:00 | `2026-06-01` | `2026-06-01 00:00:00` |
| `last_month_end` | 上月最后一日 23:59:59 | `2026-06-30` | `2026-06-30 23:59:59` |
| `last_7_days_start` | 含今天共 7 天的起点 00:00:00 | `2026-07-10` | `2026-07-10 00:00:00` |

「最近一个月」产品文案对应：`last_month_start` / `last_month_end`（自然月上月，非滚动 30 天）。若后续要滚动 30 天，另加 `rolling_30_days_start`。

### 解析时机（已确认 B）

```
Agent 调 Proxy（args 可缺省业务时间字段）
  → 剥离身份 → 白名单
  → fromToken 注入
  → 【补默认】若 args 无该 key 或值为空：
       defaultType=static  → 填 default 字面量
       defaultType=relative → 按 defaultExpr + defaultFormat 现算
  → HTTP 代发
```

- **不下发 skill-meta 时预计算**成死日期（避免「meta 里是 6 月、实际调用已是 8 月」）。  
- meta 里可带 `defaultType`/`defaultExpr`/`defaultFormat` 供 Agent 理解「可省略，服务端会补」；**具体字符串以调用时为准**。  
- `fromToken=true` 的行：**忽略**相对/静态默认（身份只来自 Session）。  
- `required=true` 且无 Agent 传入、又无有效默认配置 → 仍 40001。

### 落库示例

```json
{
  "name": "startDate",
  "display_name": "开始时间",
  "location": "body",
  "required": false,
  "fromToken": false,
  "defaultType": "relative",
  "defaultExpr": "last_month_start",
  "defaultFormat": "yyyy-MM-dd"
}
```

### 实现要点

- 工具类建议：`RelativeDefaultValueResolver`（或挂在 `toolproxy/support`），单测覆盖月末边界（如 3 月 31 日看上月）。  
- 复用/对齐现有 `DateTimeUtils` 的 `DEFAULT_DAY_FORMAT` / `DEFAULT_DATE_TIME_FORMAT`。  
- 未知 `defaultExpr` / `defaultFormat` → 打 warn，该参数不补默认，按缺失处理。

---

## 5. 管理端 UI（工具新增/编辑）

入口：`nxin-manage-back-ui` → `Skill/DetailDialog` 请求参数表。

| 列 | 控件 | 行为 |
|----|------|------|
| 从 Token 获取 | Switch → `fromToken` | 默认关；开启后禁用默认值相对配置 |
| Token 字段 | Select → `tokenField` | `fromToken=true` 时必选 |
| 默认值类型 | Select → `defaultType` | `固定值` / `相对时间`；`fromToken` 时禁用 |
| 默认值 / 表达式 | Input 或 Select | `static`→原 `default` 输入；`relative`→表达式下拉 |
| 日期格式 | Select → `defaultFormat` | 仅 `relative` 时显示：`yyyy-MM-dd` / `yyyy-MM-dd HH:mm:ss` |
| 工具编码 | 表单顶栏 `code` | 只读展示；新建保存后自动生成 |

提示文案（建议）：

- `fromToken=true`：「该参数不作为 Agent 必填，由服务端从 Token 注入」  
- `tokenField=factoryId`：「实际参数名随场类型变为 pigFarmId / chickenFarmId 等」  
- `defaultType=relative`：「Agent 未传时，调用瞬间由服务端按表达式生成（如 2026-07-01）」

SQL/Script 工具编辑页若共用 `inParametersList`，同步上述列。

---

## 6. Proxy 运行时（由 in_parameters 推导，替代硬编码 identityInject）

对 `HTTP_FORWARD` 工具：

1. 按 `code` 加载 `skill_detail`。  
2. 解析 `in_parameters`：  
   - `fromToken=true` → 注入规则 + 加入剥离集合；并计入「该工具 requiredContext」。  
   - `fromToken=false` → args 白名单（业务参数）+ 相对/静态默认配置。  
3. 流水线：验签 → requiredContext → **剥离** → 白名单 → **fromToken 注入** → **补相对/静态默认（方案 B）** → HTTP 代发。

Phase1 Search 内部 Bean 可继续 Registry 硬编码；HTTP 工具优先走本表配置。

---

## 7. 非目标

- 不把 `datasetToken` 写入 Session / fromToken 枚举。  
- 不改 `function_detail.englishName` 语义。  
- 技能创建流程仍不走 Tool Proxy。  
- 不下发 meta 时把相对时间算成死日期（方案 A）；滚动 N 天等表达式可 Phase 后续扩。

---

## 8. 验收要点

- [ ] `skill_detail.code` 全局唯一；新建按 function_detail 规则自动生成、编辑不可改  
- [ ] 5191 `code=goods_search`；`POST .../invoke/goods_search` 可代发  
- [ ] `fromToken` 参数不出现在 Agent 必填列表  
- [ ] `tokenField=factoryId` 注入键为当前 `pigFarmId` 等，而非配置死写  
- [ ] 伪造 args.boId / pigFarmId 无效  
- [ ] Agent 不传 `startDate` 时，`last_month_start`+`yyyy-MM-dd` 在调用时补成正确月初日期  
- [ ] `defaultFormat=yyyy-MM-dd HH:mm:ss` 时月末为 `23:59:59`  
- [ ] `location=formData|query|header|path|body` 按 OpenAPI 拆参代发 
