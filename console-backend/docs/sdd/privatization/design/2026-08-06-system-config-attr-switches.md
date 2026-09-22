# 开通台 · 系统配置（权限版本 / 数字人 / 属性开关）

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-06 |
| **状态** | 实施中 |
| **关联** | [`2026-08-06-open-console-wizard-ux.md`](./2026-08-06-open-console-wizard-ux.md) |

---

## 1. 向导顺序（调整）

```text
选组织 → 选规格开通 → 系统配置 → 授额度（由配额开关控制）
```

- 权限版本默认 **旧版 `legacy`**；另设 **配额开关** `attr_switches.quotaEnabled`（默认开）。切到新版时建议关配额，仍可手动打开。
- 开通写主档时默认 `grantQuota=false`；仅配额开时在授额步保存后落配额。
- 大流程不变：选组织 → 开通 → 系统配置 → 授额度（关开关则跳过授额）。

---

## 2. 系统配置步骤

1. **权限版本**：`legacy`（旧版）/ `data-space`（新版）
2. **初始化数字人**（企业作用域）：写入 `human_id` / `human_init_status`；输出侧解析 `human.code`
3. **企业端数字人属性开关**（存 `attr_switches_json`）：

| 键 | 含义 | 说明 |
|----|------|------|
| `quotaEnabled` | 配额总开关 | bool，默认 true；控制是否进入授额 |
| `channelEnabled` | 通道管理 | bool |
| `voiceEnabled` | 声音配置 | bool；开启后选现有 `voiceType`/`voiceId` |
| `knowledgeEnabled` | 知识库 | bool；开启后必选 `kbType`=`ZSK`\|`Ragflow`（同步 `kb_engine`） |
| `mcpEnabled` | MCP 配置 | bool |
| `skillEnabled` | 技能管理 | bool |

默认：通道/声音/知识库/技能 **开**，MCP **关**；`kbType=ZSK`。

---

## 3. 企业配置输出 API

### 3.1 平台管理端（开通台预览 / 运营）

`GET /api/manage/v1/privatization/enterprise-config?productActivationId=`  
或 `?scopeType=&scopeId=`（取该作用域最新有效开通）

响应含：数字人 code、权限版本、属性开关、配额及当前用量、开通时间与开通记录列表。

### 3.2 用户端（按当前选中企业）

`GET /api/ent/v1/config?enterpriseId={当前选中企业ID}&groupId={可选}`

| 项 | 说明 |
|----|------|
| 鉴权 | CAS 登录；**不依赖** BizEnv Token |
| 参数 | `enterpriseId` 必填；`groupId` 可选（企业无开通时回退查集团开通） |
| 命中 | 优先 `ENTERPRISE`+enterpriseId 最新有效主档；否则 `GROUP`+groupId |
| 响应 | 与管理端 `EnterpriseConfigVo` 同结构（权限/attrSwitches/数字人/配额包+used） |

前端封装：`src/api/aisi/config.ts` → `getEntOpenConfig({ enterpriseId, groupId })`（`skipBizEnvToken`）。
