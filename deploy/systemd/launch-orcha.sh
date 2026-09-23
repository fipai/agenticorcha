#!/bin/bash
#
# launch-orcha.sh — 启动 orcha-gateway (:9998) 单进程前台模式
#
# systemd unit 调这个脚本;脚本负责:
#   1. cd 到 /opt/orcha (uvicorn 需要)
#   2. source runtime.env (非敏感: URL/port/timeout/LOG_LEVEL 等)
#   3. source /etc/orcha/secrets.env (敏感: API_KEY / TOKEN 等, mode 600 root only)
#   4. 设 PYTHONPATH (gateway imports 跨多个 dir)
#   5. exec uvicorn (exec 让 SIGTERM/SIGQUIT 直接传给 uvicorn, 优雅关停)
#
# 注意: 跟 dev 模式 start.sh 不同, 这里只起 1 个进程 (gateway);
#       agent_gateway:8181 在 ECS 上是另一个 docker / 进程, 不归这个 unit 管.

set -e

cd /opt/orcha

# ── runtime.env (非敏感配置) ──────────────────────────────────────────────────
# systemd EnvironmentFile 不识别 export 前缀, 所以 .env 是 X=Y 格式;
# 但 dev 环境 start.sh 用的是 export X=Y. 这里两种都识别.
# 内容只放非敏感: URL / port / timeout / LOG_LEVEL / SANDBOX_MODE 等.
# ❌ 不要放 API_KEY / TOKEN / SECRET 等 (审计 agent 会抓 + ECS 不应留痕).
if [ -f /opt/orcha/runtime.env ]; then
  set -a
  # shellcheck disable=SC1091
  source /opt/orcha/runtime.env
  set +a
fi

# ── secrets 加载: sops 解密优先, 文件 fallback ────────────────────────────────
# 优先级: sops decrypt (in-memory) > /etc/orcha/secrets.env (手工文件)
#
# M6.6+ 流程:
#   1. 如果 /opt/orcha/deploy/secrets/secrets.enc.env + age key + sops 都在
#      → sops --decrypt 写到 mktemp 临时文件, source 进环境, 立刻删
#      (无文件落地, 跟 ProtectSystem=strict 兼容, 不需要 ReadWritePaths 改 /etc)
#   2. 否则降级到 source /etc/orcha/secrets.env (M6.6 老边界, 运维手工维护)
#
# 任一路径都允许 secrets 覆盖 runtime.env 同名变量.
SOPS_LOADED=0
if [ -f /opt/orcha/deploy/secrets/secrets.enc.env ] \
   && [ -f "${SOPS_AGE_KEY_FILE:-/etc/orcha/age.key}" ] \
   && command -v sops >/dev/null 2>&1; then
  export SOPS_AGE_KEY_FILE="${SOPS_AGE_KEY_FILE:-/etc/orcha/age.key}"
  SECRETS_TMP=$(mktemp /opt/orcha/.secrets.XXXXXX.tmp) || SECRETS_TMP=$(mktemp)
  # shellcheck disable=SC2064
  trap "rm -f '$SECRETS_TMP'" EXIT
  if sops --decrypt /opt/orcha/deploy/secrets/secrets.enc.env > "$SECRETS_TMP" 2>/dev/null; then
    set -a
    # shellcheck disable=SC1090
    source "$SECRETS_TMP"
    set +a
    echo "[launch-orcha] secrets: sops decrypt OK (in-memory)"
    SOPS_LOADED=1
  else
    echo "[launch-orcha] secrets: sops decrypt 失败, 降级到 /etc/orcha/secrets.env" >&2
  fi
  rm -f "$SECRETS_TMP"
  trap - EXIT
fi

if [ "$SOPS_LOADED" -eq 0 ] && [ -f /etc/orcha/secrets.env ]; then
  echo "[launch-orcha] secrets: 从 /etc/orcha/secrets.env 加载 (手工文件)"
  set -a
  # shellcheck disable=SC1091
  source /etc/orcha/secrets.env
  set +a
fi

# ── PYTHONPATH: gateway 跨多个 dir import ────────────────────────────────────
# 跟 dev 模式 start.sh 第 19 行完全一致 (start.sh 是 nohup 启 4 个服务用的,
# 这里单进程 exec uvicorn, 变量必须自己 export).
export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"

# ── exec uvicorn (单进程前台, 信号透传) ──────────────────────────────────────
exec /opt/orcha/.venv311/bin/python \
  -m uvicorn gateway.unified_main:app \
  --host 0.0.0.0 --port 9998 \
  --log-level info \
  --no-access-log