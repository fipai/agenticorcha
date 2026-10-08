#!/usr/bin/env bash
# scripts/prod-start.sh — 一键起 Python gateway + Postgres prod 栈
#
# 用法:
#   bash scripts/prod-start.sh          # build + migrations + up
#   bash scripts/prod-start.sh --build  # 强制重新 build image
#   bash scripts/prod-start.sh --logs   # 起完跟日志
#   bash scripts/prod-start.sh --stop   # docker-compose down
#
# 环境变量(从 .env.prod 或 export 读):
#   POSTGRES_PASSWORD          必填
#   POSTGRES_USER              默认 postgres
#   POSTGRES_DB                默认 agenticorcha
#   POSTGRES_PORT              默认 5432 (host 端口映射)
#   GATEWAY_PORT               默认 9998 (host 端口映射)
#   AGENTICORCHA_FIP_API_TOKEN 必填,prod 必须显式注入
#   AGENTICORCHA_INTERNAL_ADMIN_TOKEN 必填
#   AUTH_REQUIRED              默认 true
#   LOG_LEVEL                  默认 info

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

COMPOSE="docker-compose -f docker-compose.prod.yml"

# 必填项检查
need_env() {
  local name="$1"
  if [ -z "${!name:-}" ]; then
    echo "❌ 环境变量 $name 未设置"
    echo "   export $name=... 或写到 .env.prod"
    exit 2
  fi
}

# 读 .env.prod(若有)
[ -f .env.prod ] && set -a && . ./.env.prod && set +a

need_env POSTGRES_PASSWORD
need_env AGENTICORCHA_FIP_API_TOKEN
need_env AGENTICORCHA_INTERNAL_ADMIN_TOKEN

cmd="${1:-up}"

case "${cmd}" in
  --stop|stop)
    echo "=== docker-compose down ==="
    $COMPOSE down
    echo "✅ 完成"
    ;;
  --build|build)
    echo "=== docker-compose build (no cache) ==="
    $COMPOSE build --no-cache
    echo "✅ build 完成"
    ;;
  --logs|logs)
    $COMPOSE logs -f gateway
    ;;
  up|"")
    echo "=== docker-compose build ==="
    $COMPOSE build

    echo
    echo "=== migrations (run + exit) ==="
    $COMPOSE up --abort-on-container-exit migrations

    echo
    echo "=== gateway (long-running) ==="
    $COMPOSE up -d gateway

    echo
    echo "=== 等待健康检查 ==="
    local_port="${GATEWAY_PORT:-9998}"
    for i in 1 2 3 4 5 6 7 8 9 10; do
      sleep 2
      if code="$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 "http://localhost:${local_port}/api/v1/health" 2>/dev/null || echo 000)"; then
        if [ "$code" = "200" ]; then
          echo "✅ gateway :${local_port} /api/v1/health = 200"
          echo
          echo "状态:"
          $COMPOSE ps
          exit 0
        fi
      fi
    done
    echo "⚠️ gateway 启动超时(20s),看日志:"
    $COMPOSE logs --tail=50 gateway
    exit 1
    ;;
  *)
    echo "usage: $0 {up|build|logs|stop}"
    exit 2
    ;;
esac