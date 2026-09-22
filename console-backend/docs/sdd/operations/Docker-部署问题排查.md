# Docker 部署问题排查指南

## 问题：sessionStore Bean 创建失败

### 错误信息
```
Caused by: org.springframework.beans.factory.UnsatisfiedDependencyException: 
Error creating bean with name 'sessionStore' defined in class path resource
```

### 原因分析

1. **CAS 客户端依赖**: 项目使用了 `spring-boot-starter-cas`，它会自动配置会话存储
2. **Redis 会话存储**: CAS 客户端需要 Redis 来存储会话信息
3. **配置加载问题**: Docker 容器中可能缺少 Redis 连接配置，或 Apollo 配置未正确加载

### 解决方案

#### 方案一：禁用 CAS 自动配置（如果不需要 CAS 功能）

如果项目不需要完整的 CAS 功能，可以禁用 CAS 自动配置：

修改 `ChatServiceApplication.java`:

```java
@SpringBootApplication(exclude = {
    ElasticsearchClientAutoConfiguration.class,
    HttpClientAutoConfiguration.class,
    RestClientAutoConfiguration.class,
    // 添加以下行禁用 CAS 自动配置
    // org.jasig.cas.client.spring.boot.autoconfigure.CasClientAutoConfiguration.class
})
```

**注意**: 需要确认 CAS 的完整类名，可能需要通过日志或源码查找。

#### 方案二：确保 Redis 配置正确（推荐）

在 Docker 容器中提供 Redis 连接配置：

**方式 A: 通过环境变量**

修改 `docker-compose.yml`:

```yaml
services:
  agenticorcha-console-service:
    environment:
      - SPRING_DATA_REDIS_HOST=redis-host
      - SPRING_DATA_REDIS_PORT=6379
      - SPRING_DATA_REDIS_PASSWORD=your-password
      - SPRING_DATA_REDIS_DATABASE=0
      # Apollo 配置（如果需要）
      - APOLLO_BOOTSTRAP_ENABLED=true
      - APOLLO_META_SERVER=http://apollo-config:8080
```

**方式 B: 使用外部配置文件**

在 `docker-compose.yml` 中挂载配置文件：

```yaml
services:
  agenticorcha-console-service:
    volumes:
      - ./config/application-docker.yml:/app/config/application.yml
      - ./logs:/app/logs
    environment:
      - SPRING_CONFIG_LOCATION=file:/app/config/application.yml
```

创建 `config/application-docker.yml`:

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:}
      database: ${REDIS_DATABASE:0}
      timeout: 6000ms
      lettuce:
        pool:
          max-active: 8
          max-idle: 8
          min-idle: 0
```

#### 方案三：使用 Docker Compose 启动 Redis

在 `docker-compose.yml` 中添加 Redis 服务：

```yaml
version: '3.8'

services:
  redis:
    image: redis:7-alpine
    container_name: chatbot-redis
    ports:
      - "6379:6379"
    volumes:
      - redis-data:/data
    command: redis-server --appendonly yes
    networks:
      - chatbot-network

  agenticorcha-console-service:
    depends_on:
      - redis
    environment:
      - SPRING_DATA_REDIS_HOST=redis
      - SPRING_DATA_REDIS_PORT=6379
      # ... 其他环境变量

volumes:
  redis-data:

networks:
  chatbot-network:
    driver: bridge
```

### 验证步骤

1. **检查 Redis 连接**

```bash
# 在容器内测试 Redis 连接
docker exec -it agenticorcha-console-service sh
# 如果容器内安装了 redis-cli
redis-cli -h redis-host -p 6379 ping
```

2. **查看应用日志**

```bash
docker logs -f agenticorcha-console-service | grep -i redis
docker logs -f agenticorcha-console-service | grep -i session
```

3. **检查环境变量**

```bash
docker exec agenticorcha-console-service env | grep REDIS
docker exec agenticorcha-console-service env | grep SPRING
```

### 临时解决方案（仅用于测试）

如果需要快速测试，可以临时禁用 CAS 客户端：

修改 `core/build.gradle`:

```gradle
// 临时注释 CAS 依赖
//cas start
//implementation group: 'org.jasig.cas.client', name: 'spring-boot-starter-cas', version: '3.2.3.196'
//implementation group: 'com.esotericsoftware.kryo', name: 'kryo5', version: '5.5.0'
//cas end
```

**注意**: 这会禁用所有 CAS 功能，仅用于测试目的。

### 完整解决方案示例

创建一个新的 `docker-compose.redis.yml`:

```yaml
version: '3.8'

services:
  redis:
    image: redis:7-alpine
    container_name: chatbot-redis
    ports:
      - "6379:6379"
    volumes:
      - redis-data:/data
    command: redis-server --appendonly yes
    networks:
      - chatbot-network
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 10s
      timeout: 5s
      retries: 5

  agenticorcha-console-service:
    build:
      context: .
      dockerfile: Dockerfile
      args:
        TASK: bootJar
    image: agenticorcha-console-service:latest
    container_name: agenticorcha-console-service
    depends_on:
      redis:
        condition: service_healthy
    ports:
      - "8080:8080"
    environment:
      - JAVA_OPTS=-Xms1g -Xmx4g -XX:MaxMetaspaceSize=1g -Xss512k -Denv=dev
      - TZ=Asia/Shanghai
      # Redis 配置
      - SPRING_DATA_REDIS_HOST=redis
      - SPRING_DATA_REDIS_PORT=6379
      - SPRING_DATA_REDIS_DATABASE=0
      # 如果需要密码
      # - SPRING_DATA_REDIS_PASSWORD=your-password
    volumes:
      - ./logs:/app/logs
    restart: unless-stopped
    networks:
      - chatbot-network

volumes:
  redis-data:

networks:
  chatbot-network:
    driver: bridge
```

使用方式：

```bash
# 启动 Redis 和 Agenticorcha Console Service
docker-compose -f docker-compose.redis.yml up -d

# 查看日志
docker-compose -f docker-compose.redis.yml logs -f
```

### 下一步

1. 根据实际情况选择合适的方案
2. 确保 Redis 配置正确
3. 验证 Apollo 配置（如果使用）
4. 重新部署并测试

