#!/bin/bash
#
# launch-orcha.sh — 启动 orcha-gateway (:9998) 单进程前台模式
#
# systemd unit 调这个脚本;脚本负责:
#   1. cd 到 /opt/orcha (uvicorn 需要)
#   2. source /opt/orcha/runtime.env (兼容 export X=Y 和 X=Y 两种格式)
#   3. 设 PYTHONPATH (gateway imports 跨多个 dir)
#   4. exec uvicorn (exec 让 SIGTERM/SIGQUIT 直接传给 uvicorn, 优雅关停)
#
# 注意: 跟 dev 模式 start.sh 不同, 这里只起 1 个进程 (gateway);
#       agent_gateway:8081 在 ECS 上是另一个 docker / 进程, 不归这个 unit 管.

set -e

cd /opt/orcha

# ── runtime.env: 兼容两种格式 ─────────────────────────────────────────────────
# systemd EnvironmentFile 不识别 export 前缀, 所以 .env 是 X=Y 格式;
# 但 dev 环境 start.sh 用的是 export X=Y. 这里两种都识别.
if [ -f /opt/orcha/runtime.env ]; then
  set -a
  # shellcheck disable=SC1091
  source /opt/orcha/runtime.env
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