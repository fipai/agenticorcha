# 门户 AI 大脑 v2 — 分页技能列表接口

面向 **前端联调** 与 **接口测试**：v2 分页接口统一在路径中含 **`/page/`** 段，与 v1 非分页接口区分。

**路径前缀：** `/api/portal/v2/skill/ai-brain`

**通用约定**

- 完整 URL：`{网关或域名}/api/portal/v2/skill/ai-brain/...`
- `POST` 请求体：`Content-Type: application/json`
- 外层响应均为 `SysResult`：`code === 0` 成功，`data` 为业务数据
- 分页：`pageNum` 从 **1** 开始；`pageSize` 默认 **10**
- `boId` 由服务端根据登录态写入，**前端勿传**

**联调文件：** 仓库 [`http/FunctionAIBrainPortalV2Controller.http`](../../../http/SkillAIBrainPortalV2Controller.http)（IntelliJ / VS Code REST Client 可直接运行）

---

## 一、接口索引

| 模块 | 说明 | 需登录 | 方法 | 完整路径 |
|------|------|--------|------|----------|
| 我创建的 | 当前用户自建技能，分页 | 是 | `POST` | `/api/portal/v2/skill/ai-brain/page/function/list/my-options` |
| 企业技能 | 企业功能一级分类 Tab（全量） | 是 | `POST` | `/api/portal/v2/skill/ai-brain/home/enterprise/category/all` |
| 企业技能 | 企业技能列表 + 订阅态，分页 | 是 | `POST` | `/api/portal/v2/skill/ai-brain/page/home/enterprise/skill/list` |
| 推荐技能 | 全量推荐技能，分页 | 否 | `POST` | `/api/portal/v2/skill/ai-brain/page/list/recommended` |

**与 v1 对照**

| v2（分页/全量） | v1（非分页，逻辑参考） |
|----------------|------------------------|
| `POST .../page/function/list/my-options` | `POST .../v1/.../function/list/my-options`（含技能商店段） |
| `POST .../home/enterprise/category/all` | 企业功能树一级分类（新增，独立接口） |
| `POST .../page/home/enterprise/skill/list` | 数据源：`enterprise-functions/tree` |
| `POST .../page/list/recommended` | `POST .../v1/.../list/recommended` |

---

## 二、公共请求体 `FunctionAIBrainParam`

继承 `PageInfo`，下列字段按接口选用。

### 2.1 分页

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `pageNum` | number | 否 | 页码，从 1 开始，默认 1 |
| `pageSize` | number | 否 | 每页条数，默认 10 |

### 2.2 业务字段（按接口）

| 字段 | 类型 | 适用接口 | 说明 |
|------|------|----------|------|
| `groupId` | number | 我创建的、企业技能 | 集团 id，**必填** |
| `enterpriseId` | number | 企业技能 | 企业 id，**必填** |
| `categoryId` | string | 企业技能 | 一级分类 id，对应开放平台 `category_id`；不传则不过滤分类 |
| `name` | string | 企业技能 | 技能名称搜索，透传为企业功能树 `search` |
| `keywords` | string | 企业技能 | `name` 为空时作为 `search` |
| `isFarm` | boolean | 我创建的 | `true` 含场级；`false`/未传 排除场级技能 |

---

## 三、我创建的（分页）

### 3.1 基本信息

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v2/skill/ai-brain/page/function/list/my-options` |
| **需登录** | 是 |
| **业务说明** | 仅返回当前用户 **自建** 技能：用户级（`ownerType=2`）+ 系统级且 `create_bo_id=当前用户`（`ownerType=1`）；**不含** v1 同路径下的「技能商店」段；按 `code` 去重；排除已删除（`state=-1`） |

### 3.2 请求示例

**最简（首页第一页）**

```json
{
  "pageNum": 1,
  "pageSize": 10,
  "groupId": 957025251000000
}
```

**非场视角（不返回场级技能）**

```json
{
  "pageNum": 1,
  "pageSize": 20,
  "groupId": 957025251000000,
  "isFarm": false
}
```

### 3.3 失败示例

| 场景 | `msg` |
|------|-------|
| 未登录 | `用户未登录` |
| 未传 `groupId` | `集团id不能为空` |

### 3.4 响应 `data`

| 字段 | 类型 | 说明 |
|------|------|------|
| `total` | number | 符合条件的总条数（分页前） |
| `list` | array | 当前页，`FunctionSimpleDetailVo[]` |

**`list` 元素主要字段**

| 字段 | 类型 | 说明 |
|------|------|------|
| `id` | number | 技能 id |
| `functionCode` | string | 编码 |
| `functionName` | string | 名称 |
| `functionIcon` | string | 图标 |
| `functionDescription` | string | 描述 |
| `functionTypeName` | string | 固定为 **`我创建的`** |
| `ownerType` | number | `1` 系统级 `2` 用户级 |
| `state` | number | `-1` 删除 `0` 下线 `1` 已发布 等 |
| `isFarmFunction` | boolean | 是否场级 |
| `allowDelete` | boolean | 当前用户是否可门户删除 |
| `updateTime` | string | 更新时间 |

### 3.5 响应示例

```json
{
  "code": 0,
  "msg": "",
  "data": {
    "total": 2,
    "list": [
      {
        "id": 10001,
        "functionCode": "my_skill_001",
        "functionName": "猪场生产报告",
        "functionIcon": "https://example.com/icon.png",
        "functionDescription": "自定义生产分析技能",
        "functionTypeName": "我创建的",
        "ownerType": 2,
        "state": 1,
        "isFarmFunction": false,
        "allowDelete": true,
        "updateTime": "2026-06-20 10:00:00"
      }
    ]
  }
}
```

---

## 四、企业技能 — 分类 Tab（全量）

### 4.1 基本信息

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v2/skill/ai-brain/home/enterprise/category/all` |
| **需登录** | 是 |
| **业务说明** | 拉取企业功能树后展平，返回 **有一级分类下至少一个技能叶子** 的分类 Tab；**不分页**；与列表接口分离，前端进入「企业技能」区块时先调本接口渲染 Tab |

**依赖配置：** 同列表接口，需 Apollo `skillConfig.businessDomainRels`。

### 4.2 请求示例

```json
{
  "groupId": 957025251000000,
  "enterpriseId": 123456789000000
}
```

### 4.3 失败示例

| 场景 | `msg` |
|------|-------|
| 未登录 | `用户未登录` |
| 未传 `groupId` | `集团id不能为空` |
| 未传 `enterpriseId` | `企业id不能为空` |

### 4.4 响应 `data`

**类型：** 数组 `category[]`（非 `{ total, list }` 包装）

| 字段 | 类型 | 说明 |
|------|------|------|
| `id` | string | 分类 id |
| `name` | string | 分类名称 |
| `full_name` | string | 完整名称（若有） |
| `node_type` | string | 固定 `category` |

### 4.5 响应示例

```json
{
  "code": 0,
  "msg": "",
  "data": [
    {
      "id": "cat_analysis_001",
      "name": "分析",
      "full_name": "分析",
      "node_type": "category"
    },
    {
      "id": "cat_collab_002",
      "name": "协同",
      "full_name": "协同",
      "node_type": "category"
    }
  ]
}
```

---

## 五、企业技能 — 列表（分页）

### 5.1 基本信息

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v2/skill/ai-brain/page/home/enterprise/skill/list` |
| **需登录** | 是 |
| **业务说明** | 调用开放平台 **`enterprise-functions/tree`**；展平为 privilege 叶子；映射本地 `function_id`；当前页批量查 **订阅态**；**不返回分类 Tab**（请调 **第四章**） |

**依赖配置：** Apollo `ai.brain.architecture.privileges.config` → `skillConfig.businessDomainRels`。

### 5.2 请求示例

**首页第一页（全部分类）**

```json
{
  "pageNum": 1,
  "pageSize": 10,
  "groupId": 957025251000000,
  "enterpriseId": 123456789000000
}
```

**按分类 Tab 筛选**

```json
{
  "pageNum": 1,
  "pageSize": 10,
  "groupId": 957025251000000,
  "enterpriseId": 123456789000000,
  "categoryId": "cat_analysis_001"
}
```

**带搜索（名称）**

```json
{
  "pageNum": 1,
  "pageSize": 10,
  "groupId": 957025251000000,
  "enterpriseId": 123456789000000,
  "name": "产活仔"
}
```

### 5.3 失败示例

| 场景 | `msg` |
|------|-------|
| 未登录 | `用户未登录` |
| 未传 `groupId` | `集团id不能为空` |
| 未传 `enterpriseId` | `企业id不能为空` |

### 5.4 响应 `data`

| 字段 | 类型 | 说明 |
|------|------|------|
| `total` | number | 当前筛选条件下技能总条数（分页前） |
| `list` | array | 当前页技能项 |

**`list` 元素（权限树 privilege 节点 + 扩展字段）**

| 字段 | 类型 | 说明 |
|------|------|------|
| `id` | string | 开放平台权限/功能外部 id |
| `name` | string | 技能名称 |
| `node_type` | string | 固定 `privilege` |
| `icon` | string | 图标（树节点原字段，若有） |
| `skillId` | number | 本地 `function_detail.id`；无绑定时可能缺失 |
| `category_id` | string | 所属一级分类 id |
| `category_name` | string | 所属一级分类名称 |
| `subscribed` | boolean | 当前用户在该 enterprise/group 下是否已订阅 |
| `subscribeCount` | number | 真实订阅人数（`skill_subscribe_stat.user_dedup_count`，无 stat 行为 0） |
| `children` | array | 固定 `[]` |

### 5.5 响应示例

```json
{
  "code": 0,
  "msg": "",
  "data": {
    "total": 25,
    "list": [
      {
        "id": "uni_sphere_ext_888",
        "name": "连续两胎分析-产活仔数",
        "node_type": "privilege",
        "icon": "https://example.com/skill.png",
        "skillId": 20088,
        "category_id": "cat_analysis_001",
        "category_name": "分析",
        "subscribed": true,
        "subscribeCount": 1200,
        "children": []
      }
    ]
  }
}
```

---

## 六、推荐技能（分页）

### 6.1 基本信息

| 项目 | 说明 |
|------|------|
| **完整路径** | `POST /api/portal/v2/skill/ai-brain/page/list/recommended` |
| **需登录** | **否** |
| **业务说明** | 与 v1 `/list/recommended` 相同查询条件：`is_recommended=1`、`state=1`、系统级、已绑定权限中心；按 `recommend_update_time` 倒序；**数据库分页**（非 Redis 全量缓存） |

### 6.2 请求示例

**第一页（默认 pageSize）**

```json
{
  "pageNum": 1,
  "pageSize": 10
}
```

**空 body**

请求体可省略，或传 `{}`；服务端按 `pageNum=1`、`pageSize=10` 处理。

### 6.3 响应 `data`

| 字段 | 类型 | 说明 |
|------|------|------|
| `total` | number | 推荐技能总数 |
| `list` | array | 当前页，`FunctionDetailVo[]` |

**`list` 元素：** 字段与 v1 推荐列表、[`AI大脑常用指令-门户接口.md`](./AI大脑常用指令-门户接口.md) **附录 A** 一致。常用展示字段：

| 字段 | 说明 |
|------|------|
| `id` / `code` / `name` / `description` / `icon` | 基础信息 |
| `functionPropertyParam.isRecommended` | 是否推荐 |
| `functionPropertyParam.recommendUpdateTime` | 推荐更新时间 |
| `functionPropertyParam.virtualNum` | 虚拟订阅数（展示用，非真实订阅） |
| `functionPropertyParam.showcaseBadgeText` | 角标文案（如「热门」「精选」） |
| `homepageFunctionNameStr` | 首页分类名称（若有绑定） |

### 6.4 响应示例

```json
{
  "code": 0,
  "msg": "",
  "data": {
    "total": 48,
    "list": [
      {
        "id": 30001,
        "code": "inventory_analysis",
        "name": "存栏分析",
        "description": "实时存栏数据统计与分析",
        "icon": "https://example.com/recommend.png",
        "state": 1,
        "type": 1,
        "functionPropertyParam": {
          "isRecommended": 1,
          "recommendUpdateTime": "2026-06-25 15:30:00",
          "virtualNum": 1200,
          "showcaseBadgeText": "热门"
        }
      }
    ]
  }
}
```

---

## 七、前端对接要点

1. **分页 UI：** 使用 `data.total` 驱动总页数；翻页只改 `pageNum`/`pageSize` 重新请求。
2. **我创建的 vs v1：** v1 `my-options` 含「技能商店」；v2 仅自建，标签 `functionTypeName === "我创建的"`。
3. **企业技能：** 先调 **`/home/enterprise/category/all`** 拿 Tab；切换 Tab 时对 **`/page/home/enterprise/skill/list`** 传 `categoryId` 并 `pageNum` 置 1。
4. **订阅按钮：** 企业技能列表用 `subscribed` 控制状态；`subscribeCount` 为真实去重订阅人数（可格式化为「1.2k 订阅」）；订阅/退订调 v1 `/api/portal/v1/skill/subscribe`。
5. **推荐角标：** `showcaseBadgeText` 等字段见附录；与 `subscribeCount` 无关。

---

## 八、curl 快速测试

将 `{host}`、`{cookie}` 替换为实际环境；`groupId`/`enterpriseId` 替换为有效值。

```bash
# 我创建的
curl -X POST "{host}/api/portal/v2/skill/ai-brain/page/function/list/my-options" \
  -H "Content-Type: application/json" \
  -H "Cookie: {cookie}" \
  -d '{"pageNum":1,"pageSize":10,"groupId":957025251000000}'

# 企业技能 — 分类 Tab
curl -X POST "{host}/api/portal/v2/skill/ai-brain/home/enterprise/category/all" \
  -H "Content-Type: application/json" \
  -H "Cookie: {cookie}" \
  -d '{"groupId":957025251000000,"enterpriseId":123456789000000}'

# 企业技能 — 列表
curl -X POST "{host}/api/portal/v2/skill/ai-brain/page/home/enterprise/skill/list" \
  -H "Content-Type: application/json" \
  -H "Cookie: {cookie}" \
  -d '{"pageNum":1,"pageSize":10,"groupId":957025251000000,"enterpriseId":123456789000000}'

# 推荐技能（无需 Cookie）
curl -X POST "{host}/api/portal/v2/skill/ai-brain/page/list/recommended" \
  -H "Content-Type: application/json" \
  -d '{"pageNum":1,"pageSize":10}'
```
