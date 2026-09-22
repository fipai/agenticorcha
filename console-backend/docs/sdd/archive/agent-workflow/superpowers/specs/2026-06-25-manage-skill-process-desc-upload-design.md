# 管理端上传 process_desc tar 创建技能设计方案

**日期**：2026-06-25  
**范围**：agenticorcha-console-service；管理端技能创建、`process_desc` 上传、`SKILL.md` 对话修改、发布复用  
**相关现有类**：`FunctionCreatePortalController`、`FunctionPortalCreateServiceImpl`、`ProcessDescCallbackController`、`ProcessDescCallbackServiceImpl`  
**状态**：设计方案，待评审后进入实现

---

## 1. 背景

当前客户端用户创建技能走异步生成流程：

1. `FunctionCreatePortalController#saveOrUpdate` 保存技能基础信息、数据集、工具等，并写入沙箱 `skill-meta.json`。
2. 第三方生成服务生成 `process_desc` 后回调 `ProcessDescCallbackController#receiveCallback`。
3. 回调 `status=2` 时，服务端将 `processDesc` 写入 `function_property.process_desc`，并更新 `function_detail.create_state=2`。
4. 用户点击发布，`FunctionPortalCreateServiceImpl#publishSkill` 将 `process_desc` 写入沙箱 tar 文件，并更新 `state=1`、`create_state=5`。

页面移动到管理端后，原客户端方式继续保留。同时新增一种管理端创建方式：用户直接上传 tar 包作为 `process_desc`。上传后，页面允许用户通过对话修改 tar 内的 `SKILL.md`，最终复用现有发布链路完成技能发布。

## 2. 目标

1. 保留现有客户端异步生成方式，不破坏原 `/api/portal/v1/skill/create` 链路。
2. 新增管理端上传 tar 方式，直接写入 `function_property.process_desc`。
3. 上传 tar 后，服务端可解析并向前端返回 `SKILL.md`，用于页面展示和对话修改。
4. 前端提交修改后的 `SKILL.md` 后，服务端重新打 tar 并覆盖 `process_desc`。
5. 发布、删除、技能同步、OpenClaw 下发等后续链路继续基于 `function_property.process_desc`，不新增第二套发布逻辑。
6. 不向前端返回完整 tar、脚本文件内容或完整 `process_desc`。

## 3. 现有流程

### 3.1 saveOrUpdate

入口：

```java
FunctionCreatePortalController#saveOrUpdate
FunctionPortalCreateServiceImpl#saveOrUpdate
```

主要行为：

1. 新建技能时生成 `code`、`englishName`。
2. 写入 `function_detail`：
   - `state=3`：创建中。
   - `create_state=0`：技能生成中。
   - `version_type=2`：标准版技能。
3. 保存工具、数据集、属性信息。
4. 调用 `ProcessDescGenerateClient#writeSkillMetaJson` 写入沙箱 `skill-meta.json`。
5. 等待第三方生成服务回调。

### 3.2 receiveCallback

入口：

```java
ProcessDescCallbackController#receiveCallback
ProcessDescCallbackServiceImpl#handleThirdPartyCallback
```

回调状态：

| status | create_state | 含义 |
|---|---:|---|
| 1 | 1 | 初步创建完成 |
| 2 | 2 | 创建完成，写入 `process_desc` |
| 3 | 3 | 创建失败 |
| 4 | 4 | 基础数据生成完成，但后续失败 |

`status=2` 时：

1. 校验 `processDesc` 非空。
2. 写入 `function_property.process_desc`。
3. 调用 `FunctionPropertySkillMdService#syncFromProcessDescIfStandard` 回填 `skill_md_description`。
4. 更新 `function_detail.create_state=2`。
5. 清缓存，发布技能变更事件。

### 3.3 publishSkill

入口：

```java
FunctionCreatePortalController#publishSkill
FunctionPortalCreateServiceImpl#publishSkill
```

发布前置条件：

1. 技能存在且未删除。
2. `create_state=2`。
3. `process_desc` 非空。

发布行为：

1. 读取 `function_property.process_desc`。
2. 调用 `ProcessDescGenerateClient#writeTarFile` 写入沙箱：
   - 系统级：`/app/skills/{englishName}.tar`
   - 个人级：`/app/skills/{ownerId}_{englishName}.tar`
3. 更新：
   - `function_detail.state=1`
   - `function_detail.create_state=5`
4. 清缓存，发布技能变更事件。

## 4. 新增流程

新增管理端上传 tar 创建流程：

```text
1. 管理端保存技能基础信息
   saveOrUpdate -> 返回 code、functionId、englishName

2. 用户上传 tar
   upload process_desc tar -> 校验 tar -> Base64 -> 写入 function_property.process_desc
   -> 更新 create_state=2

3. 页面读取 SKILL.md
   从 process_desc 解析 tar，只返回 SKILL.md 内容

4. 用户通过对话修改 SKILL.md
   前端提交新 SKILL.md -> 服务端替换 tar 内 SKILL.md -> 重新 Base64
   -> 覆盖 process_desc

5. 用户发布技能
   复用 publishSkill
```

新旧方式仅 `process_desc` 来源不同：

```text
旧方式：skill-meta.json -> 第三方生成服务 -> callback -> process_desc 落库
新方式：用户上传 tar -> 后端校验/编码 -> process_desc 落库
```

## 5. API 设计

### 5.1 管理端保存技能基础信息

建议新增管理端路径：

```text
POST /api/manage/v1/skill/create/saveAndUpdate
```

内部复用：

```java
FunctionPortalCreateService#saveOrUpdate
```

说明：

1. 原 `/api/portal/v1/skill/create/saveAndUpdate` 保留。
2. 管理端 Controller 负责路径、登录上下文、管理端权限校验。
3. 保存成功后返回 `code`、`functionId`、`state`、`createState`、`englishName`。

### 5.2 上传 process_desc tar

```text
POST /api/manage/v1/skill/create/process-desc/upload
Content-Type: multipart/form-data
```

请求参数：

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| code | String | 是 | 技能 code |
| file | MultipartFile | 是 | tar 文件 |

返回示例：

```json
{
  "code": "xxx",
  "functionId": 123,
  "createState": 2,
  "processDescEmpty": false,
  "processSummary": "解析后的 SKILL.md 摘要",
  "processDescSha256": "..."
}
```

服务端处理：

1. 校验登录用户。
2. 根据 `code` 查询技能。
3. 校验技能未删除、标准版、当前用户有编辑权限。
4. 校验文件非空、后缀为 `.tar`、大小不超过配置限制。
5. 解 tar 校验：
   - 必须存在 `SKILL.md`。
   - 禁止绝对路径。
   - 禁止 `../` 路径穿越。
   - 限制 entry 数量。
   - 限制单文件大小和总大小。
6. 将 tar 原始 bytes 做 Base64，写入 `function_property.process_desc`。
7. 调用 `FunctionPropertySkillMdService#syncFromProcessDescIfStandard`。
8. 更新 `function_detail.create_state=2`。
9. 清缓存，发布 `FunctionChangedEventPublisher.publishChanged(functionId)`。

### 5.3 查询 SKILL.md

```text
GET /api/manage/v1/skill/create/process-desc/skill-md?code=xxx
```

返回示例：

```json
{
  "code": "xxx",
  "functionId": 123,
  "skillMd": "---\nname: xxx\n...",
  "processDescSha256": "...",
  "processSummary": "..."
}
```

说明：

1. 只返回 `SKILL.md`。
2. 不返回 `scripts/` 文件内容。
3. 不返回完整 `process_desc`。

### 5.4 保存修改后的 SKILL.md

```text
POST /api/manage/v1/skill/create/process-desc/skill-md
Content-Type: application/json
```

请求示例：

```json
{
  "code": "xxx",
  "skillMd": "---\nname: xxx\n...",
  "baseSha256": "前端打开页面时拿到的 processDescSha256"
}
```

服务端处理：

1. 查询技能和当前 `process_desc`。
2. 校验当前用户有编辑权限。
3. 校验 `baseSha256` 是否与当前 `process_desc` 一致；不一致则返回“内容已被修改，请刷新后重试”。
4. 解析当前 tar。
5. 用新 `skillMd` 替换 tar 内 `SKILL.md`。
6. 保留 tar 内其他文件，例如 `scripts/`。
7. 重新打 tar，Base64 后覆盖 `function_property.process_desc`。
8. 同步 `skill_md_description`。
9. 更新状态：
   - 未发布技能：`state=3`，`create_state=2`。
   - 已发布技能：`state=1` 保持，`create_state=2`，表示存在待发布变更。
10. 清缓存，发布技能变更事件。

返回示例：

```json
{
  "code": "xxx",
  "functionId": 123,
  "createState": 2,
  "processDescSha256": "...",
  "processSummary": "..."
}
```

### 5.5 发布技能

建议管理端新增路径：

```text
POST /api/manage/v1/skill/create/publish
```

内部复用：

```java
FunctionPortalCreateService#publishSkill
```

发布前仍要求：

```text
create_state = 2
process_desc 非空
```

## 6. 服务设计

### 6.1 ProcessDescManageService

建议新增：

```java
ProcessDescManageService
```

职责：

1. 上传 tar。
2. 解析 `SKILL.md`。
3. 保存修改后的 `SKILL.md`。
4. 校验编辑权限。
5. 更新 `process_desc` 和 `create_state`。

接口示例：

```java
SysResult<?> uploadProcessDescTar(String code, MultipartFile file, Long boId);

SysResult<?> getSkillMd(String code, Long boId);

SysResult<?> updateSkillMd(ProcessDescSkillMdUpdateRequest request, Long boId);
```

### 6.2 ProcessDescTarSupport

建议新增：

```java
ProcessDescTarSupport
```

职责：

1. 校验 tar。
2. 提取 `SKILL.md`。
3. 替换 `SKILL.md` 并重新打 tar。
4. 计算 SHA-256。

现有 `SkillMdDescriptionSupport` 偏展示和 frontmatter description 解析，不建议继续承载上传校验、重打包等职责。可以让 `ProcessDescTarSupport` 复用其中的摘要/description 解析逻辑，或后续将公共逻辑迁移出来。

### 6.3 权限校验

上传 tar 和编辑 `SKILL.md` 时，应复用现有技能归属规则：

1. 技能不存在或已删除：拒绝。
2. 非标准版技能：拒绝。
3. 系统级技能：校验创建人或管理端权限。
4. 个人级技能：校验 `owner_id == 当前 boId`，或管理端具备代管权限。
5. 已绑定数字人的技能允许修改，但发布后会影响下发，建议产品确认是否加二次确认。

## 7. 状态流转

### 7.1 上传 tar 成功

写入：

```text
function_property.process_desc = base64(tar)
function_detail.create_state = 2
```

新建未发布技能：

```text
state = 3
create_state = 2
```

已发布技能重新上传 tar：

```text
state = 1
create_state = 2
```

### 7.2 修改 SKILL.md 成功

同上传成功，保持：

```text
create_state = 2
```

页面可展示发布按钮。

### 7.3 发布成功

沿用现有：

```text
state = 1
create_state = 5
```

### 7.4 上传失败

不覆盖旧 `process_desc`。新建技能可返回失败并保持原 `create_state`，不写入半成品 tar。

## 8. 数据库设计

本方案不需要新增表字段。

继续使用：

```text
function_property.process_desc
function_property.skill_md_description
function_detail.state
function_detail.create_state
```

如后续需要记录上传历史、对话修改历史、回滚版本，可新增历史表；第一阶段不做。

## 9. 安全与稳定性

上传 tar 必须做安全校验：

1. 限制文件大小。
2. 限制 tar entry 数量。
3. 限制总解包大小。
4. 禁止绝对路径。
5. 禁止 `../`。
6. 禁止空 `SKILL.md`。
7. 不执行 tar 内任何脚本。
8. 不将 `scripts/` 内容返回前端。
9. 日志中禁止打印完整 `process_desc`、完整 tar Base64、敏感脚本内容。

并发控制：

1. 查询 `SKILL.md` 时返回 `processDescSha256`。
2. 保存修改时携带 `baseSha256`。
3. 如果当前 hash 与提交 hash 不一致，拒绝覆盖。

## 10. 对现有逻辑影响

### 10.1 不变部分

1. 原 portal 创建流程不变。
2. `ProcessDescCallbackController#receiveCallback` 不变。
3. `publishSkill` 逻辑基本不变。
4. `deleteSkill` 逻辑不变。
5. OpenClaw 下发仍读取 `function_property.process_desc`。
6. 技能同步仍读取 `function_property.process_desc`。

### 10.2 需要调整部分

1. 新增管理端 Controller。
2. 新增上传 tar 和编辑 `SKILL.md` Service。
3. 新增 tar 安全校验与重打包工具。
4. 管理端详情接口可增加 `processDescSha256`，方便前端并发控制。
5. 如果已发布技能修改后需要重新发布，详情按钮展示逻辑要识别 `state=1 && create_state=2`。

## 11. 推荐落地顺序

1. 新增 `ProcessDescTarSupport`，完成 tar 校验、提取、替换、打包、hash。
2. 新增 `ProcessDescManageService`。
3. 新增管理端上传接口。
4. 新增管理端查询/保存 `SKILL.md` 接口。
5. 管理端发布接口复用现有 `publishSkill`。
6. 补充单元测试：
   - 正常 tar 上传。
   - 缺少 `SKILL.md`。
   - 路径穿越。
   - 空文件。
   - 替换 `SKILL.md` 后 `scripts/` 保留。
   - hash 冲突拒绝覆盖。
7. 前端接入：
   - 保存基础信息。
   - 上传 tar。
   - 展示 `SKILL.md`。
   - 对话修改并保存。
   - 发布。
