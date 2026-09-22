# 第一阶段：构建阶段
FROM gradle:8.10.2-jdk21 AS build

ARG TASK=bootJar
ARG JAVA_OPTS

WORKDIR /app

# 复制 Gradle 配置文件（利用 Docker 层缓存）
COPY build.gradle settings.gradle gradle.properties* ./
COPY gradle/ ./gradle/

# 复制子模块配置（利用 Docker 层缓存）
COPY common/build.gradle ./common/
COPY core/build.gradle ./core/
COPY agenticorcha-console-web/build.gradle ./agenticorcha-console-web/

# 复制源代码
COPY common/src ./common/src
COPY core/src ./core/src
COPY agenticorcha-console-web/src ./agenticorcha-console-web/src

# 设置 Gradle 构建参数
ENV GRADLE_OPTS="-Dorg.gradle.daemon=false -Dorg.gradle.parallel=true -Dorg.gradle.caching=true"

# 构建项目（构建 agenticorcha-console-web 模块的 bootJar）
RUN gradle :agenticorcha-console-web:$TASK --no-daemon --stacktrace

# 第二阶段：运行阶段
FROM eclipse-temurin:21-jre-jammy

ARG JAVA_OPTS

WORKDIR /app

# 设置时区
ENV TZ=Asia/Shanghai
RUN rm -f /etc/localtime \
    && ln -sv /usr/share/zoneinfo/${TZ} /etc/localtime \
    && echo "${TZ}" > /etc/timezone

# 从构建阶段复制构建产物
COPY --from=build /app/agenticorcha-console-web/build/libs/agenticorcha-console-web.jar app.jar

# 创建日志目录
RUN mkdir -p /app/logs

# 设置工作目录权限
RUN chmod -R 755 /app

# 暴露端口（默认 8088，可在启动时通过 SERVER_PORT 覆盖）
EXPOSE 8088

# 启动应用
ENTRYPOINT []
CMD [ "sh", "-c", "java $JAVA_OPTS -jar app.jar" ]
