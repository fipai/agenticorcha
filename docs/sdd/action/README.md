# action — 业务 Action 技能

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.action`（49 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

对外暴露各领域 HTTP 技能，供数字人 function 或 LLM tool 调用；不含 LLM 通道逻辑。

## 2. 核心类

| Controller | 领域 |
|------------|------|
| `OaController` | OA |
| `ZlwController` | 猪联网 |
| `McController` | 明厨 |
| `ZxzController` | 猪小智 |
| `DsjController` | 大数据 |
| `SearchController` | 搜索 |
| `GatewaySkillController` | 网关技能 |
| `EchartsController` | 图表（与 `echarts` 包协作） |
| `AsyncActionController` | 门户异步 Action |

## 3. 调用链

```
数字人 function / LLM tool → HTTP → action Controller → 领域 Service → 外部系统
```

## 4. API

| 路径前缀 | Controller |
|----------|------------|
| `/api/oa/v1/` | OaController |
| `/api/zlw/v1/` | ZlwController |
| `/api/mc/v1/` | McController |
| `/api/zxz/v1/` | ZxzController |
| `/api/dsj/v1/` | DsjController |
| `/api/search/v1/` | SearchController |
| `/api/gatewaySkill/v1/` | GatewaySkillController |
| `/api/echarts/v1/` | EchartsController |
| `/api/portal/action/v1/` | AsyncActionController |

## 5. 关联文档

- [design/2026-07-16-tool-auth-token-and-proxy-gateway-design.md](./design/2026-07-16-tool-auth-token-and-proxy-gateway-design.md) — 工具认证 Token + 调用代理网关（设计草案）
- [design/2026-07-16-tool-auth-token-and-proxy-gateway-design-phase1-plan.md](./design/2026-07-16-tool-auth-token-and-proxy-gateway-design-phase1-plan.md) — Phase 1 执行方案
- [design/2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md](./design/2026-07-16-tool-auth-in-parameters-from-token-and-skill-code-design.md) — fromToken / skill_detail.code 补充设计
- [api/2026-07-15-综合搜索接口调用文档.md](./api/2026-07-15-综合搜索接口调用文档.md)
- [api/2026-07-15-单频道规则搜索简化结构接口调用文档.md](./api/2026-07-15-单频道规则搜索简化结构接口调用文档.md)
- [echarts/README.md](../echarts/README.md)
