# common — 公共基础设施

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.common`（约 126 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

Spring 配置、Redis、安全、工具、ES 客户端、上传等横切能力；无独立业务 API 域。

## 2. 子包

| 子包 | 职责 |
|------|------|
| `redis/` | RedisCache、Redisson、FastJSON2 序列化 |
| `config/` | MyBatis、线程池、Apollo、安全 |
| `constants/` | Redis key、业务常量 |
| `utils/` | 字符串、日期、HTTP、JWT |
| `security/` | 鉴权、过滤器 |
| `elasticsearch/` | ES 6.5.1 REST 封装 |
| `upload/` | OSS/本地上传 |
| `base/` | BaseController、统一响应 |

## 3. 关键配置类

- `RedisConfig`、`MyBatisConfig`、`ThreadPoolConfig`
- `OpenClawCallbackSecurityConfig`

## 4. 关联

- Gradle `:common` 模块（共享枚举）见 [common-module/README.md](../common-module/README.md)
- [code-baseline.md](../architecture/code-baseline.md) — 依赖版本
