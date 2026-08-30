# 第一阶段：构建阶段
FROM gradle:8.10.2-jdk21 AS build

ARG TASK=bootJar
ARG COMPILE_PATH=/
ARG JAVA_OPTS

WORKDIR /app

# 复制 Gradle 配置文件（利用 Docker 层缓存）
COPY build.gradle settings.gradle gradle.properties* ./
COPY gradle/ ./gradle/

# 复制子模块配置（利用 Docker 层缓存）
COPY common/build.gradle ./common/
COPY core/build.gradle ./core/

# 复制源代码
COPY common/src ./common/src
COPY core/src ./core/src

# 设置 Gradle 构建参数
ENV GRADLE_OPTS="-Dorg.gradle.daemon=false -Dorg.gradle.parallel=true -Dorg.gradle.caching=true"

# 构建项目（构建 core 模块的 bootWar）
RUN gradle :core:$TASK --no-daemon --stacktrace

# 第二阶段：运行阶段
FROM eclipse-temurin:21-jdk-jammy

ARG TASK=bootJar
ARG COMPILE_PATH=/
ARG JAVA_OPTS

WORKDIR /app

# 设置时区
ENV TZ=Asia/Shanghai
RUN rm -f /etc/localtime \
    && ln -sv /usr/share/zoneinfo/${TZ} /etc/localtime \
    && echo "${TZ}" > /etc/timezone

# 从构建阶段复制构建产物
COPY --from=build /app/core/build/libs/*.jar app.jar

# 创建日志目录
RUN mkdir -p /app/logs

# 设置工作目录权限
RUN chmod -R 755 /app

# 暴露端口
EXPOSE 8080

# 启动应用
ENTRYPOINT []
CMD [ "sh", "-c", "java $JAVA_OPTS -jar app.jar" ]

