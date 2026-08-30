# engram — 记忆（Soul & Memory）

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.engram`（10 文件） |
| 实现状态 | ✅ 双后端已落地；默认 `backend=engram`，Apollo 切 `ai-brain` 启用迁移 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

- Java 侧 Engram 记忆读写，与对话上下文集成。
- **AI Brain（Rust）** 全流程见 [integration/ai-brain/](../integration/ai-brain/)（非本包）。

## 2. 核心类

| 类 | 职责 |
|----|------|
| `EngramMemoryOrchestrator` | 召回/写入编排（`backend` 分支） |
| `EngramClient` | Engram `/v1/*` |
| `AiBrainExternalMemoryClient` | AI Brain `/brain/external/*` |
| `AiBrainRecallAdapter` | recall → `ai-brain-v1` JSON |
| `EngramProperties` | `chatbot.engram.*` 配置 |

## 3. 配置（`chatbot.engram`）

| 键 | 默认 | 说明 |
|----|------|------|
| `enabled` | `false` | 总开关 |
| `backend` | `engram` | `engram` \| `ai-brain` |
| `baseUrl` | `""` | Engram API（`backend=engram`） |
| `aiBrainBaseUrl` | `""` | AI Brain API（`backend=ai-brain`，`https://ace.nxin.com`） |
| `recall.k` | `8` | 召回条数 |
| `recall.fetchSoulSnapshot` | `true` | Engram 写后是否拉 soul |
| `recall.includeHistory` | `false` | AI Brain recall 是否带 history |
| `commit.reflect` | `true` | AI Brain commit 是否 reflect |
| `cache.userTtlDays` | `30` | 用户 soul/memory Redis TTL（天） |
| `channel.zxh2Enabled` / `openclawEnabled` | `true` | 按通道启用记忆 |

Apollo 命名空间覆盖；`isConfigured()` = `enabled` 且 `baseUrl` 非空。

## 4. 专项设计

- [2026-06-29-soul-memory-integration-design.md](./design/2026-06-29-soul-memory-integration-design.md) — 现网 Engram `/v1/*`（已落地）
- [2026-07-06-engram-to-ai-brain-external-memory-migration-design.md](./design/2026-07-06-engram-to-ai-brain-external-memory-migration-design.md) — **迁移至** `ace.nxin.com` `/brain/external/*`（待实施）
- 外部 API 规格：[2026-07-06/外部模型记忆接入接口文档.md](./2026-07-06/外部模型记忆接入接口文档.md)

## 5. 规划项

- 📋 Apollo 生产灰度：`backend=ai-brain` + `ai-brain-base-url=https://ace.nxin.com`
- 📋 `AiBrainExternalMemoryLiveIntegrationTest` 自动化联调
