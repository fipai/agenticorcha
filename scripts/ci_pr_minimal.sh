#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

run_step() {
  local name="$1"
  shift
  echo "[ci-pr-minimal] START ${name}"
  "$@"
  echo "[ci-pr-minimal] PASS  ${name}"
}

run_step "lint" make lint
run_step "contract-lint" make contract-lint
run_step "middleware-dependency-audit" make middleware-dependency-audit
run_step "gateway-tests" make test-gateway
run_step "runtime-compile" make test-platform-runtime
run_step "control-compile" ./.venv/bin/python -m compileall -q services/platform-control/app
run_step "control-tests" make test-platform-control
run_step "runtime-tests" make test-runtime
run_step "e2e-tests" make test-e2e
run_step "script-tests" make test-scripts

echo "[ci-pr-minimal] ALL CHECKS PASSED"
