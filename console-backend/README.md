# Agenticorcha Console Service 项目文档

> 数字人管理系统：数字人管理配置、技能功能、知识库等模块集成  
> ES搜索、权限校验、各业务线业务对接

> **位置**：本项目主路径为 `/Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgentOrchaConsole`（2026-08-30 从 `/Users/admin/nxdata/chatbot-service/chatbot-service-develop` 迁移并完成 nxin→fip 重命名）。原路径保留作为历史备份，新迭代请在主路径进行。
>
> **包命名**：`com.fip.chatbot.*` (core/common) + `com.fip.agenticorcha.console.*` (agenticorcha-console-web) + group `com.fip`。第三方 `com.nxin.framework:job-center-*` 与外部服务 URL（`*.nxin.com`）保持原命名空间。

---

## 📋 目录

- [项目介绍](#项目介绍)
- [技术架构](#技术架构)
- [快速开始](#快速开始)
- [部署指南](#部署指南)
- [开发指南](#开发指南)
- [依赖服务](#依赖服务)
- [项目模块](#项目模块)
- [相关文档](#相关文档)

---

## 📖 项目介绍

**Agenticorcha Console Service** 是一个基于 Spring Boot 的数字人管理系统，提供数字人管理配置、技能功能、知识库等核心功能模块，集成了 ES 搜索、权限校验以及各业务线业务对接能力。

### 核心功能

- 🤖 数字人管理配置
- 🧠 技能功能管理
- 📚 知识库管理
- 🔍 ES 搜索引擎集成
- 🔐 权限校验体系
- 🔗 多业务线对接

---

## 🏗️ 技术架构

### 当前版本（2025-01-08）

| 技术栈 | 版本 | 说明 |
|--------|------|------|
| Spring Boot | **3.5.9** | 核心框架 |
| JDK | **21** | Java 运行时 |
| Gradle | **以 Gradle Wrapper 为准（当前 8.5）** | 构建工具 |
| Redis | - | 缓存/会话存储 |
| MySQL | 8.0+ | 关系型数据库 |
| Docker | - | 容器化部署 |

### 历史版本

| 版本日期       | Spring Boot | JDK | Gradle |
|------------|-------------|-----|--------|
| 2025-01-07 | 3.5.9       | 21 | 8.5 |
| 2024-02-03 | 3.1.7       | 21 | 8.5    |
| 2023-04-06 | 2.6.11      | 17 | 7.2    |

---

## 🚀 快速开始

### 前置要求

- ✅ JDK 21
- ✅ 使用 Gradle Wrapper（当前 8.5）
- ✅ Docker Desktop（如使用 Docker 部署）
- ✅ Redis（或使用 Docker Compose 自动启动）
- ✅ MySQL 8.0+

### 本地开发

### 构建基线说明

- 本地开发和 CI 构建都必须使用 `./gradlew`（Windows 使用 `gradlew.bat`）。
- 构建基线以 Gradle Wrapper 为准（当前 8.5），避免使用与 Wrapper 不一致的本机 Gradle 版本。

```bash
# 1. 克隆项目
git clone <repository-url>
cd agenticorcha-console-service

# 2. 配置数据库和 Redis（修改 application.yml 或通过 Apollo 配置）

# 3. 运行应用
./gradlew :core:bootRun

# 或使用 IDE 直接运行 ChatServiceApplication
```

### Docker 部署

```bash
# 使用 Docker Compose（推荐）
docker-compose up -d

# 或使用部署脚本
scripts\deploy-local.bat        # Windows
./scripts/deploy-local.sh        # Linux/Mac
```

详细部署指南请参考：[部署文档](./DEPLOYMENT.md)

---

## 📦 部署指南

### 本地 Docker Desktop 部署

- 📘 [完整部署指南](./DEPLOYMENT.md)
- 🐳 [Docker 使用说明](./DOCKER.md)
- 🔄 [快速重启指南](./scripts/quick-restart.md)

### 云服务部署

- ☁️ [Docker Hub 部署](./DEPLOYMENT.md#21-docker-hub-部署)
- ☁️ [阿里云容器服务](./DEPLOYMENT.md#22-阿里云容器服务部署)
- ☸️ [Kubernetes 部署](./DEPLOYMENT.md#23-kubernetes-部署)

### 升级指南

- 📈 [Spring Boot 3.1.7 → 3.5.9 升级方案](docs/SpringBoot-3.1.7-to-3.5.9-升级方案.md)

---

## 💻 开发指南

### 项目结构

```
agenticorcha-console-service/
├── common/          # 通用模块
│   └── src/
│       └── main/java/com/nxin/common/
├── core/            # 核心模块
│   └── src/
│       ├── main/java/com/nxin/chatbot/
│       └── main/resources/
├── doc/             # 文档目录
├── scripts/         # 部署脚本
├── build.gradle     # 根构建配置
└── settings.gradle  # 项目设置
```

### 核心模块说明

| 模块 | 说明 | 主要功能 |
|------|------|---------|
| `conversation` | 核心对话模块 | 对话管理、消息处理 |
| `action` | 业务 Action 接口 | 业务动作处理 |
| `bot` | 模型通道模块 | LLM 通道管理 |
| `digital` | 数字人管理 | 数字人配置、技能、知识库 |
| `echarts` | ECharts 组件 | 图表生成 |
| `label` | 用户反馈 | 标签和反馈管理 |
| `llm` | 模型回调模块 | LLM 回调处理 |
| `rasa` | Rasa 服务模块 | Rasa 集成 |
| `system` | 系统模块 | 登录、权限、菜单 |
| `znt` | 智农通消息对接 | 消息体系对接 |
| `message` | 消息发送 | 消息推送 |
| `openplat` | 开放平台接口 | 农信开放平台对接 |

### 开发工具

- **IDE**: IntelliJ IDEA 推荐
- **构建工具**: 以 Gradle Wrapper 为准（当前 8.5）
- **Java 版本**: JDK 21
- **代码格式**: 遵循项目现有风格

### 快速重启

修改代码后的快速重启：

```bash
# 重新构建并重启
scripts\rebuild-and-restart.bat  # Windows
./scripts/rebuild-and-restart.sh  # Linux/Mac

# 仅重启容器（不重新构建）
scripts\restart.bat               # Windows
./scripts/restart.sh              # Linux/Mac
```

---

## 🔗 依赖服务

### 1. 大模型 Agent 服务

- **服务名称**: 农信大模型
- **用途**: 提供 LLM 能力

### 2. Rasa 服务

- **服务名称**: rasa-chatbot
- **用途**: 规则型对话处理

### 3. 基础服务

| 服务 | 地址/说明 |
|------|----------|
| 内容中心 | nxincms.i.nxin.com |
| 文件服务 | fileserver.nxin.com |
| 大数据 API 服务 | - |
| 农信搜索引擎 | - |

### 4. 业务服务

- 各业务线对接服务

---

## 📚 相关文档

### 部署文档

- 📘 [Docker 部署指南](./DEPLOYMENT.md) - 完整的 Docker 部署方案
- 🐳 [Docker 使用说明](./DOCKER.md) - Docker 配置和最佳实践
- 🔄 [快速重启指南](./scripts/quick-restart.md) - 修改代码后的快速重启

### 升级文档

- 📈 [Spring Boot 3.1.7 → 3.5.9 升级方案](docs/SpringBoot-3.1.7-to-3.5.9-升级方案.md)

### 问题排查

- 🔧 [Docker 部署问题排查](docs/Docker-部署问题排查.md)
- ⚠️ [常见问题分析](docs/问题分析-sessionStore和静态资源错误.md)

### 技术设计

- 📋 [项目设计文档](docs/项目设计文档.md)
- 📐 [SDD 规范](docs/sdd/architecture/sdd-spec.md) | [模块索引](docs/sdd/README.md)
- 🔄 [流式回复+异步回调](docs/sdd/sse/design/2025-12-16-sse-stream-async-callback-design.md)
- 🌐 [gRPC 通道逻辑分析](docs/sdd/llm/design/gRPC通道逻辑分析报告.md)
- 🔌 [Channel 设计](docs/sdd/conversation/design/2024-09-03Channel-Design.md)
- 🚀 [Bypass 设计](docs/sdd/conversation/design/2024-12-05Bypass-Design.md)

---

## 🔧 常用命令

### Gradle 命令

```bash
# 构建项目
./gradlew clean build

# 运行应用
./gradlew :core:bootRun

# 运行测试
./gradlew test

# 生成 JAR
./gradlew :core:bootJar
```

### Docker 命令

```bash
# 构建镜像
docker build -t agenticorcha-console-service:latest .

# 启动容器
docker-compose up -d

# 查看日志
docker logs -f agenticorcha-console-service

# 重启服务
docker-compose restart agenticorcha-console-service
```

### 快速重启

```bash
# 重新构建并重启
scripts\rebuild-and-restart.bat

# 仅重启容器
scripts\restart.bat
```

---

## 📞 联系方式

如有问题或建议，请联系项目维护团队。

---

## 📝 更新日志

### 2025-01-08
- ✅ Spring Boot 升级至 3.5.9
- ✅ 构建基线统一为 Gradle Wrapper（当前 8.5）
- ✅ 添加 Docker 部署支持
- ✅ 优化文档结构

### 2024-02-03
- ✅ Spring Boot 升级至 3.1.7
- ✅ JDK 升级至 21
- ✅ Gradle 升级至 8.5

---

*最后更新: 2025-01-08*
