# echarts — 图表生成

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.echarts`（14 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

根据业务数据生成 ECharts 配置 JSON；HTTP 入口在 `action.controller.EchartsController`。

## 2. 核心类

- `EchartsService` — 模板与数据组装

## 3. API

| 路径 | 说明 |
|------|------|
| `/api/echarts/v1/generate/chart` | 通用图表 |
| `/api/echarts/v1/generate/areaRegion/chart` | 区域图 |
| `/api/echarts/v1/generate/relation/chart` | 关系图 |

## 4. 关联

- [action/README.md](../action/README.md)
