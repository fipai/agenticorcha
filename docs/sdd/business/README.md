# business — 业务对象

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.business`（10 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

通用业务对象（Business）配置，供数字人或技能引用。

## 2. 核心类

- `BusinessObjectManageController`、`BusinessObjectPortalController`
- `Business` 实体及相关 Service

## 3. API

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/manage/v1/businessObject/` | BusinessObjectManageController | 管理端 CRUD、指令关联 |
| `/api/portal/v1/businessObject/` | BusinessObjectPortalController | 门户查询 |
