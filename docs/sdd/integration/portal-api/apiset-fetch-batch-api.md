# ApiSet 查询接口文档

### 农信域名

测试：https://rs.t.nxin.com

生产：https://rs.nxin.com

### 养猪大脑域名

测试：https://ed.t.nxin.com

生产：https://ed.nxin.com

## 1、获取单个接口集详情

### 1.1、请求方式

GET

### 1.2、地址

`/apiset/fetch`

### 1.3、权限

携带 Bearer Token（JWT RS256 认证），需登录（`has_permissions[1]`）

### 1.4、请求参数

#### Query Parameters

| 字段名 | 类型   | 必填 | 说明               |
| ------ | ------ | ---- | ------------------ |
| id     | string | 是   | ApiSet 的 ObjectId |

#### Path Parameters

无

#### Body Parameters

无

### 1.5、返回结果

| 一级字段 | 二级字段         | 三级字段 | 四级字段 | 类型           | 名称             | 备注                                |
| -------- | ---------------- | -------- | -------- | -------------- | ---------------- | ----------------------------------- |
| message  |                  |          |          | string         | 信息             | 成功时为空字符串                    |
| status   |                  |          |          | u32            | 状态码           | 1=成功，0=失败                      |
| data     |                  |          |          | object\|null   | 数据             | 未找到时为空字符串                  |
|          | _id              |          |          | string         | 标识             | ObjectId 序列化字符串               |
|          | name             |          |          | string         | 名称             |                                     |
|          | use_to           |          |          | i8             | 功能类型         | 1=增，2=删，3=改，4=查              |
|          | type             |          |          | i32            | 文件类型         | 1=API集，2=文件夹                   |
|          | api_type         |          |          | i32            | API类型          | 默认0                               |
|          | transport        |          |          | string         | 传输协议         | `"http"` 或 `"websocket"`，默认http |
|          | method           |          |          | i8             | 请求方式         | 1=GET，2=POST                       |
|          | url              |          |          | string         | 请求地址         |                                     |
|          | dynamic          |          |          | bool           | 动态字段         |                                     |
|          | cache            |          |          | bool           | 是否缓存         | 可空                                |
|          | is_cookie        |          |          | bool           | 是否传递cookie   | 可空                                |
|          | is_token         |          |          | bool           | 是否传递令牌     | 可空                                |
|          | is_user_info     |          |          | bool           | 是否传递用户信息 | 可空                                |
|          | is_report        |          |          | bool           | 是否自定义报表   | 可空                                |
|          | cache_timeout    |          |          | i64            | 缓存时间         | 可空，单位毫秒                      |
|          | timeout          |          |          | u64            | 超时时间         | 可空，单位毫秒                      |
|          | headers          |          |          | Kv[]           | 请求头           | 可空                                |
|          |                  | key      |          | string         | 键               |                                     |
|          |                  | value    |          | string         | 值               |                                     |
|          |                  | desc     |          | string         | 描述             | 可空                                |
|          | params           |          |          | Kv[]           | 请求参数         | 可空，结构同 headers                |
|          | body_classify    |          |          | i8             | body类型         | 可空                                |
|          | form_data        |          |          | Kv[]           | formdata         | 可空，结构同 headers                |
|          | json             |          |          | Bson           | raw-json         | 可空                                |
|          | json_desc        |          |          | Kv[]           | json描述         | 可空                                |
|          | permissions      |          |          | Permi[]        | 数据权限         | 可空                                |
|          | code             |          |          | string         | 编码             | 可空                                |
|          | remarks          |          |          | string         | 备注             | 可空                                |
|          | is_async         |          |          | i8             | 是否异步         | 可空                                |
|          | tag              |          |          | string[]       | 自定义标签       | 可空                                |
|          | elements         |          |          | Bson           | 预留字段         | 可空                                |
|          | fields           |          |          | Field[]        | 字段信息         | 可空                                |
|          | pid              |          |          | string         | 父级Id           | 可空                                |
|          | created_by       |          |          | string         | 创建人           | 可空                                |
|          | created_at       |          |          | DateTime       | 创建时间         | 可空                                |
|          | updated_by       |          |          | string         | 修改人           | 可空                                |
|          | updated_at       |          |          | DateTime       | 修改时间         | 可空                                |
|          | app_id_arr       |          |          | string[]       | 关联appids       | 可空                                |
|          | is_federation    |          |          | bool           | 联合接口集       | 可空                                |
|          | federations      |          |          | Federation      | 联合数据集合     | 可空                                |
|          | auto_fill        |          |          | bool           | 是否自动填充     | 可空                                |
|          | load_balancer    |          |          | LoadBalancerConfig | 负载均衡配置 | 可空                                |

返回示例：

**成功**

```json
{
  "message": "",
  "status": 1,
  "data": {
    "_id": "6507f1e2c9a77d0001000001",
    "name": "示例接口",
    "use_to": 4,
    "type": 1,
    "api_type": 0,
    "transport": "http",
    "method": 2,
    "url": "https://api.example.com/data",
    "dynamic": false,
    "cache": false,
    "cache_timeout": null,
    "timeout": null,
    "headers": null,
    "params": null,
    "body_classify": null,
    "form_data": null,
    "json": null,
    "json_desc": null,
    "permissions": null,
    "code": null,
    "remarks": null,
    "is_async": null,
    "tag": null,
    "elements": null,
    "fields": null,
    "pid": null,
    "created_by": "user001",
    "created_at": "2024-01-01T08:00:00+08:00",
    "updated_by": "user001",
    "updated_at": "2024-01-01T08:00:00+08:00",
    "app_id_arr": null,
    "is_federation": null,
    "federations": null,
    "auto_fill": null,
    "load_balancer": null,
    "is_cookie": null,
    "is_token": null,
    "is_user_info": null,
    "is_report": null
  }
}
```

**未找到**

```json
{
  "message": "Invalid operation",
  "status": 0,
  "data": ""
}
```

### 1.6、错误码说明

| HTTP 状态码 | 说明                     |
| ----------- | ------------------------ |
| 200         | 请求成功（status=0 为业务失败） |
| 400         | 请求参数错误或查询异常    |
| 401         | 未认证                   |
| 403         | 无权限                   |

---

## 2、批量获取接口集详情

### 2.1、请求方式

GET

### 2.2、地址

`/apiset/batch`

### 2.3、权限

携带 Bearer Token（JWT RS256 认证），需登录（`has_permissions[1]`）

### 2.4、请求参数

#### Query Parameters

| 字段名 | 类型   | 必填 | 说明                            |
| ------ | ------ | ---- | ------------------------------- |
| ids    | string | 是   | 多个Id，以英文逗号分隔 |

#### Path Parameters

无

#### Body Parameters

无

### 2.5、返回结果

| 一级字段 | 二级字段         | 三级字段 | 四级字段 | 类型           | 名称             | 备注                                |
| -------- | ---------------- | -------- | -------- | -------------- | ---------------- | ----------------------------------- |
| message  |                  |          |          | string         | 信息             | 成功时为空字符串                    |
| status   |                  |          |          | u32            | 状态码           | 1=成功，0=失败                      |
| data     |                  |          |          | array          | 数据列表         | ApiSet 对象数组，结构同"获取单个"   |
|          | _id              |          |          | string         | 标识             | ObjectId 序列化字符串               |
|          | name             |          |          | string         | 名称             |                                     |
|          | use_to           |          |          | i8             | 功能类型         | 1=增，2=删，3=改，4=查              |
|          | type             |          |          | i32            | 文件类型         | 1=API集，2=文件夹                   |
|          | api_type         |          |          | i32            | API类型          | 默认0                               |
|          | transport        |          |          | string         | 传输协议         | `"http"` 或 `"websocket"`，默认http |
|          | method           |          |          | i8             | 请求方式         | 1=GET，2=POST                       |
|          | url              |          |          | string         | 请求地址         |                                     |
|          | dynamic          |          |          | bool           | 动态字段         |                                     |
|          | cache            |          |          | bool           | 是否缓存         | 可空                                |
|          | is_cookie        |          |          | bool           | 是否传递cookie   | 可空                                |
|          | is_token         |          |          | bool           | 是否传递令牌     | 可空                                |
|          | is_user_info     |          |          | bool           | 是否传递用户信息 | 可空                                |
|          | is_report        |          |          | bool           | 是否自定义报表   | 可空                                |
|          | cache_timeout    |          |          | i64            | 缓存时间         | 可空                                |
|          | timeout          |          |          | u64            | 超时时间         | 可空                                |
|          | headers          |          |          | Kv[]           | 请求头           | 可空                                |
|          | params           |          |          | Kv[]           | 请求参数         | 可空                                |
|          | body_classify    |          |          | i8             | body类型         | 可空                                |
|          | form_data        |          |          | Kv[]           | formdata         | 可空                                |
|          | json             |          |          | Bson           | raw-json         | 可空                                |
|          | json_desc        |          |          | Kv[]           | json描述         | 可空                                |
|          | permissions      |          |          | Permi[]        | 数据权限         | 可空                                |
|          | code             |          |          | string         | 编码             | 可空                                |
|          | remarks          |          |          | string         | 备注             | 可空                                |
|          | is_async         |          |          | i8             | 是否异步         | 可空                                |
|          | tag              |          |          | string[]       | 自定义标签       | 可空                                |
|          | elements         |          |          | Bson           | 预留字段         | 可空                                |
|          | fields           |          |          | Field[]        | 字段信息         | 可空                                |
|          | pid              |          |          | string         | 父级Id           | 可空                                |
|          | created_by       |          |          | string         | 创建人           | 可空                                |
|          | created_at       |          |          | DateTime       | 创建时间         | 可空                                |
|          | updated_by       |          |          | string         | 修改人           | 可空                                |
|          | updated_at       |          |          | DateTime       | 修改时间         | 可空                                |
|          | app_id_arr       |          |          | string[]       | 关联appids       | 可空                                |
|          | is_federation    |          |          | bool           | 联合接口集       | 可空                                |
|          | federations      |          |          | Federation      | 联合数据集合     | 可空                                |
|          | auto_fill        |          |          | bool           | 是否自动填充     | 可空                                |
|          | load_balancer    |          |          | LoadBalancerConfig | 负载均衡配置 | 可空                                |

返回示例：

**成功**

```json
{
  "message": "",
  "status": 1,
  "data": [
    {
      
    },
    {
      
    }
  ]
}
```

**ids 为空**

```json
{
  "message": "ids参数不能为空",
  "status": 0,
  "data": ""
}
```

**查询失败**

```json
{
  "message": "错误详情",
  "status": 0,
  "data": ""
}
```

### 2.6、错误码说明

| HTTP 状态码 | 说明                     |
| ----------- | ------------------------ |
| 200         | 请求成功（status=0 为业务失败） |
| 400         | ids 为空或查询异常        |
| 401         | 未认证                   |
| 403         | 无权限                   |
