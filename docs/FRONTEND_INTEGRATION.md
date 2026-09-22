# 前端 API 集成文档

> 文档日期：2026-08-19
> 前端项目：`agenticorcha/frontend/`

---

## 一、前端技术栈

| 技术 | 版本 | 用途 |
|------|------|------|
| React | 18.x | UI 框架 |
| Vite | 5.x | 构建工具 |
| React Router | 6.x | 路由管理 |
| Zustand | 4.x | 状态管理 |
| Tailwind CSS | 3.x | 样式框架 |
| Font Awesome | 6.x | 图标库 |

---

## 二、环境配置

### 2.1 环境变量

在 `frontend/.env` 中配置：

```bash
VITE_UNIFIED_URL=http://localhost:9998    # Unified Gateway 地址
VITE_AGENT_URL=http://localhost:8080       # Agent Gateway 地址
VITE_DIRECTLLM_URL=http://localhost:7998   # DirectLLM 地址
VITE_USE_MOCK=false                         # 是否使用 Mock 数据
```

### 2.2 开发模式启动

```bash
cd frontend
npm install
npm run dev
```

访问 http://localhost:3000

---

## 三、服务层架构

```
frontend/src/services/
├── api.js          # SSE 流式请求核心
├── apiService.js   # 完整后端 API 封装
├── auth.js         # 认证服务
└── backend.js      # 后端服务配置
```

### 3.1 SSE 流式请求

**核心函数：`streamSSE(url, payload, callbacks)`**

```javascript
import { streamSSE, extractTextFromSSEData, isSSEEnd } from '@/services/api'

const controller = streamSSE(url, payload, {
  onMessage: (data) => {
    const text = extractTextFromSSEData(data)
    // 处理文本
  },
  onError: (error) => {
    console.error('SSE Error:', error)
  },
  onDone: () => {
    console.log('Stream complete')
  }
})

// 停止流式请求
controller.abort()
```

### 3.2 统一 API 调用

**对话接口：**

```javascript
import { chatWithUnified } from '@/services/api'

chatWithUnified(conversationId, message, env, {
  skillName: 'fast-search',  // 可选：指定技能
  onMessage: (data) => { /* 处理响应 */ },
  onError: (error) => { /* 处理错误 */ },
  onDone: () => { /* 流结束 */ }
})
```

**数据接口：**

```javascript
import {
  fetchAgentList,
  fetchSkillList,
  fetchSessionList,
  fetchNotificationList,
} from '@/services/apiService'

// 获取智能体列表
const agents = await fetchAgentList()

// 获取技能列表
const skills = await fetchSkillList({ groupId: 456, userId: 123 })

// 获取历史会话
const sessions = await fetchSessionList()
```

---

## 四、状态管理

### 4.1 Store 概览

| Store | 用途 | 持久化 |
|-------|------|--------|
| `useChatStore` | 对话状态 | ✅ localStorage |
| `useUserStore` | 用户信息 | ✅ localStorage |
| `useToastStore` | Toast 通知 | ❌ |

### 4.2 对话状态

```javascript
import { useChatStore } from '@/stores/chatStore'

const {
  conversations,      // 对话列表
  currentConversationId, // 当前对话 ID
  messages,            // 消息字典 { convId: messages[] }
  streaming,          // 是否正在流式响应
  createConversation, // 创建新对话
  selectConversation, // 选择对话
  addMessage,         // 添加消息
  deleteConversation, // 删除对话
  clearCurrentMessages,// 清空当前消息
} = useChatStore()
```

### 4.3 Toast 通知

```javascript
import { useToastStore } from '@/stores/toastStore'

const toast = useToastStore()
toast.success('操作成功')
toast.error('操作失败')
toast.warning('警告')
toast.info('提示')
```

---

## 五、Hooks

### 5.1 数据获取

```javascript
import { useAgents, useSessions, useNotifications } from '@/hooks/useData'

function MyComponent() {
  const { data, loading, error, refetch } = useAgents()

  if (loading) return <Loading />
  if (error) return <Error onRetry={refetch} />

  return <div>{data.map(agent => ...)}</div>
}
```

### 5.2 服务状态

```javascript
import { useServiceStatus } from '@/hooks/useServiceStatus'

function StatusIndicator() {
  const { unified, agent, directllm, refetch } = useServiceStatus()

  return (
    <div>
      Unified: {unified ? '✅' : '❌'}
      Agent: {agent ? '✅' : '❌'}
      DirectLLM: {directllm ? '✅' : '❌'}
    </div>
  )
}
```

---

## 六、页面路由

| 路径 | 页面 | 组件 |
|------|------|------|
| `/` | 新建对话 | ChatPage |
| `/agents` | 智能体 | AgentsPage |
| `/skills` | 技能 | SkillsPage |
| `/resources` | 资源 | ResourcesPage |
| `/sessions` | 历史对话 | SessionsPage |
| `/artifacts` | 产出物 | ArtifactsPage |
| `/tasks` | 任务 | TasksPage |
| `/notifications` | 通知中心 | NotificationsPage |
| `/login` | 登录 | LoginPage |

---

## 七、组件清单

### 7.1 通用组件

| 组件 | 文件 | 说明 |
|------|------|------|
| Card | components/common/Card | 卡片容器 |
| Button | components/common/Button | 按钮 |
| CustomSelect | components/common/CustomSelect | 下拉选择 |
| AgentCard | components/common/AgentCard | 智能体卡片 |
| Loading | components/common/Loading | 加载状态 |
| Empty | components/common/Empty | 空状态 |
| Error | components/common/Error | 错误状态 |
| Toast | components/common/Toast | 通知提示 |
| ServiceStatus | components/common/ServiceStatus | 服务状态 |

### 7.2 聊天组件

| 组件 | 文件 | 说明 |
|------|------|------|
| ChatInput | components/chat/ChatInput | 输入框 |
| MessageList | components/chat/MessageList | 消息列表 |
| MessageBubble | components/chat/MessageList | 单条消息 |

### 7.3 布局组件

| 组件 | 文件 | 说明 |
|------|------|------|
| Layout | components/layout/Layout | 主布局 |
| Sidebar | components/layout/Sidebar | 侧边栏 |
| Topbar | components/layout/Topbar | 顶部栏 |

---

## 八、集成检查清单

### 8.1 开发环境

```bash
# 1. 启动后端服务
cd agenticorcha
bash start.sh dev

# 2. 启动前端
cd frontend
npm install
npm run dev

# 3. 验证服务连接
curl http://localhost:9998/health   # Unified Gateway
curl http://localhost:8080/healthz  # Agent Gateway
curl http://localhost:7998/health   # DirectLLM
```

### 8.2 前端自检

- [ ] 首页加载正常
- [ ] 侧边栏导航正常
- [ ] 服务状态显示正确
- [ ] 发送消息成功
- [ ] SSE 流式响应正常
- [ ] 技能选择正常
- [ ] 通知中心正常

---

## 九、常见问题

### Q1: 前端无法连接后端？

1. 检查后端服务是否启动
2. 检查 `.env` 中的端口配置
3. 检查 CORS 配置

### Q2: SSE 流式无响应？

1. 检查 `Content-Type: application/json` 请求头
2. 检查 SSE 解析是否正确（按 `\n\n` 分割）
3. 查看浏览器控制台错误信息

### Q3: 数据不更新？

1. 检查 `localStorage` 是否正常
2. 尝试清除浏览器缓存
3. 刷新页面重试

---

## 十、生产部署

### 10.1 构建

```bash
npm run build
```

构建产物在 `dist/` 目录

### 10.2 环境变量

生产环境需要设置：

```bash
VITE_UNIFIED_URL=https://api.example.com
VITE_AGENT_URL=https://agent.example.com
VITE_DIRECTLLM_URL=https://channel.example.com
```
