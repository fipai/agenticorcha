#!/usr/bin/env bash
# tests/integration/run_all.sh — 跑 PG 集成测试全套
#
# 用法:
#   bash tests/integration/run_all.sh
#
# 依赖:
#   - testcontainers>=4.10 (psycopg3 driver)
#   - docker daemon + postgres:16-alpine image (本地或 cache)
#   - docker hub 网络可达（或设 TESTCONTAINERS_RYUK_DISABLED=true 跳过 ryuk）
#
# 跳过 ryuk:无网络下载 testcontainers/ryuk 时必设,否则 container 启不来。
# CI 环境默认网络可达,可省略。

cd "$(dirname "$0")/../.."

# 默认禁用 ryuk — 用户的开发机无外网时也能跑
export TESTCONTAINERS_RYUK_DISABLED="${TESTCONTAINERS_RYUK_DISABLED:-true}"

GREEN="\033[32m"; RED="\033[31m"; YELLOW="\033[33m"; RESET="\033[0m"
ok()   { printf "${GREEN}✅ %s${RESET}\n" "$*"; }
warn() { printf "${YELLOW}⚠️  %s${RESET}\n" "$*"; }
err()  { printf "${RED}❌ %s${RESET}\n" "$*"; }

PY=".venv311/bin/python"
[ ! -x "$PY" ] && { err "未找到 $PY"; exit 1; }

# 1. test_pg_migrations
echo
echo "═══ Phase 1: PG migration parity ═══"
if "$PY" tests/integration/test_pg_migrations.py; then
  ok "test_pg_migrations 通过"
else
  err "test_pg_migrations 失败"
  exit 1
fi

# 2. test_pg_models
echo
echo "═══ Phase 2: PG ORM models ═══"
if "$PY" tests/integration/test_pg_models.py; then
  ok "test_pg_models 通过"
else
  err "test_pg_models 失败"
  exit 1
fi

echo
echo "═══════════════════════════════════"
ok "PG 集成测试全套通过 (3 + 5 cases)"
echo "═══════════════════════════════════"