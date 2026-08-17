#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TASK_DIR="$ROOT/ops/agent-workflow/tasks"
STATE_FILE="$ROOT/ops/agent-workflow/state/project_state.yaml"

mkdir -p "$TASK_DIR"

# If task files already exist, do not overwrite.
if ls "$TASK_DIR"/TASK-*.yaml >/dev/null 2>&1; then
  echo "[init] tasks already exist in $TASK_DIR"
  exit 0
fi

mapfile -t changed_files < <(
  cd "$ROOT"
  {
    git diff --name-only
    git diff --name-only --cached
    git ls-files --others --exclude-standard
  } | awk 'NF' | sort -u
)

if [[ ${#changed_files[@]} -eq 0 ]]; then
  echo "[init] no local changes detected; creating baseline hardening task"
  cat > "$TASK_DIR/TASK-001.yaml" <<'YAML'
id: TASK-001
title: Baseline health check for existing project
owner_agent: codex
status: todo
priority: P1
dependencies: []
inputs:
  - README.md
outputs:
  - docs/step6-continuous-agent-workflow.md
dod:
  - Verify local build/test commands still work
  - Produce one small safe improvement PR
acceptance_checks:
  - test -f README.md
retry_policy:
  max_retries: 2
  backoff_seconds: 30
run_attempts: 0
last_error: ""
YAML
else
  echo "[init] detected ${#changed_files[@]} changed/untracked files"
  {
    echo "id: TASK-001"
    echo "title: Stabilize current in-progress changes"
    echo "owner_agent: codex"
    echo "status: todo"
    echo "priority: P0"
    echo "dependencies: []"
    echo "inputs:"
    for f in "${changed_files[@]}"; do
      echo "  - $f"
    done
    echo "outputs:"
    for f in "${changed_files[@]}"; do
      echo "  - $f"
    done
    echo "dod:"
    echo "  - Preserve existing behavior unless explicitly changed"
    echo "  - Ensure modified modules pass focused tests"
    echo "  - Commit-ready diff with clear summary"
    echo "acceptance_checks:"
    echo "  - test -f README.md"
    echo "retry_policy:"
    echo "  max_retries: 2"
    echo "  backoff_seconds: 30"
    echo "run_attempts: 0"
    echo "last_error: \"\""
  } > "$TASK_DIR/TASK-001.yaml"
fi

# Update simple metrics.
total=$(ls "$TASK_DIR"/TASK-*.yaml 2>/dev/null | wc -l | tr -d ' ')
sed -i.bak -E "s|^  tasks_total:.*$|  tasks_total: ${total}|" "$STATE_FILE" && rm -f "$STATE_FILE.bak"

cat <<EOF
[init] done
[init] task file: $TASK_DIR/TASK-001.yaml
EOF
