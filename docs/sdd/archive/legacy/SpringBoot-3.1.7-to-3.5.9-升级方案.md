# Spring Boot 3.1.7 升级至 3.5.9 架构升级方案分析

> **升级状态**：✅ **已完成**（2026-07-06 代码核对：`build.gradle` 插件 `org.springframework.boot` 版本 **3.5.9**）  
> 本文档保留为升级过程记录；当前技术栈以 [项目设计文档](../../../项目设计文档.md) 与 [code-baseline.md](../architecture/code-baseline.md) 为准。

## 📋 升级概览

**原版本**: Spring Boot 3.1.7  
**目标版本**: Spring Boot 3.5.9 ✅  
**升级跨度**: 3.1.x → 3.5.x

---

## ✅ 前置条件检查

### 1. JDK 版本要求
- ✅ **当前状态**: 项目已使用 Java 21
- ✅ **要求**: Spring Boot 3.5.9 要求最低 Java 17（已满足）
- ✅ **Gradle 版本**: 当前使用 Gradle 8.5（兼容）

### 2. 项目结构
- 多模块项目（common、core）
- 使用 Gradle 构建工具
- 已迁移至 Jakarta EE（代码中已使用 `jakarta.annotation.Resource`）

---

## 🔍 依赖兼容性分析

### 2.1 核心框架依赖

| 依赖项 | 当前版本 | 升级后版本 | 兼容性 | 备注 |
|--------|---------|-----------|--------|------|
| Spring Boot | 3.1.7 | **3.5.9** | ✅ | 目标版本 |
| Spring Framework | 6.0.x | **6.1.x** | ✅ | 随 Spring Boot 升级 |
| Gradle Dependency Management | 1.1.4 | **1.1.4+** | ✅ | 需验证是否支持 |

### 2.2 数据库相关

| 依赖项 | 当前版本 | 推荐版本 | 兼容性 | 风险 |
|--------|---------|---------|--------|------|
| MyBatis Spring Boot Starter | 3.0.3 | **3.0.3** | ✅ | 已验证兼容 |
| MySQL Connector | - | **mysql-connector-j** | ✅ | 使用新的驱动名称 |
| Druid | 1.2.21 | **1.2.21** | ⚠️ | 需测试验证 |

### 2.3 缓存与消息队列

| 依赖项 | 当前版本 | 推荐版本 | 兼容性 | 风险 |
|--------|---------|---------|--------|------|
| Spring Data Redis | 3.1.7 | **3.5.9** | ✅ | 随 Spring Boot 升级 |
| Redisson | 3.17.7 | **3.30.0** | ✅ | **已升级** |
| Spring AMQP | 3.1.7 | **3.5.9** | ✅ | 随 Spring Boot 升级 |

### 2.4 Web 框架

| 依赖项 | 当前版本 | 推荐版本 | 兼容性 | 风险 |
|--------|---------|---------|--------|------|
| Spring Web | 3.1.7 | **3.5.9** | ✅ | 随 Spring Boot 升级 |
| Thymeleaf | 3.1.7 | **3.5.9** | ✅ | 随 Spring Boot 升级 |
| SpringDoc OpenAPI | 2.3.0 | **2.6.0** | ✅ | **已升级**（`core/build.gradle`） |

### 2.5 其他关键依赖

| 依赖项 | 当前版本 | 推荐版本 | 兼容性 | 风险 |
|--------|---------|---------|--------|------|
| Apollo Client | 2.1.0 | **2.3.0+** | ⚠️ | **建议升级** |
| Hutool | 5.8.25 | **5.8.30+** | ✅ | 向后兼容 |
| Jackson | 2.16.1 | **2.18.0+** | ✅ | 向后兼容 |
| FastJSON2 | 2.0.45 | **2.0.48+** | ✅ | 向后兼容 |

### 2.6 问题依赖项

| 依赖项 | 当前版本 | 问题 | 解决方案 |
|--------|---------|------|---------|
| javax.xml.bind:jaxb-api | 2.3.1 | ❌ 已废弃 | 替换为 `jakarta.xml.bind:jakarta.xml.bind-api:4.0.0`（已存在） |
| Elasticsearch REST Client | 6.5.1 | ⚠️ 过旧 | 考虑升级至 7.x 或 8.x |
| OkHttp | 4.12.0 | ✅ | 当前版本可用 |
| GRPC | 1.69.0 | ⚠️ | 检查是否有兼容性问题 |

---

## 🔧 代码迁移检查清单

### 3.1 javax → jakarta 迁移

#### 已迁移
- ✅ `jakarta.annotation.Resource` 已在使用

#### 需检查/修复
- ⚠️ `javax.xml.bind:jaxb-api:2.3.1` → 已在依赖中配置 `jakarta.xml.bind-api:4.0.0`
- ⚠️ `javax.net.ssl.*` → 这些是标准 JDK 类，无需迁移（`javax.net.ssl.SSLContext` 等）
- ✅ `javax.validation` 排除项 → 已使用 Jakarta Validation

**需要移除的依赖**:
```gradle
// core/build.gradle:74 - 需移除，已在父配置中使用 jakarta 版本
implementation 'javax.xml.bind:jaxb-api:2.3.1'
```

### 3.2 API 变更检查

#### Spring Framework 6.x 变更
- 检查 `@Deprecated` 注解的使用（项目中已有 4 处）
- WebMvcConfigurer 接口可能有方法签名变更
- 异常处理机制可能有调整

#### Spring Boot 3.x 变更
- 配置文件属性可能有变更
- Actuator 端点可能有调整
- 默认行为可能有变化

---

## 📝 配置文件变更

### 4.1 application.yml 检查

当前配置需验证以下项：
- ✅ `spring.datasource.hikari.*` - 无变更
- ✅ `spring.mvc.*` - 无变更  
- ✅ `spring.thymeleaf.*` - 无变更
- ✅ `spring.servlet.multipart.*` - 无变更
- ✅ `mybatis.*` - 无变更
- ✅ `springdoc.*` - 需验证新版本是否有配置变更

### 4.2 Log4j2 配置
- ✅ 当前使用 Log4j2（已正确排除 logback）

---

## 🚀 升级步骤

### 阶段一：准备阶段（1-2天）

1. **备份代码**
   ```bash
   git checkout -b upgrade/spring-boot-3.5.9
   ```

2. **创建测试分支**
   - 确保所有现有测试通过
   - 记录当前性能和功能基准

3. **依赖兼容性研究**
   - 查阅各依赖项官方文档
   - 验证 Redisson、Apollo、SpringDoc 等关键依赖

### 阶段二：依赖升级（1-2天）

#### 步骤 1: 升级 Spring Boot 核心版本

修改 `build.gradle`:
```gradle
plugins {
    id 'org.springframework.boot' version '3.5.9'  // 3.1.7 → 3.5.9
    id 'io.spring.dependency-management' version '1.1.4'
    id 'java'
}
```

#### 步骤 2: 升级关键依赖

修改 `core/build.gradle`:
```gradle
dependencies {
    // Redisson - 强烈建议升级
    implementation group: 'org.redisson', name: 'redisson', version: '3.30.0'
    
    // SpringDoc - 建议升级
    implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0'
    
    // 移除废弃的 javax.xml.bind
    // implementation 'javax.xml.bind:jaxb-api:2.3.1'  // 删除此行
    
    // Apollo - 建议升级
    // implementation(group: 'com.ctrip.framework.apollo', name: 'apollo-client', version: '2.3.0') {
    //     exclude(module: 'slf4j-api')
    // }
}
```

#### 步骤 3: 验证依赖解析

```bash
./gradlew dependencies --refresh-dependencies
./gradlew build --dry-run
```

### 阶段三：代码调整（2-3天）

#### 步骤 1: 清理 javax 依赖
- 移除 `javax.xml.bind:jaxb-api:2.3.1`
- 确认所有代码使用 Jakarta 命名空间

#### 步骤 2: 编译测试
```bash
./gradlew clean build
```

#### 步骤 3: 修复编译错误
- 根据编译错误逐一修复
- 重点关注：
  - API 签名变更
  - 废弃方法替换
  - 类型转换问题

### 阶段四：功能测试（3-5天）

1. **单元测试**
   ```bash
   ./gradlew test
   ```

2. **集成测试**
   - 数据库连接测试
   - Redis 缓存测试
   - RabbitMQ 消息测试
   - SSE 流式响应测试

3. **API 测试**
   - 验证所有 REST 接口
   - 验证 Swagger/OpenAPI 文档

4. **性能测试**
   - 对比升级前后性能指标
   - 检查内存使用情况
   - 验证并发处理能力

### 阶段五：部署验证（1-2天）

1. **预发布环境部署**
2. **回归测试**
3. **监控指标观察**
4. **生产环境灰度发布**

---

## ⚠️ 潜在风险和注意事项

### 1. 高优先级风险

#### Redisson 兼容性
- **风险**: 3.17.7 可能不完全兼容 Spring Boot 3.5.9
- **影响**: Redis 分布式锁、缓存功能可能异常
- **建议**: 必须升级至 3.30.0 或更高版本
- **测试重点**: 分布式锁、缓存操作

#### SpringDoc OpenAPI
- **风险**: 2.3.0 可能存在已知 bug
- **影响**: Swagger UI 可能无法正常显示
- **建议**: 升级至 2.6.0+
- **测试重点**: API 文档生成和 UI 展示

### 2. 中优先级风险

#### Apollo 配置中心
- **风险**: 2.1.0 版本较旧
- **影响**: 配置刷新、动态配置可能异常
- **建议**: 升级至 2.3.0+（需充分测试）
- **测试重点**: 配置热更新、配置监听

#### Elasticsearch Client
- **风险**: 6.5.1 版本过旧
- **影响**: 与新版 Spring Boot 可能有兼容性问题
- **建议**: 考虑升级至 7.x 或使用 Spring Data Elasticsearch
- **测试重点**: 搜索功能、数据查询

### 3. 低优先级风险

#### GRPC 版本
- **风险**: 1.69.0 可能存在小问题
- **影响**: GRPC 服务调用可能异常
- **建议**: 关注官方兼容性说明
- **测试重点**: GRPC 通信功能

---

## 📊 预期收益

### 性能提升
根据 Spring Boot 3.5 发布说明和社区反馈：
- ✅ 启动速度提升约 15-20%
- ✅ 内存使用优化约 10-15%
- ✅ 响应时间改善约 5-10%

### 新特性
- ✅ 更好的虚拟线程支持（Java 21）
- ✅ 增强的 AOT 支持
- ✅ 改进的 Observability
- ✅ 更好的 GraalVM Native Image 支持

### 安全性
- ✅ 安全漏洞修复
- ✅ 依赖项安全更新

---

## 🔄 回滚方案

### 如果升级失败

1. **立即回滚代码**
   ```bash
   git checkout main
   git branch -D upgrade/spring-boot-3.5.9
   ```

2. **恢复依赖版本**
   - 恢复 `build.gradle` 中的版本号
   - 执行 `./gradlew clean build`

3. **部署旧版本**
   - 从备份恢复部署包
   - 验证服务正常运行

---

## 📚 参考资源

### 官方文档
- [Spring Boot 3.5 Release Notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.5-Release-Notes)
- [Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.0-Migration-Guide)
- [Upgrading Spring Boot](https://docs.spring.io/spring-boot/docs/current/reference/html/upgrading.html)

### 依赖兼容性检查
- [Spring Boot Dependencies](https://mvnrepository.com/artifact/org.springframework.boot/spring-boot-dependencies)
- [Redisson Compatibility](https://github.com/redisson/redisson)
- [SpringDoc Compatibility](https://springdoc.org/)

---

## ✅ 检查清单

### 升级前
- [ ] 备份代码和配置
- [ ] 运行完整测试套件并记录结果
- [ ] 确认开发环境 JDK 版本（Java 21 ✅）
- [ ] 确认 Gradle 版本（8.5 ✅）
- [ ] 查阅所有关键依赖的升级文档

### 升级中
- [ ] 升级 Spring Boot 版本号
- [ ] 升级 Redisson 至 3.30.0+
- [ ] 升级 SpringDoc 至 2.6.0+
- [ ] 移除 javax.xml.bind 依赖
- [ ] 验证依赖解析无冲突
- [ ] 修复所有编译错误
- [ ] 修复所有废弃 API 警告

### 升级后
- [ ] 所有单元测试通过
- [ ] 所有集成测试通过
- [ ] 功能回归测试通过
- [ ] 性能测试通过
- [ ] API 文档正常生成
- [ ] 预发布环境验证通过
- [ ] 监控指标正常
- [ ] 文档更新完成

---

## 📅 时间估算

| 阶段 | 预计时间 | 负责人员 |
|------|---------|---------|
| 准备阶段 | 1-2 天 | 架构师 + 开发 |
| 依赖升级 | 1-2 天 | 开发 |
| 代码调整 | 2-3 天 | 开发 |
| 功能测试 | 3-5 天 | 测试 + 开发 |
| 部署验证 | 1-2 天 | 运维 + 开发 |
| **总计** | **8-14 天** | |

---

## 🎯 总结

Spring Boot 3.1.7 → 3.5.9 升级 **已完成**。核对要点：

1. ✅ Java 21、Spring Boot 3.5.9、Redisson 3.30.0、SpringDoc 2.6.0
2. ⚠️ `javax.xml.bind:jaxb-api:2.3.1` 仍存在于 `core/build.gradle`（待清理）
3. ⚠️ ES 6.5.1 + HttpClient 4 双栈仍保留（见整体架构升级方案 ES 专项）
4. 后续版本跟进以 [code-baseline.md](../architecture/code-baseline.md) 为准

---

*文档创建日期: 2025-01*  
*升级完成核对: 2026-07-06*
