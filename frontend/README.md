# AgenticOrcha Agent Frontend

AgenticOrcha·智能体中台 前端项目

## 快速开始

```bash
# 安装依赖
npm install

# 开发模式
npm run dev

# 构建生产版本
npm run build
```

访问 http://localhost:3000

## 统一产品结构

前端是 AgenticOrcha 唯一的用户入口，按任务优先组织四个业务模块：

- 任务中心：任务看板、我的任务、审核、模板、触发调度、流程编排
- 能力配置：智能体、技能、资源、模型与通道
- 执行监控：执行总览、运行记录、异常告警、业务效果、版本发布
- 平台管理：集成、通知、业务审计；账号、租户和权限跳转到 `07Account`

## 项目结构

```
frontend/
├── src/
│   ├── components/         # React 组件
│   │   ├── common/         # 通用组件
│   │   ├── chat/          # 聊天相关组件
│   │   └── layout/        # 布局组件
│   ├── pages/             # 页面组件
│   ├── app/               # 统一路由和菜单配置
│   ├── hooks/             # 自定义 Hooks
│   ├── services/          # API 服务
│   ├── stores/            # Zustand 状态
│   └── utils/             # 工具函数
├── .env                   # 环境变量
└── package.json
```

## 环境配置

复制 `.env.example` 为 `.env` 并修改：

```bash
VITE_UNIFIED_URL=http://localhost:9998
VITE_AGENT_URL=http://localhost:8080
VITE_DIRECTLLM_URL=http://localhost:7998
VITE_ACCOUNT_CENTER_URL=https://home.fipai.cn/account
```

## 技术栈

- **框架**: React 18 + Vite 5
- **路由**: React Router 6
- **状态管理**: Zustand (localStorage 持久化)
- **样式**: Tailwind CSS 3
- **图标**: Font Awesome 6

## 主要功能

- [x] 对话（流式 SSE）
- [x] 智能体/技能/资源列表
- [x] 历史会话/产出物/任务
- [x] 通知中心
- [x] 登录认证
- [x] Toast 通知
- [x] 会话持久化
- [x] 响应式布局

## 后端对接

前端连接三个后端服务：

| 服务 | 端口 | 接口 |
|------|------|------|
| Unified Gateway | 9998 | /api/v1/chat |
| Agent Gateway | 8080 | /api/chat |
| DirectLLM | 7998 | /fast_direct_llm |

详见 [集成文档](../docs/FRONTEND_INTEGRATION.md)
