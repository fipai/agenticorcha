#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-$ROOT/deploy/docker-compose.dev.yml}"

cd "$ROOT"

echo "[rollback] compose file: $COMPOSE_FILE"

if docker compose -f "$COMPOSE_FILE" config --services | rg -qx "middleware"; then
  echo "[rollback] bringing middleware service up"
  docker compose -f "$COMPOSE_FILE" up -d middleware
else
  echo "[rollback] middleware service not defined in compose; cannot auto-rollback"
  echo "[rollback] restore middleware service definition first, then rerun this script"
  exit 2
fi

echo "[rollback] restarting gateway and runtime"
docker compose -f "$COMPOSE_FILE" restart gateway platform-runtime

echo "[rollback] optional verification with middleware tests"
RUN_MIDDLEWARE_TESTS=true bash scripts/ci_pr_minimal.sh

echo "[rollback] done"
