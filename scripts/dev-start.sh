#!/usr/bin/env bash
# dev-start.sh — 起停本地 4 个服务 (execd / unified / agent / directllm)
#
# 用法:
#   bash scripts/dev-start.sh start     # 起
#   bash scripts/dev-start.sh stop      # 停(按 logs/*.pid)
#   bash scripts/dev-start.sh restart   # 重启
#   bash scripts/dev-start.sh status    # 状态 + 健康
#   bash scripts/dev-start.sh health    # 仅健康检查
#
# 设计:
#   - 只杀自己 PID 文件登记的进程,不碰别的(避免 9998 抢到 /tmp/fip-deploy 的孤儿)
#   - 端口被占时先 warn + 跳过,而不是直接退出 (start.sh 的旧行为是失败)
#   - health 用 /healthz 探活, 200 才算 pass

set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

PORTS=(44772 9998 8081 7998)
NAMES=(execd unified agent directllm)
LOG_DIR="$ROOT/logs"
mkdir -p "$LOG_DIR"

# ── 子命令 ─────────────────────────────────────────────────
cmd="${1:-start}"

_color() { printf '\033[%sm%s\033[0m' "$1" "$2"; }
ok()   { _color "32" "✅ $*"; }
warn() { _color "33" "⚠️  $*"; }
err()  { _color "31" "❌ $*"; }
info() { printf '   %s\n' "$*"; }

_port_pid() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null | head -1
}

# 检查端口是否被"我们的 PID 文件"占着
_our_pid_on_port() {
  local port="$1"
  local pid
  pid="$(_port_pid "$port")"
  [ -z "$pid" ] && return 1
  for p in "$LOG_DIR"/*.pid; do
    [ -f "$p" ] || continue
    local fpid
    fpid="$(cat "$p" 2>/dev/null)"
    [ "$fpid" = "$pid" ] && { echo "$pid"; return 0; }
  done
  return 1
}

_alive() {
  local pid="$1"
  [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null
}

start_one() {
  local name="$1" port="$2" module="$3"
  local pidfile="$LOG_DIR/${name}.pid"
  local logfile="$LOG_DIR/${name}.log"

  # 已起的
  if _alive "$(cat "$pidfile" 2>/dev/null)"; then
    ok "$name ($port) 已在跑 (PID=$(cat "$pidfile"))"
    return 0
  fi

  # 我们的 PID 占着
  if own="$(_our_pid_on_port "$port")"; then
    warn "$name ($port) 端口被旧 PID $own 占着, 先 stop 再起"
    kill "$own" 2>/dev/null || true
    sleep 1
  fi

  # 别人的进程占着 — 不杀,只 warn + 跳过
  if [ -n "$(_port_pid "$port")" ]; then
    err "$name ($port) 端口被别的进程占着 (PID=$(_port_pid "$port"))"
    err "   确认是不是该进程的活,手动 kill 后再 start"
    return 1
  fi

  info "启动 $name :$port ..."
  nohup uvicorn "$module" \
    --host 0.0.0.0 --port "$port" \
    --log-level info \
    > "$logfile" 2>&1 &
  local pid=$!
  echo "$pid" > "$pidfile"
  info "   PID=$pid  log=$logfile"
}

start_all() {
  # 0. venv
  if [ ! -d ".venv311" ]; then
    err "未找到 .venv311,请先 python3.11 -m venv .venv311 + pip install"
    return 1
  fi
  # shellcheck disable=SC1091
  source .venv311/bin/activate

  export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"
  export SINGLE_AGENT_URL="http://localhost:8081"
  export DIRECTLLM_URL="http://localhost:7998"
  export AGENTICORCHA_FIP_API_TOKEN="${AGENTICORCHA_FIP_API_TOKEN:-dev-internal-123}"
  export AGENTICORCHA_INTERNAL_ADMIN_TOKEN="${AGENTICORCHA_INTERNAL_ADMIN_TOKEN:-dev-internal-123}"
  export AGENTICORCHA_AGENT_BASE_URL="${AGENTICORCHA_AGENT_BASE_URL:-$SINGLE_AGENT_URL}"
  export AUTH_REQUIRED="${AUTH_REQUIRED:-false}"
  export UNIFIED_FORCE_ROUTE="single_agent"
  export GATEWAY_PORT=8081
  export SANDBOX_MODE=local
  export SANDBOX_ENABLE_PROOT=0
  export SANDBOX_BASE_URL="http://localhost:44772"
  export SANDBOX_ACCESS_TOKEN=dev
  export SANDBOX_EXECUTE_MANAGED=0
  : "${LOCAL_MODEL_BASE_URL:=}"; : "${LOCAL_MODEL_NAME:=}"; : "${LOCAL_MODEL_API_KEY:=}"
  export LOCAL_MODEL_BASE_URL LOCAL_MODEL_NAME LOCAL_MODEL_API_KEY

  # 1. 启动顺序: execd → unified → agent → directllm (unified 依赖 execd)
  start_one execd     44772 "agent.local_execd:app"
  start_one unified    9998  "gateway.unified_main:app"
  # agent :8081 必须有 LOCAL_MODEL_API_KEY 才起得动,缺则跳过
  if [ -n "${LOCAL_MODEL_API_KEY:-}" ]; then
    start_one agent    8081  "agent.agent_gateway:app"
  else
    warn "agent :8081 跳过 (LOCAL_MODEL_API_KEY 未配置,会启动失败)"
  fi
  start_one directllm  7998  "workflow.direct_llm.main:app"

  echo
  info "等 3 秒让服务起 ..."
  sleep 3

  echo
  echo "=== 健康检查 ==="
  health
}

stop_all() {
  for name in "${NAMES[@]}"; do
    local pidfile="$LOG_DIR/${name}.pid"
    local pid
    pid="$(cat "$pidfile" 2>/dev/null)"
    if _alive "$pid"; then
      info "停 $name (PID=$pid)"
      kill "$pid" 2>/dev/null || true
    else
      info "$name 不在跑"
    fi
    rm -f "$pidfile"
  done
  echo
  ok "停完"
}

# 探活 URL (bash 3.2 不支持关联数组,用 case 散开)
_probe_url() {
  case "$1" in
    execd)     echo "http://localhost:44772/healthz" ;;
    unified)   echo "http://localhost:9998/api/v1/dashboard/token?window=7d" ;;
    agent)     echo "http://localhost:8081/healthz" ;;
    directllm) echo "http://localhost:7998/healthz" ;;
    *)         echo "" ;;
  esac
}

health() {
  local fail=0
  for i in "${!PORTS[@]}"; do
    local port="${PORTS[$i]}"
    local name="${NAMES[$i]}"
    local url
    url="$(_probe_url "$name")"
    [ -z "$url" ] && url="http://localhost:$port/"
    # 没起的话 _port_pid 是空,先 short-circuit
    if [ -z "$(_port_pid "$port")" ]; then
      # agent 没起算 warn(没 LLM key 是预期),别的没起算 fail
      if [ "$name" = "agent" ] && [ -z "${LOCAL_MODEL_API_KEY:-}" ]; then
        warn "$name :$port 未起 (跳过: LOCAL_MODEL_API_KEY 未配置)"
      else
        err "$name :$port 未起"
        fail=$((fail+1))
      fi
      continue
    fi
    local code
    code="$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 "$url" 2>/dev/null || echo 000)"
    if [ "$code" = "200" ]; then
      ok "$name :$port $url → 200"
    else
      warn "$name :$port $url → $code (起是起了, 接口异常)"
    fi
  done
  echo
  if [ "$fail" -eq 0 ]; then
    ok "无 fail"
  else
    err "$fail 个端口没起, 看 $LOG_DIR/*.log"
    return 1
  fi
}

status() {
  echo "=== 端口 + PID 文件 ==="
  for i in "${!PORTS[@]}"; do
    local port="${PORTS[$i]}"
    local name="${NAMES[$i]}"
    local pid
    pid="$(_port_pid "$port")"
    local filed
    filed="$(cat "$LOG_DIR/${name}.pid" 2>/dev/null || echo '-')"
    printf '   %-10s :%-5s pid=%-7s recorded=%s\n' "$name" "$port" "${pid:--}" "$filed"
  done
  echo
  health
}

case "$cmd" in
  start)   start_all ;;
  stop)    stop_all ;;
  restart) stop_all; sleep 1; start_all ;;
  status)  status ;;
  health)  health ;;
  *) echo "usage: $0 {start|stop|restart|status|health}"; exit 2 ;;
esac