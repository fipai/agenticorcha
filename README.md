# AgenticOrcha Agent Framework — Merged

> AgenticOrcha·智能体中台 - 前后端分离架构

## 项目状态

| 模块 | 状态 | 说明 |
|------|------|------|
| 前端 | ✅ 完成 | React 18 + Vite + Tailwind CSS |
| 后端 API | ✅ 完成 | FastAPI + SSE 流式响应 |
| Mock 数据 | ✅ 完成 | 开发环境无需外部依赖 |

## 快速开始

### 1. 启动后端服务

```bash
source .venv311/bin/activate
bash start.sh dev
```

服务端口：
- Unified Gateway: `http://localhost:9998`
- Agent Gateway: `http://localhost:8080`
- DirectLLM: `http://localhost:7998`

### 2. 启动前端

```bash
cd frontend
npm install
npm run dev
```

访问 **http://localhost:3000**

## 架构

```
                    ┌─────────────────────────┐
                    │   Frontend (React)       │
                    │   localhost:3000         │
                    └───────────┬─────────────┘
                                │
      ┌─────────────────────────┼─────────────────────────┐
      │                         │                         │
      ▼                         ▼                         ▼
┌─────────────┐      ┌──────────────────┐      ┌──────────────┐
│ Unified     │      │  Agent          │      │ DirectLLM    │
│ Gateway     │      │  Gateway        │      │ Workflow     │
│ :9998       │      │  :8080          │      │ :7998        │
│ /api/v1/*   │      │  /api/chat      │      │ /fast_direct_llm
└─────────────┘      └──────────────────┘      └─────────────┘
```

## 主要功能

- [x] 智能对话（流式 SSE）
- [x] 技能/资源选择
- [x] 智能体列表
- [x] 历史会话
- [x] 产出物管理
- [x] 任务中心
- [x] 通知中心
- [x] 登录认证
- [x] 服务状态监控
- [x] Mock 数据支持

## 文档

- [前端集成文档](docs/FRONTEND_INTEGRATION.md)
- [后端接口文档](docs/INTEGRATION.md)
- [架构审查报告](docs/REVIEW.md)

## 目录结构

```
agenticorcha/
├── frontend/                    # React 前端
│   ├── src/
│   │   ├── components/       # UI 组件
│   │   ├── pages/            # 页面 (9个)
│   │   ├── hooks/            # 数据获取 Hooks
│   │   ├── services/         # API 服务层
│   │   └── stores/           # Zustand 状态管理
├── gateway/                   # Unified Gateway (:9998)
│   ├── unified_main.py        # FastAPI 入口
│   └── skill_handle/          # 技能查询
├── agent/                      # Agent Gateway (:8080)
│   └── agent_gateway.py        # FastAPI 入口
├── workflow/direct_llm/          # DirectLLM (:7998)
│   └── main.py
└── docs/                       # 文档
│   ├── aicore_channel.py      # AICore 动态鉴权
│   ├── session_checkpointer.py # SQLite/PG checkpointer
│   ├── skill_selection.py      # 技能选择
│   ├── local_command_sandbox.py # execd 沙箱封装
│   └── sandbox/                # 沙箱后端
├── workflow/                    # 工作流引擎
│   ├── direct_llm/             # DirectLLM 7步流程
│   │   ├── direct_llm.py
│   │   ├── api/              # 知识检索、LangFlow
│   │   └── llm/              # LLM 工厂
│   └── langgraph/             # LangGraph 节点化
│       ├── base_graph.py
│       └── nodes/             # 图节点
├── dify/                       # Dify 集成
│   ├── dify_gateway.py        # 协议适配
│   └── dify_session_graph.py  # 会话状态
└── shared/                     # 共享组件
    ├── pg_db_util.py          # PG 连接池
    ├── llm_util.py            # LLM 调用
    └── checkpoint_pg_logging.py # 检查点日志
```

## Environment Variables

| Variable | Values | Default | Description |
|----------|--------|---------|-------------|
| `GATEWAY_MODE` | full/agent-only/workflow-only | full | 部署模式 |
| `ENABLE_FRONT_PROXY` | true/false | false | 启用前置代理 |
| `WORKFLOW_ENGINE` | directllm/langgraph/dify | directllm | 工作流引擎 |
| `CHECKPOINT_BACKEND` | sqlite/postgres/memory | sqlite | 会话存储 |

## Quick Start

### Full Stack
```bash
pip install -r requirements.txt
uvicorn gateway.main:app --host 0.0.0.0 --port 9998
```

### Agent Only
```bash
GATEWAY_MODE=agent-only uvicorn agent.agent_gateway:app --port 8080
```

### Workflow Only
```bash
GATEWAY_MODE=workflow-only WORKFLOW_ENGINE=directllm uvicorn workflow.direct_llm.main:app --port 7998
```

## Source Branches

This merged codebase combines contributions from:
- `agenticorcha-dev` — Front proxy, graceful shutdown, AICore
- `agenticorcha-master` — Unified gateway, direct_llm
- `agenticorcha-feat-dify-integration` — Dify integration
- `agenticorcha-feature-workflow-runtime` — LangGraph workflow
