#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

SRC_GATEWAY="${1:-/Users/wangsheng/fipai-gateway}"
SRC_CONSOLE="${2:-/Users/wangsheng/fipai-console}"
SRC_MIDDLEWARE="${3:-}"

DST_MIDDLEWARE="$ROOT/services/middleware"
DST_GATEWAY="$ROOT/services/gateway"
DST_CONSOLE="$ROOT/services/console"

copy_project() {
  local src="$1"
  local dst="$2"

  if [[ ! -d "$src" ]]; then
    echo "[ERROR] source not found: $src" >&2
    exit 1
  fi

  mkdir -p "$dst"

  rsync -a --delete \
    --exclude '.git' \
    --exclude '.DS_Store' \
    --exclude '__pycache__' \
    --exclude '*.pyc' \
    --exclude '.pytest_cache' \
    --exclude 'venv' \
    --exclude '.venv' \
    --exclude '.env' \
    --exclude '.env.bak' \
    --exclude 'node_modules' \
    --exclude 'dist' \
    --exclude 'build' \
    "$src/" "$dst/"
}

echo "[INFO] syncing gateway: $SRC_GATEWAY -> $DST_GATEWAY"
copy_project "$SRC_GATEWAY" "$DST_GATEWAY"

echo "[INFO] syncing console: $SRC_CONSOLE -> $DST_CONSOLE"
copy_project "$SRC_CONSOLE" "$DST_CONSOLE"

if [[ -n "$SRC_MIDDLEWARE" ]]; then
  echo "[WARN] legacy middleware sync requested: $SRC_MIDDLEWARE -> $DST_MIDDLEWARE"
  copy_project "$SRC_MIDDLEWARE" "$DST_MIDDLEWARE"
fi

echo "[DONE] bootstrap complete"
