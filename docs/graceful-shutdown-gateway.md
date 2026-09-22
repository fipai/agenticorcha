# 优雅停止与前置 Gateway

Docker Compose 默认在 **agent** 主模块前增加 **gateway** 与 **redis**。外部流量只访问 gateway（`8080`），agent 仅在内部网络暴露。

重启主模块时，gateway 会：

1. 进入 `pausing`，新请求写入 Redis 队列并保持原 HTTP/SSE 连接等待。
2. 通知 agent 进入 draining，拒绝新业务请求。
3. 轮询 agent 直至已进入处理的请求全部完成。
4. 通过 Docker API 重启 `agenticorcha_agent` 容器。
5. 等待 agent `/healthz`、`/readyz` 恢复后，按队列顺序转发缓存请求。

沙箱（execd）不在本次重启编排范围内。

## 拓扑

```text
Client -> gateway:8080 -> agent:8080 (内部)
              |
              +-> redis:6379 (请求缓冲队列)
              +-> /var/run/docker.sock (重启 agent 容器)
```

`docker compose up -d` 后对外地址仍为 `http://localhost:8080/`，但进程为 `gateway_proxy:app`，不再直接访问 agent。

## 鉴权

| 类型 | 环境变量 | 适用接口 |
|------|----------|----------|
| 业务 API Token | `AGENTICORCHA_API_TOKEN` | `/api/*`、`/files`（与原有网关一致） |
| 内部管理 Token | `AGENTICORCHA_INTERNAL_ADMIN_TOKEN` | gateway 管理接口、agent drain 管理接口 |

内部管理接口统一使用：

```http
Authorization: Bearer <AGENTICORCHA_INTERNAL_ADMIN_TOKEN>
```

## 环境变量

| 变量 | 说明 | 默认 |
|------|------|------|
| `AGENTICORCHA_INTERNAL_ADMIN_TOKEN` | gateway 与 agent 内部管理接口 Bearer token | compose 示例 `change-me-internal` |
| `AGENTICORCHA_GATEWAY_MAX_WAIT_SECONDS` | 重启期间客户端连接在 gateway 侧等待的最长秒数 | `300` |
| `AGENTICORCHA_AGENT_DRAIN_TIMEOUT_SECONDS` | gateway 等待 agent 清空 in-flight 的最长秒数 | `120` |
| `AGENTICORCHA_AGENT_HEALTH_TIMEOUT_SECONDS` | 重启后等待 agent 健康检查恢复的最长秒数 | `120` |
| `AGENT_BASE_URL` | gateway 转发目标（compose 内 `http://agent:8080`） | — |
| `REDIS_URL` | 请求缓冲队列（compose 内 `redis://redis:6379/0`） | — |
| `AGENTICORCHA_DOCKER_CONTAINER_NAME` | 通过 Docker API 重启的容器名 | `agenticorcha_agent` |
| `AGENTICORCHA_RESTART_COMMAND` | 可选，自定义重启命令（覆盖 Docker API） | 未设置 |

## Gateway 接口

除特别说明外，Base URL 为 gateway 对外地址（默认 `http://localhost:8080`）。

### `GET /gateway/healthz`

gateway 进程存活探测，无需鉴权。

**响应**

```json
{ "ok": true }
```

---

### `GET /gateway/status`

返回 gateway 运行模式与缓冲队列长度，无需鉴权。

**响应**

```json
{
  "mode": "running",
  "buffered_requests": 0
}
```

| 字段 | 说明 |
|------|------|
| `mode` | `running`：正常转发；`pausing`：暂停向 agent 发送新业务请求 |
| `buffered_requests` | Redis 队列中待转发请求数 |

---

### `GET /gateway/observability`

观测当前 gateway 与 agent 请求状态。**需要内部管理 Token。**

**响应示例**

```json
{
  "mode": "pausing",
  "restarting": true,
  "request_count": 2,
  "inflight_count": 2,
  "buffered_count": 1,
  "session_ids": ["conv-1", "s1"],
  "requests": [
    {
      "request_id": "8f2c...",
      "method": "POST",
      "path": "/api/chat",
      "session_id": "s1",
      "state": "waiting"
    },
    {
      "request_id": "a91d...",
      "method": "POST",
      "path": "/api/partner/chat",
      "session_id": "conv-1",
      "state": "proxying"
    }
  ],
  "agent": {
    "reachable": true,
    "draining": true,
    "inflight_count": 1,
    "ready": false
  }
}
```

| 字段 | 说明 |
|------|------|
| `request_count` | gateway 侧当前可见请求总数 |
| `inflight_count` | 仍持有客户端连接的请求数 |
| `buffered_count` | Redis 队列长度 |
| `session_ids` | 从请求体解析的会话 ID 列表；`/api/chat` 取 `session_id`，`/api/partner/chat` 取 `conversation_id` |
| `requests[].state` | `waiting`：排队等待 agent 恢复；`proxying`：正在向 agent 转发 |
| `restarting` | 是否正在执行 agent 重启编排 |
| `agent` | 下游 agent drain 状态；不可达时 `reachable: false` 并带 `error` |

**请求示例**

```bash
curl -s http://localhost:8080/gateway/observability \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
```

---

### `POST /api/admin/restart-agent`

触发 agent 优雅重启编排。**需要内部管理 Token。**

编排步骤：gateway `pausing` → agent drain → 等待 in-flight 清零 → Docker 重启 agent → 健康检查 → agent 恢复接收 → gateway `running` → 消费 Redis 队列。

**响应示例**

```json
{
  "mode": "running",
  "buffered_requests": 0,
  "restarted": true
}
```

**请求示例**

```bash
curl -X POST http://localhost:8080/api/admin/restart-agent \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
```

---

### 业务请求代理

gateway 对除上述管理路径外的请求做反向代理（含 SSE 流式）：

- `GET/POST /api/*`
- `POST /files`
- `GET /`（静态演示页）

`pausing` 或队列非空时，新请求先入 Redis，客户端连接保持等待，agent 恢复后按 FIFO 转发。

等待超过 `AGENTICORCHA_GATEWAY_MAX_WAIT_SECONDS` 返回 `504`。

## Agent 接口（内部）

agent 默认不映射宿主端口，一般由 gateway 调用。本地调试可直接启动 `agent_gateway:app`。

### `GET /healthz`

进程存活，无需鉴权。

```json
{ "ok": true }
```

---

### `GET /readyz`

agent 是否可接收新业务。draining 时返回 `503`。

**正常响应**

```json
{
  "draining": false,
  "inflight_count": 0,
  "ready": true
}
```

---

### `POST /api/admin/drain/start`

进入 draining：拒绝 `/api/chat`、`/api/partner/chat`、`/files` 等新业务请求，已在处理的请求继续执行。**需要内部管理 Token。**

```json
{
  "draining": true,
  "inflight_count": 2,
  "ready": false
}
```

---

### `POST /api/admin/drain/stop`

退出 draining，恢复接收转发。**需要内部管理 Token。**

```json
{
  "draining": false,
  "inflight_count": 0,
  "ready": true
}
```

---

### `GET /api/admin/drain/status`

查询 drain 与 in-flight 计数。**需要内部管理 Token。**

```json
{
  "draining": true,
  "inflight_count": 1,
  "ready": false
}
```

| 字段 | 说明 |
|------|------|
| `draining` | 是否拒绝新业务 |
| `inflight_count` | 当前正在处理的业务请求数（含 SSE 全流生命周期） |
| `ready` | `not draining` 时为 `true` |

**请求示例**（经 gateway 转发到 agent，或直连 agent 调试）

```bash
curl -s http://agent:8080/api/admin/drain/status \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
```

## 典型运维流程

### 查看当前负载

```bash
curl -s http://localhost:8080/gateway/observability \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN" | jq .
```

### 重启 agent 主模块

```bash
curl -X POST http://localhost:8080/api/admin/restart-agent \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
```

### 仅 drain agent（不重启）

一般由 gateway 自动调用；手动调试时可直连 agent：

```bash
# 开始 drain
curl -X POST http://agent:8080/api/admin/drain/start \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"

# 轮询直至 inflight_count == 0
curl http://agent:8080/api/admin/drain/status \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"

# 恢复
curl -X POST http://agent:8080/api/admin/drain/stop \
  -H "Authorization: Bearer $AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
```

## 限制说明

- gateway 重启后，原客户端 HTTP 连接无法恢复；Redis 中未消费请求可按策略过期或丢弃。
- 已进入 agent 的请求由 agent drain 完成；仅尚未转发到 agent 的请求会进入 Redis 队列。
- `/files` 等写入型请求在缓冲后重放时，若客户端超时重试可能导致重复写，生产环境建议配合幂等键。
- gateway 挂载 Docker socket 具备较高权限；生产环境建议将重启能力隔离到独立 controller 服务。
