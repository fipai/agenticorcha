# AgenticOrcha Gateway API 文档

**基础URL**: `https://fipai.cn/api/v1`

---

## 概述

FIPAI Gateway 是三通道智能体路由平台：

| 通道 | 名称 | 说明 |
|------|------|------|
| 通道一 | `direct_llm` | 直接调用大模型，简单问答 |
| 通道二 | `single_agent` | 单智能体 + 技能 |
| 通道三 | `multi_agent` | 多智能体协同 |

---

## AI 服务

### POST `/ai/chat-v2/` - 完整AI服务接口

完整AI服务接口，支持通道选择、对话历史、客户定制context。

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `message` | string | ✅ | 用户消息 |
| `session_id` | string | - | 会话ID，用于对话历史 |
| `user_id` | string | - | 用户ID |
| `tenant_id` | string | - | 租户ID |
| `channel_hint` | string | - | 强制通道: `direct_llm` / `single_agent` / `multi_agent` / `auto` |
| `model` | string | - | 指定模型 |
| `temperature` | float | - | 温度参数 (0-2)，默认 0.7 |
| `stream` | bool | - | 是否流式响应，默认 false |
| `context` | object | - | 客户定制context |

**context 参数：**

| 参数 | 类型 | 说明 |
|------|------|------|
| `system_prompt` | string | 自定义系统提示词 |
| `tools` | array | 工具列表 |
| `max_tokens` | number | 最大token数 |
| `history` | array | 对话历史 [{role, content}] |

**示例请求：**

```bash
curl -X POST https://fipai.cn/api/v1/ai/chat-v2/ \
  -H "Content-Type: application/json" \
  -d '{
    "message": "帮我分析今年的AI发展趋势",
    "session_id": "sess_abc123",
    "channel_hint": "auto",
    "context": {
      "system_prompt": "你是一个专业的AI分析师",
      "tools": ["web_search", "calculator"]
    }
  }'
```

**响应：**

```json
{
  "content": "根据最新数据显示...",
  "channel": "single_agent",
  "metadata": {
    "model": "deepseek-chat",
    "usage": {
      "prompt_tokens": 50,
      "completion_tokens": 120,
      "total_tokens": 170
    },
    "session_id": "sess_abc123",
    "channel_hint": "auto",
    "custom_context": {...}
  },
  "error": null
}
```

---

### POST `/chat/` - 统一聊天入口

简化版聊天接口，自动路由。

**请求参数：**

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `message` | string | ✅ | 用户消息 |
| `session_id` | string | - | 会话ID |
| `channel_hint` | string | - | `direct_llm` 强制本地LLM，其他代理到 RuntimeEngine |

---

## 通道直连

### POST `/channels/direct_llm/` - 通道一

直接调用本地大模型，适合简单问答。

### POST `/channels/single_agent/` - 通道二

单智能体 + 技能，代理到 RuntimeEngine。

### POST `/channels/multi_agent/` - 通道三

多智能体协同，代理到 RuntimeEngine。

**通用请求参数：**

| 参数 | 类型 | 说明 |
|------|------|------|
| `message` | string | 用户消息 |
| `session_id` | string | 会话ID |
| `user_id` | string | 用户ID |
| `tenant_id` | string | 租户ID |
| `model` | string | 指定模型 |
| `temperature` | float | 温度 (0-2) |

---

## 辅助接口

### GET `/health/` - 健康检查

```json
{
  "gateway": "ok",
  "platform_runtime": "ok",
  "platform_control": "ok",
  "adapter": "disabled",
  "direct_llm": "ok"
}
```

### GET `/channels/` - 通道列表

```json
{
  "channels": [
    {"name": "direct_llm", "location": "local", "health": true, "description": "直接调用大模型，简单问答"},
    {"name": "single_agent", "location": "local", "health": true, "description": "单智能体+技能"},
    {"name": "multi_agent", "location": "local", "health": true, "description": "多智能体协同"}
  ]
}
```

### GET `/route/explain/` - 路由解释

**参数：**
- `message`: 消息内容
- `channel_hint`: (可选) 指定通道

```bash
curl "https://fipai.cn/api/v1/route/explain/?message=你好&channel_hint=direct_llm"
```

### GET `/skills/` - 技能列表

代理到 AgentBuilder 获取技能列表。

### POST `/skills/invoke/` - 调用技能

**参数：**
- `skill_name`: 技能名称
- `input`: 输入参数对象

### GET `/workflows/` - 工作流列表

代理到 AgentBuilder 获取工作流列表。

---

## 错误处理

响应中的 `error` 字段表示错误信息：

```json
{
  "content": "",
  "channel": "error",
  "metadata": {},
  "error": "上游服务错误: Connection refused"
}
```

---

## 流式响应

设置 `stream: true`，返回 Server-Sent Events (SSE)：

```bash
curl -X POST https://fipai.cn/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message": "解释量子计算", "stream": true}'
```

响应格式：
```
data: 量
data: 子
data: 计
data: 算
data: 是
...
event: done
data:
```
