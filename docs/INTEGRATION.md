# AgenticOrcha Agent Framework — 前端集成文档

> 文档日期：2026-08-19
> 代码基准：`agenticorcha/`

---

## 一、架构概览

```
                         前端 / 客户端
                               │
        ┌─────────────────────┼─────────────────────┐
        │                     │                     │
        ▼                     ▼                     ▼
  ┌──────────┐        ┌──────────┐          ┌──────────┐
  │ Front    │        │ Unified  │          │ Direct   │
  │ Proxy    │        │ Gateway  │          │ Access   │
  │ :8080    │        │ :9998    │          │          │
  │(缓冲+重试)│        │(路由选择) │          │          │
  └────┬─────┘        └────┬─────┘          └────┬─────┘
       │                   │                     │
       │            ┌──────┴──────┐              │
       │            ▼             ▼              │
       │      ┌─────────┐  ┌──────────┐        │
       └─────►│ Agent   │  │ DirectLLM│◄───────┘
              │ :8080  │  │ :7998    │
              │ (Skill) │  │(Workflow)│
              └─────────┘  └──────────┘
```

### 服务端口映射

| 服务 | 端口 | 用途 | Docker Compose |
|------|------|------|----------------|
| `gateway.front_proxy` | 8080 | 请求缓冲 + agent 重启编排 | `gateway` service |
| `gateway.unified_main` | 9998 | skill/workflow 智能路由 | `unified_gateway` service |
| `agent.agent_gateway` | 8080（内部） | 技能执行引擎 | `agent` service |
| `workflow.direct_llm.main` | 7998 | 数字人 workflow | `directllm` service |

### 启动方式

```bash
# 方式一：start.sh（推荐本地开发）
bash start.sh dev

# 方式二：docker-compose（生产部署）
cd docker && docker-compose up -d
```

---

## 二、接口详解

### 2.1 Unified Gateway — `/api/v1/chat`（智能路由）

**端口**：9998
**用途**：根据内容自动路由到 skill 或 workflow
**认证**：无

```bash
POST http://localhost:9998/api/v1/chat
Content-Type: application/json
```

**请求体**：
```json
{
  "conversation_id": "conv-123",
  "user_chats": [
    {
      "role": "user",
      "content": "帮我搜索一下母猪存栏数据"
    }
  ],
  "env": {
    "user_id": 123,
    "group_id": 456,
    "enterprise_id": 789,
    "pig_farm_id": 0
  },
  "at_general_skill_info": {
    "name": "my-skill",
    "version_type": 2
  },
  "general_skills_info": [
    {
      "name": "fast-search",
      "owner_type": 1,
      "owner_id": "0",
      "version_type": 2
    }
  ]
}
```

**路由逻辑**：
1. 命中 `@技能` 或相似度 > 65% → 路由到 `Agent`（single_agent）
2. 未命中 → 路由到 `DirectLLM`（direct_llm）

**响应**：SSE 流式（由下游服务决定格式）

---

### 2.2 Front Proxy — `/api/chat`（缓冲代理）

**端口**：8080（docker）或直接访问 Agent
**用途**：请求缓冲 + agent 重启期间不中断
**认证**：`Authorization: Bearer <token>`（可选）

```bash
POST http://localhost:8080/api/chat
Content-Type: application/json
Authorization: Bearer your-token
```

**请求体**：
```json
{
  "user_id": "user-123",
  "session_id": "sess-456",
  "message": "帮我搜索一下母猪存栏数据",
  "model_id": "default",
  "owned_skills": ["fast-search", "generate-charts"],
  "selected_skills": ["fast-search"],
  "debug": false,
  "image_urls": []
}
```

**响应**：SSE 流式
```
data: {"event": "text", "payload": "正在为您搜索...", "content_type": "text"}\n\n
data: {"event": "done", "payload": "", "exit_code": 0}\n\n
```

---

### 2.3 Agent Gateway — `/api/partner/chat`（伙伴接口）

**端口**：8080（内部），通过 Front Proxy 或直接访问
**用途**：外部伙伴系统调用
**认证**：`Authorization: Bearer <token>`

```bash
POST http://localhost:8080/api/partner/chat
Content-Type: application/json
Authorization: Bearer your-token
```

**请求体**：
```json
{
  "conversation_id": "conv-123",
  "feedback_id": "feedback-456",
  "env": {
    "userId": "2411238",
    "enterpriseId": "866472692097073",
    "groupId": "957088881000000",
    "pigFarmId": "2303291656260000076"
  },
  "user_chats": [
    {
      "role": "user",
      "content": "帮我搜索一下母猪存栏数据",
      "fileUrl": null,
      "fileType": null
    }
  ],
  "agent_data": {
    "role_name": "Assistant",
    "role_settings": "你是一个农业助手",
    "model_type": "1",
    "model_name": "deepseek-v4-flash"
  },
  "general_skills_info": [
    {
      "name": "fast-search",
      "name_cn": "快速搜索",
      "owner_type": 1,
      "owner_id": "0",
      "version_type": 2
    }
  ],
  "at_general_skill_info": {
    "name": "fast-search"
  },
  "ext_config": {
    "system_id": "20"
  },
  "zsk_knowledge": {
    "knowledge_base_ids": ["kb-1"]
  },
  "debug": false
}
```

**AICore 模式**：设置 `agent_data.model_type: "2"` + `ext_config.system_id`

**响应**：SSE 流式（伙伴格式）
```
data: {"type": "start", "time": 1234567890, "conversation_id": "conv-123"}\n\n
data: {"type": "generating", "content": "正在搜索...", "content_type": "text"}\n\n
data: {"type": "end", "time": 1234567890, "token_total": {"deepseek-v4-flash": 150}}\n\n
```

---

### 2.4 DirectLLM — `/fast_direct_llm`（数字人 workflow）

**端口**：7998
**用途**：数字人对话、RAG 检索、图表生成
**认证**：内部令牌 `X-Internal-Token` —— `AUTH_REQUIRED=true` 时强制，比对
`AGENTICORCHA_FIP_API_TOKEN`（与 unified gateway / Console 共用同一把共享密钥）。
浏览器拿不到这把密钥，所以 nginx 只放行 `/direct-llm/health`，聊天入口不对外暴露。

```bash
POST http://localhost:7998/fast_direct_llm
Content-Type: application/json
X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>
```

**请求体**：
```json
{
  "conversation_id": "conv-123",
  "feedback_id": "feedback-456",
  "agent_data": {
    "role_name": "数字人助手",
    "role_settings": "你是一个专业的农业数字人助手",
    "llm_name": "deepseek-v4",
    "temperature": "0.7"
  },
  "env": {
    "user_id": 123,
    "enterprise_id": 456,
    "group_id": 789,
    "device_id": "327943460860391424"
  },
  "user_chats": [
    {
      "role": "user",
      "content": "帮我生成一个母猪存栏的图表",
      "dataset_token": ""
    }
  ],
  "knowledge_base": [],
  "zsk_knowledge": {
    "knowledge_base_ids": [],
    "knowledge_ids": []
  },
  "langflow": [],
  "knowledge_base_type": 2
}
```

**响应**：SSE 流式

---

## 三、前端集成方案

### 3.1 推荐集成方式

#### 方案 A：通过 Unified Gateway（推荐）

```
前端 → Unified Gateway (:9998) → Agent / DirectLLM
```

```javascript
// 前端 SSE 调用示例
const response = await fetch('http://localhost:9998/api/v1/chat', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({
    conversation_id: 'conv-123',
    user_chats: [{ role: 'user', content: '帮我搜索一下' }],
    env: { user_id: 123, group_id: 456, enterprise_id: 789 }
  })
});

// SSE 流式处理
const reader = response.body.getReader();
const decoder = new TextDecoder();

while (true) {
  const { done, value } = await reader.read();
  if (done) break;
  
  const chunk = decoder.decode(value);
  // 按双换行分割 SSE 事件
  const events = chunk.split('\n\n');
  for (const event of events) {
    if (event.startsWith('data: ')) {
      const data = JSON.parse(event.slice(6));
      console.log(data);
    }
  }
}
```

#### 方案 B：通过 Front Proxy（带缓冲）

```javascript
// 前端 → Front Proxy (:8080) → Agent
// Agent 重启期间请求会被缓冲，不丢失
const response = await fetch('http://localhost:8080/api/chat', {
  method: 'POST',
  headers: {
    'Content-Type': 'application/json',
    'Authorization': 'Bearer your-token'  // 可选
  },
  body: JSON.stringify({
    user_id: 'user-123',
    session_id: 'sess-456',
    message: '帮我搜索一下',
    model_id: 'default',
    owned_skills: ['fast-search']
  })
});
```

---

### 3.2 前端集成检查清单

```bash
# 1. 健康检查
curl http://localhost:9998/health        # Unified Gateway
curl http://localhost:8080/healthz       # Agent Gateway
curl http://localhost:7998/health       # DirectLLM

# 2. 技能列表查询
curl -X POST "http://localhost:9998/api/v1/skills?\
group_id=456&user_id=123&enterprise_id=789&is_farm=false&conversation_id=conv-123"

# 3. 端到端对话测试
curl -X POST http://localhost:9998/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{
    "conversation_id": "test-conv-1",
    "user_chats": [{"role": "user", "content": "你好"}],
    "env": {"user_id": 1, "group_id": 1, "enterprise_id": 1}
  }'
```

---

### 3.3 WebSocket vs SSE

所有流式接口均使用 **Server-Sent Events (SSE)**，不是 WebSocket。

| 特性 | SSE | WebSocket |
|------|-----|-----------|
| 方向 | 单向（服务端→客户端） | 双向 |
| 前端 API | `EventSource` / `fetch` + `ReadableStream` | `new WebSocket()` |
| 重连 | 自动（EventSource） | 手动 |
| 适用场景 | 对话流、进度通知 | 实时游戏、协作编辑 |

**前端 SSE 示例（使用 EventSource API）**：
```javascript
// 注意：EventSource 不支持 POST，需要用 fetch + ReadableStream
// 见上方 3.1 节的示例代码
```

---

## 四、CORS 配置

| 服务 | 端口 | CORS |
|------|------|------|
| Unified Gateway | 9998 | `allow_origins=["*"]`（允许所有） |
| Agent Gateway | 8080 | 无 CORS 中间件（内部服务） |
| DirectLLM | 7998 | 仅允许指定域名 |

**DirectLLM CORS 白名单**：
```python
origins = [
    "https://serverless.t.nxin.com",
    "https://serverless.nxin.com",
    "https://r.nxin.com",
    # ... 更多域名
]
```

**生产环境建议**：通过 Nginx 反向代理统一处理 CORS。

---

## 五、认证与安全

### 5.1 服务间认证

| 接口 | 认证方式 |
|------|---------|
| Front Proxy `/api/chat` | `Authorization: Bearer <token>` |
| Front Proxy `/api/partner/chat` | `Authorization: Bearer <token>` |
| Unified Gateway `/api/v1/chat` | 无 |
| DirectLLM `/fast_direct_llm` | `X-Internal-Token`（`AUTH_REQUIRED=true` 时强制） |

### 5.2 Docker 环境变量

```yaml
# docker/docker-compose.yml
agent:
  environment:
    AGENTICORCHA_API_TOKEN: ${AGENTICORCHA_API_TOKEN:-default}
    AGENTICORCHA_INTERNAL_ADMIN_TOKEN: ${AGENTICORCHA_INTERNAL_ADMIN_TOKEN:-change-me-internal}

gateway:
  environment:
    AGENTICORCHA_INTERNAL_ADMIN_TOKEN: ${AGENTICORCHA_INTERNAL_ADMIN_TOKEN:-change-me-internal}
```

---

## 六、常见问题

### Q1: 请求返回 404？

检查端口是否正确：
- Front Proxy: 8080
- Unified Gateway: 9998
- DirectLLM: 7998

### Q2: SSE 流式无响应？

1. 检查下游服务是否启动
2. 检查 `SINGLE_AGENT_URL` / `DIRECTLLM_URL` 环境变量
3. 查看日志：`tail -f logs/unified_gateway.log`

### Q3: Agent 重启期间请求丢失？

使用 Front Proxy（端口8080），它会自动缓冲请求等待 Agent 就绪。

### Q4: 如何选择 skill 或 workflow？

交给 Unified Gateway 自动路由，或直接调用对应服务：
- 强制走 skill：请求中带 `at_general_skill_info.name`
- 强制走 workflow：调用 DirectLLM 直接（需带 `X-Internal-Token`；浏览器走不了这条路）

---

## 七、示例代码

### 7.1 前端 React 集成

```tsx
import { useState } from 'react';

export function ChatComponent({ conversationId, userId }) {
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');

  const sendMessage = async () => {
    const response = await fetch('http://localhost:9998/api/v1/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        conversation_id: conversationId,
        user_chats: [{ role: 'user', content: input }],
        env: { user_id: userId, group_id: 1, enterprise_id: 1 }
      })
    });

    const reader = response.body.getReader();
    const decoder = new TextDecoder();

    while (true) {
      const { done, value } = await reader.read();
      if (done) break;

      const chunk = decoder.decode(value);
      const events = chunk.split('\n\n');
      
      for (const event of events) {
        if (event.startsWith('data: ')) {
          const data = JSON.parse(event.slice(6));
          setMessages(prev => [...prev, { role: 'assistant', content: data.content }]);
        }
      }
    }
  };

  return (
    <div>
      <div className="messages">
        {messages.map((m, i) => (
          <div key={i}>{m.content}</div>
        ))}
      </div>
      <input value={input} onChange={e => setInput(e.target.value)} />
      <button onClick={sendMessage}>发送</button>
    </div>
  );
}
```

### 7.2 Python 调用示例

```python
import httpx
import json

def stream_chat():
    with httpx.stream(
        'POST',
        'http://localhost:9998/api/v1/chat',
        json={
            'conversation_id': 'conv-123',
            'user_chats': [{'role': 'user', 'content': '你好'}],
            'env': {'user_id': 1, 'group_id': 1, 'enterprise_id': 1}
        },
        timeout=60.0
    ) as response:
        for line in response.iter_lines():
            if line.startswith('data: '):
                data = json.loads(line[6:])
                print(data.get('content', ''), end='', flush=True)

stream_chat()
```

---

## 八、服务地址速查

```bash
# 本地开发
UNIFIED_GATEWAY=http://localhost:9998
AGENT_GATEWAY=http://localhost:8080
DIRECTLLM=http://localhost:7998

# Docker 环境
UNIFIED_GATEWAY=http://unified_gateway:9998
AGENT_GATEWAY=http://agent:8080
DIRECTLLM=http://directllm:7998
FRONT_PROXY=http://localhost:8080
```
