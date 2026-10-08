#!/usr/bin/env bash
# verify_pg_migrations.sh — P2-C.1: 在干净 PG 上跑 alembic 双向迁移,验证 parity
#
# 用法:
#   bash scripts/verify_pg_migrations.sh           # 起新容器 + 跑 + 保留容器
#   bash scripts/verify_pg_migrations.sh --keep    # 默认:保留容器供 P2-C.2 复用
#   bash scripts/verify_pg_migrations.sh --clean   # 跑完删容器
#   bash scripts/verify_pg_migrations.sh --reuse   # 复用已在跑的 pg-p2c 容器
#
# 验证项:
#   - alembic upgrade head 0 error
#   - alembic downgrade base 0 error
#   - alembic upgrade head (再来一遍) 0 error(双向幂等)
#   - 22 张业务表 + alembic_version 全在(SELECT count(*) FROM information_schema.tables)

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

PG_CONTAINER="pg-p2c"
PG_PORT="5433"
PG_PASSWORD="test"
EXPECTED_TABLES=23   # 22 业务表 + alembic_version

mode="${1:---keep}"

_color() { printf '\033[%sm%s\033[0m' "$1" "$2"; }
ok()   { _color "32" "✅ $*"; }
warn() { _color "33" "⚠️  $*"; }
err()  { _color "31" "❌ $*"; }
info() { printf '   %s\n' "$*"; }

require_docker() {
  if ! command -v docker >/dev/null 2>&1; then
    err "docker 不在 PATH"; exit 2
  fi
  if ! docker info >/dev/null 2>&1; then
    err "docker daemon 未跑"; exit 2
  fi
}

require_psycopg2() {
  if ! .venv311/bin/python -c "import psycopg2" 2>/dev/null; then
    info "psycopg2 未装,正在装 psycopg2-binary..."
    .venv311/bin/pip install --quiet psycopg2-binary
  fi
}

container_running() {
  docker ps --filter "name=${PG_CONTAINER}" --format '{{.Names}}' 2>/dev/null | grep -q "^${PG_CONTAINER}$"
}

start_container() {
  if container_running; then
    ok "容器 ${PG_CONTAINER} 已在跑,直接复用"
    return 0
  fi
  info "启动 ${PG_CONTAINER} (postgres:16-alpine @ :${PG_PORT})..."
  docker run -d --name "${PG_CONTAINER}" \
    -e POSTGRES_PASSWORD="${PG_PASSWORD}" \
    -e POSTGRES_USER=postgres \
    -e POSTGRES_DB=postgres \
    -p "${PG_PORT}:5432" \
    postgres:16-alpine >/dev/null
  # 等 ready
  for i in 1 2 3 4 5 6 7 8 9 10; do
    if docker exec "${PG_CONTAINER}" pg_isready -U postgres >/dev/null 2>&1; then
      ok "PG ready"; return 0
    fi
    sleep 1
  done
  err "PG 启动超时(10s)"; exit 1
}

run_upgrade() {
  local label="$1"
  info "[${label}] alembic upgrade head"
  # 用 postgresql+psycopg (psycopg 3 driver),与 requirements.txt 一致;
  # 不写 driver 走 SQLAlchemy 内置 default → psycopg2,两者都通,prod 跟 deps 走
  DATABASE_URL="postgresql+psycopg://postgres:${PG_PASSWORD}@localhost:${PG_PORT}/postgres" \
    .venv311/bin/alembic -c db/alembic.ini upgrade head 2>&1 | tail -20
}

run_downgrade_base() {
  info "alembic downgrade base"
  DATABASE_URL="postgresql+psycopg://postgres:${PG_PASSWORD}@localhost:${PG_PORT}/postgres" \
    .venv311/bin/alembic -c db/alembic.ini downgrade base 2>&1 | tail -20
}

verify_tables() {
  local actual
  actual="$(docker exec "${PG_CONTAINER}" psql -U postgres -tAc \
    "SELECT count(*) FROM information_schema.tables WHERE table_schema='public';")"
  if [ "${actual}" = "${EXPECTED_TABLES}" ]; then
    ok "业务表 + version 表 = ${actual} 张 (期望 ${EXPECTED_TABLES})"
  else
    err "表数 ${actual} != 期望 ${EXPECTED_TABLES}"
    docker exec "${PG_CONTAINER}" psql -U postgres -c "\dt"
    exit 1
  fi
}

verify_business_tables_empty() {
  # alembic_version 是 metadata,downgrade 后仍残留(预期行为);
  # 业务表应该全清零
  local actual
  actual="$(docker exec "${PG_CONTAINER}" psql -U postgres -tAc \
    "SELECT count(*) FROM information_schema.tables
     WHERE table_schema='public' AND table_name != 'alembic_version';")"
  if [ "${actual}" = "0" ]; then
    ok "downgrade 后业务表清零 (alembic_version 残留属预期)"
  else
    err "downgrade 后剩 ${actual} 张业务表,应为 0"
    docker exec "${PG_CONTAINER}" psql -U postgres -c "\dt"
    exit 1
  fi
}

cleanup() {
  case "${mode}" in
    --clean)
      info "清理容器 ${PG_CONTAINER}"
      docker rm -f "${PG_CONTAINER}" >/dev/null 2>&1 || true
      ;;
    --keep|--reuse)
      ok "容器 ${PG_CONTAINER} 保留(端口 ${PG_PORT})"
      ;;
    *)
      warn "未知 mode=$mode,默认 --keep"
      ;;
  esac
}

main() {
  require_docker
  require_psycopg2

  if [ "${mode}" = "--reuse" ]; then
    if ! container_running; then
      err "--reuse 但 ${PG_CONTAINER} 未跑"; exit 1
    fi
    ok "复用 ${PG_CONTAINER}"
  else
    # 默认先清干净(若旧容器存在)
    docker rm -f "${PG_CONTAINER}" >/dev/null 2>&1 || true
    start_container
  fi

  echo
  echo "═══ Phase 1: fresh PG upgrade ═══"
  run_upgrade "upgrade-1"
  verify_tables
  ok "phase 1 通过"

  echo
  echo "═══ Phase 2: downgrade base ═══"
  run_downgrade_base
  verify_business_tables_empty

  echo
  echo "═══ Phase 3: 二次 upgrade head(幂等)═══"
  run_upgrade "upgrade-2"
  verify_tables
  ok "phase 3 通过"

  echo
  echo "═══ 总结 ═══"
  ok "PG parity 验证通过 — 12 migration × 2 cycle 0 fail"
}

main
cleanup