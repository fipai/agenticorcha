# common-module — Gradle :common 模块

| 项 | 值 |
|----|-----|
| 路径 | `common/src/main/java/com/nxin/common/` |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

跨模块共享常量与枚举；**无** Spring 业务逻辑；被 `:core` 依赖。

## 2. 主要内容

- `HttpStatus`、`BusinessType`、`DataSourceType` 等枚举/常量

## 3. 构建

```bash
./gradlew :common:build
```

## 4. 关联

- 运行时基础设施见 [common/README.md](../common/README.md)（`com.nxin.chatbot.common`）
