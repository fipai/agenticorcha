#!/bin/bash
#
# launch-direct-llm.sh — 启动 orcha-direct-llm (:7998) 单进程前台模式
#
# DirectLLM 是 LLM 流式 SSE 路由器 (绕过 sandbox, 直连模型 API).
# systemd unit orcha-direct-llm.service 调这个脚本.
#
# 跟 launch-orcha.sh 共用大部分逻辑, 只差模块名和端口.
# secrets 加载逻辑一致: 先 runtime.env (非敏感), 再 /etc/orcha/secrets.env (敏感).

set -e

cd /opt/orcha

if [ -f /opt/orcha/runtime.env ]; then
  set -a
  # shellcheck disable=SC1091
  source /opt/orcha/runtime.env
  set +a
fi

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
    echo "[launch-direct-llm] secrets: sops decrypt OK (in-memory)"
  else
    echo "[launch-direct-llm] secrets: sops decrypt 失败, 降级到 /etc/orcha/secrets.env" >&2
  fi
  rm -f "$SECRETS_TMP"
  trap - EXIT
elif [ -f /etc/orcha/secrets.env ]; then
  set -a
  # shellcheck disable=SC1091
  source /etc/orcha/secrets.env
  set +a
fi

export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"

exec /opt/orcha/.venv311/bin/python \
  -m uvicorn workflow.direct_llm.main:app \
  --host 0.0.0.0 --port 7998 \
  --log-level info \
  --no-access-log