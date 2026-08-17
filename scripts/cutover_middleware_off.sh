#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-$ROOT/deploy/docker-compose.dev.yml}"

cd "$ROOT"

echo "[cutover] compose file: $COMPOSE_FILE"

if docker compose -f "$COMPOSE_FILE" config --services | rg -qx "middleware"; then
  echo "[cutover] stopping middleware service"
  docker compose -f "$COMPOSE_FILE" stop middleware || true
  docker compose -f "$COMPOSE_FILE" rm -f middleware || true
else
  echo "[cutover] middleware service not defined in compose; skip stop/rm"
fi

echo "[cutover] running minimal verification"
make ci-pr-minimal

echo "[cutover] done"
