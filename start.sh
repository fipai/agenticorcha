#!/bin/bash
#
# AISI Agent Framework — 启动脚本
# 需要先激活 Python 3.11 虚拟环境
#

set -e

# ── 前置检查 ──────────────────────────────────────────────────────────────────
if [ ! -d ".venv311" ]; then
    echo "错误: 未找到 .venv311 虚拟环境"
    exit 1
fi

# ── 环境准备 ──────────────────────────────────────────────────────────────────
source .venv311/bin/activate

# PYTHONPATH：包含所有业务模块（agent: 已移除，flat imports 已改为 from agent.xxx）
export PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db"

# ── 运行时 URL 配置（供 unified_gateway HTTP 路由使用）────────────────────────
# single_agent = agent_gateway (端口 8081；8080 被本机 Java metrics 服务占用)
export SINGLE_AGENT_URL="http://localhost:8081"
# direct_llm = 流式 LLM 路由器（端口 7998）
export DIRECTLLM_URL="http://localhost:7998"

# ── 跨服务内部鉴权（AgenticOrchaConsole → Unified → Agent Gateway）────────────
# Unified :9998 用 X-Internal-Token 校验所有写接口 + admin 代理（_require_internal）
export AGENTICORCHA_FIP_API_TOKEN="${AGENTICORCHA_FIP_API_TOKEN:-dev-internal-123}"
# Agent Gateway :8081 的 admin 端点（drain/reload-config）走 Bearer 头
export AGENTICORCHA_INTERNAL_ADMIN_TOKEN="${AGENTICORCHA_INTERNAL_ADMIN_TOKEN:-dev-internal-123}"
# Unified 代理 admin 请求的目标 URL（compose 链路用 http://agent:8081）
export AGENTICORCHA_AGENT_BASE_URL="${AGENTICORCHA_AGENT_BASE_URL:-$SINGLE_AGENT_URL}"

# ── 读接口鉴权（前端 SPA 在 dev 直连，统一鉴权关闭；生产必须翻 true）────────
# dev 模式：默认 false，前端 SPA 直接匿名访问读接口（开发体验）
# 生产部署：必须 export AUTH_REQUIRED=true，统一 _AuthMiddleware 会校验
#           Authorization Bearer JWT 或 X-Internal-Token，否则 401
export AUTH_REQUIRED="${AUTH_REQUIRED:-false}"

# ── single agent 主链路 / 本地 no-sandbox 模式 ──────────────────────────────────
# 所有对话强制路由到 single agent（single_agent），DirectLLM 保留为 fallback
export UNIFIED_FORCE_ROUTE="single_agent"
# agent 网关端口
export GATEWAY_PORT=8081
# dev：用本地 mock execd（agent/local_execd.py，宿主 subprocess）代替真实沙箱
export SANDBOX_MODE=local
export SANDBOX_ENABLE_PROOT=0
export SANDBOX_BASE_URL="http://localhost:44772"
export SANDBOX_ACCESS_TOKEN=dev
export SANDBOX_EXECUTE_MANAGED=0
# ── 模型配置: 全部从 env 读, 不在本脚本写死 endpoint / model name ──────────────
# 启动前手动 export, 例如:
#   export LOCAL_MODEL_BASE_URL="<endpoint>"
#   export LOCAL_MODEL_NAME="<model>"
#   export LOCAL_MODEL_API_KEY="<key>"
# 不在 .env.dev / .env / start.sh 留任何 fingerprint (审计 agent 会抓 + 暴露供应商).
# 缺省留空, 服务会起但 LLM 调用 401 (单测场景可接受).
: "${LOCAL_MODEL_BASE_URL:=}"
: "${LOCAL_MODEL_NAME:=}"
: "${LOCAL_MODEL_API_KEY:=}"
export LOCAL_MODEL_BASE_URL LOCAL_MODEL_NAME LOCAL_MODEL_API_KEY

# ── 运行时模式 ────────────────────────────────────────────────────────────────
RUNTIME_ENV="${1:-dev}"
echo "启动模式: $RUNTIME_ENV"

# ── 启动服务 ──────────────────────────────────────────────────────────────────
log_dir="./logs"
mkdir -p "$log_dir"

echo "启动本地 mock execd (:44772, dev no-sandbox)..."
nohup uvicorn agent.local_execd:app \
    --host 0.0.0.0 --port 44772 \
    --log-level info \
    > "$log_dir/local_execd.log" 2>&1 &
EXECD_PID=$!
echo "EXECD_PID=$EXECD_PID"

echo "启动 Unified Gateway (:9998)..."
nohup uvicorn gateway.unified_main:app \
    --host 0.0.0.0 --port 9998 \
    --log-level info \
    > "$log_dir/unified_gateway.log" 2>&1 &
UNIFIED_PID=$!
echo "UNIFIED_PID=$UNIFIED_PID"

echo "启动 Agent Gateway (:8081)..."
nohup uvicorn agent.agent_gateway:app \
    --host 0.0.0.0 --port 8081 \
    --log-level info \
    > "$log_dir/agent_gateway.log" 2>&1 &
AGENT_PID=$!
echo "AGENT_PID=$AGENT_PID"

echo "启动 DirectLLM (:7998)..."
nohup uvicorn workflow.direct_llm.main:app \
    --host 0.0.0.0 --port 7998 \
    --log-level info \
    > "$log_dir/directllm.log" 2>&1 &
DIRECTLLM_PID=$!
echo "DIRECTLLM_PID=$DIRECTLLM_PID"

echo ""
echo "=== 进程状态 ==="
echo "Local mock execd: http://localhost:44772 (PID=$EXECD_PID)"
echo "Unified Gateway:  http://localhost:9998 (PID=$UNIFIED_PID)"
echo "Agent Gateway:    http://localhost:8081 (PID=$AGENT_PID)"
echo "DirectLLM:        http://localhost:7998 (PID=$DIRECTLLM_PID)"
echo ""
echo "日志目录: $log_dir/"
echo ""
echo "按 Ctrl+C 停止所有服务"
echo ""

# ── 等待并trap清理 ────────────────────────────────────────────────────────────
cleanup() {
    echo ""
    echo "停止所有服务..."
    kill $EXECD_PID $UNIFIED_PID $AGENT_PID $DIRECTLLM_PID 2>/dev/null || true
    echo "已停止"
}
trap cleanup INT TERM

# 保持脚本运行
wait
