#!/bin/bash
#
# launch-direct-llm.sh — 启动 orcha-direct-llm (:7998) 单进程前台模式
#
# DirectLLM 是 LLM 流式 SSE 路由器 (绕过 sandbox, 直连模型 API).
# systemd unit orcha-direct-llm.service 调这个脚本.
#
# 跟 launch-orcha.sh 共用大部分逻辑, 只差模块名和端口.

set -e

cd /opt/orcha

if [ -f /opt/orcha/runtime.env ]; then
  set -a
  # shellcheck disable=SC1091
  source /opt/orcha/runtime.env
  set +a
fi

export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"

exec /opt/orcha/.venv311/bin/python \
  -m uvicorn workflow.direct_llm.main:app \
  --host 0.0.0.0 --port 7998 \
  --log-level info \
  --no-access-log