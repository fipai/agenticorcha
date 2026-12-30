# Python gateway Dockerfile — P2-C.3
# multi-stage 减小镜像,builder 装依赖 + runtime 仅拷 site-packages
#
# build:   docker build -t agenticorcha/gateway:0.1.0 .
# run:     docker run --rm -p 9998:9998 -e DATABASE_URL=... agenticorcha/gateway:0.1.0
#
# 已知约束:
# - docker hub 受限时改用内部 mirror 或离线 tar 导入
# - .venv311/ 不进 image(开发机虚拟环境,不要污染 prod)

# ── Stage 1: builder ─────────────────────────────────────────
FROM python:3.11-slim AS builder

ENV PIP_DISABLE_PIP_VERSION_CHECK=1 \
    PIP_NO_CACHE_DIR=1 \
    PYTHONDONTWRITEBYTECODE=1

WORKDIR /build

# 装依赖走锁文件 —— requirements.txt 里全是 >= 区间,同一份代码两次构建
# 装出来的版本可以不一样,线上跑的是哪一版没人说得清。
COPY requirements.lock ./
# 用 --user 装到 /root/.local,后面 COPY 到 runtime 阶段
RUN pip install --user -r requirements.lock

# ── Stage 2: runtime ─────────────────────────────────────────
FROM python:3.11-slim AS runtime

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONPATH=/app \
    SERVER_HOST=0.0.0.0 \
    SERVER_PORT=9998

# tini 处理 PID 1 信号转发(SIGTERM 等),容器优雅退出
RUN apt-get update && apt-get install -y --no-install-recommends \
    tini \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# 把 builder 装好的 site-packages 拷过来
COPY --from=builder /root/.local /root/.local
ENV PATH=/root/.local/bin:$PATH

# 项目源码(显式列子目录,避免把 .venv311 / data / logs / __pycache__ / .git 拖进去)
COPY gateway/ ./gateway/
COPY shared/ ./shared/
COPY entity/ ./entity/
COPY config/ ./config/
COPY utils/ ./utils/
COPY nlp/ ./nlp/
COPY digital_human/ ./digital_human/
COPY llm_tools/ ./llm_tools/
COPY dify/ ./dify/
COPY workflow/ ./workflow/
COPY db/ ./db/
COPY start.sh ./
COPY scripts/ ./scripts/

# alembic.ini 让 migrations 容器可跑 alembic 命令
COPY db/alembic.ini ./db/

# logs / data 目录
RUN mkdir -p /app/logs /app/data

EXPOSE 9998

# 容器入口 — 默认启 gateway,可被 compose command 覆盖
ENTRYPOINT ["/usr/bin/tini", "--"]
CMD ["uvicorn", "gateway.unified_main:app", "--host", "0.0.0.0", "--port", "9998", "--log-level", "info"]