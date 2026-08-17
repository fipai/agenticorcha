#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TASK_DIR="$ROOT/ops/agent-workflow/tasks"
STATE_FILE="$ROOT/ops/agent-workflow/state/project_state.yaml"
LOCK_ROOT="$TASK_DIR/.locks"
QUARANTINE_DIR="$TASK_DIR/.quarantine"
MODE="once"
DRY_RUN="${DRY_RUN:-0}"
SLEEP_SECONDS="${SLEEP_SECONDS:-5}"

ORCH_AGENT_CMD_CODEX="${ORCH_AGENT_CMD_CODEX:-}"
ORCH_AGENT_CMD_CLAUDE="${ORCH_AGENT_CMD_CLAUDE:-}"
ORCH_AGENT_CMD_HERMES="${ORCH_AGENT_CMD_HERMES:-}"

PARALLEL_CODEX_WORKERS="${PARALLEL_CODEX_WORKERS:-1}"
PARALLEL_CLAUDE_WORKERS="${PARALLEL_CLAUDE_WORKERS:-1}"
PARALLEL_HERMES_WORKERS="${PARALLEL_HERMES_WORKERS:-1}"

usage() {
  cat <<USAGE
Usage:
  bash scripts/agent_orchestrator_parallel.sh [--once|--loop] [--dry-run]

Environment:
  ORCH_AGENT_CMD_CODEX     command template for codex tasks
  ORCH_AGENT_CMD_CLAUDE    command template for claude tasks
  ORCH_AGENT_CMD_HERMES    command template for hermes tasks
  PARALLEL_CODEX_WORKERS   codex worker count (default: 1)
  PARALLEL_CLAUDE_WORKERS  claude worker count (default: 1)
  PARALLEL_HERMES_WORKERS  hermes worker count (default: 1)
  SLEEP_SECONDS            loop sleep seconds (default: 5)
USAGE
}

log() { printf '[agent-orch-par] %s\n' "$*"; }

for arg in "$@"; do
  case "$arg" in
    --once) MODE="once" ;;
    --loop) MODE="loop" ;;
    --dry-run) DRY_RUN="1" ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown arg: $arg" >&2; usage; exit 2 ;;
  esac
done

mkdir -p "$LOCK_ROOT" "$QUARANTINE_DIR"

yaml_get_scalar() {
  local key="$1" file="$2"
  rg -N "^[[:space:]]*${key}:" "$file" | head -n1 | sed -E "s/^[[:space:]]*${key}:[[:space:]]*//"
}

yaml_get_inline_list() {
  local key="$1" file="$2" raw
  raw=$(yaml_get_scalar "$key" "$file" | tr -d '"')
  raw=$(echo "$raw" | sed -E 's/^[[:space:]]+|[[:space:]]+$//g')
  raw=$(echo "$raw" | sed -E 's/^\[[[:space:]]*//; s/[[:space:]]*\]$//')
  [[ -z "$raw" ]] && return 0
  echo "$raw" | tr ',' '\n' | sed -E 's/^[[:space:]]+|[[:space:]]+$//g' | sed '/^$/d'
}

yaml_get_block_list() {
  local key="$1" file="$2"
  awk -v key="$key" '
    $0 ~ "^[[:space:]]*" key ":" {in_list=1; next}
    in_list && $0 ~ /^[^[:space:]]/ {exit}
    in_list && $0 ~ /^[[:space:]]*-[[:space:]]+/ {
      sub(/^[[:space:]]*-[[:space:]]+/, "", $0)
      print
    }
  ' "$file"
}

yaml_set_scalar() {
  local key="$1" value="$2" file="$3"
  if rg -q "^[[:space:]]*${key}:" "$file"; then
    sed -i.bak -E "s|^[[:space:]]*${key}:.*$|${key}: ${value}|" "$file" && rm -f "$file.bak"
  else
    printf '%s: %s\n' "$key" "$value" >> "$file"
  fi
}

dep_done() {
  local dep="$1" f s
  f=$(rg -l -F "id: ${dep}" "$TASK_DIR"/TASK-*.yaml | head -n1 || true)
  [[ -n "$f" ]] || return 1
  s=$(yaml_get_scalar status "$f" | awk '{print $1}')
  [[ "$s" == "done" ]]
}

task_ready() {
  local f="$1" dep
  while IFS= read -r dep; do
    [[ -z "$dep" ]] && continue
    dep_done "$dep" || return 1
  done < <(yaml_get_inline_list dependencies "$f")
  return 0
}

priority_rank() {
  case "$1" in
    P0) echo 0 ;;
    P1) echo 1 ;;
    P2) echo 2 ;;
    P3) echo 3 ;;
    *) echo 9 ;;
  esac
}

is_runnable_status() {
  case "$1" in
    todo|pending) return 0 ;;
    *) return 1 ;;
  esac
}

resolve_agent_cmd() {
  case "$1" in
    codex) echo "$ORCH_AGENT_CMD_CODEX" ;;
    claude|claude-code) echo "$ORCH_AGENT_CMD_CLAUDE" ;;
    hermes|hermes-agent) echo "$ORCH_AGENT_CMD_HERMES" ;;
    *) echo "" ;;
  esac
}

render() {
  local t="$1" file="$2" id="$3" title="$4"
  t="${t//\{task_file\}/$file}"
  t="${t//\{task_id\}/$id}"
  t="${t//\{task_title\}/$title}"
  echo "$t"
}

run_checks() {
  local f="$1" cmd
  while IFS= read -r cmd; do
    [[ -z "$cmd" ]] && continue
    log "check: $cmd"
    [[ "$DRY_RUN" == "1" ]] && continue
    (cd "$ROOT" && bash -lc "$cmd") || return 1
  done < <(yaml_get_block_list acceptance_checks "$f")
  return 0
}

update_metrics() {
  local total done blocked
  total=$(ls "$TASK_DIR"/TASK-*.yaml 2>/dev/null | wc -l | tr -d ' ')
  done=$({ rg -l '^status:\s*done$' "$TASK_DIR"/TASK-*.yaml 2>/dev/null || true; } | wc -l | tr -d ' ')
  blocked=$({ rg -l '^status:\s*blocked$' "$TASK_DIR"/TASK-*.yaml 2>/dev/null || true; } | wc -l | tr -d ' ')
  sed -i.bak -E "s|^  tasks_total:.*$|  tasks_total: ${total}|" "$STATE_FILE"
  sed -i.bak -E "s|^  tasks_done:.*$|  tasks_done: ${done}|" "$STATE_FILE"
  sed -i.bak -E "s|^  tasks_blocked:.*$|  tasks_blocked: ${blocked}|" "$STATE_FILE"
  rm -f "$STATE_FILE.bak"
}

next_task_for_agent() {
  local agent="$1" best="" best_r=99 f s a p r
  for f in "$TASK_DIR"/TASK-*.yaml; do
    [[ -f "$f" ]] || continue
    s=$(yaml_get_scalar status "$f" | awk '{print $1}')
    is_runnable_status "$s" || continue
    a=$(yaml_get_scalar owner_agent "$f" | awk '{print $1}')
    [[ "$a" == "$agent" || ( "$agent" == "claude" && "$a" == "claude-code" ) || ( "$agent" == "hermes" && "$a" == "hermes-agent" ) ]] || continue
    task_ready "$f" || continue
    p=$(yaml_get_scalar priority "$f" | awk '{print $1}')
    r=$(priority_rank "$p")
    if (( r < best_r )); then
      best_r=$r
      best="$f"
    fi
  done
  echo "$best"
}

acquire_task_lock() {
  local task_id="$1"
  local lockdir="$LOCK_ROOT/${task_id}.lock"
  mkdir "$lockdir" 2>/dev/null
}

release_task_lock() {
  local task_id="$1"
  local lockdir="$LOCK_ROOT/${task_id}.lock"
  rmdir "$lockdir" 2>/dev/null || true
}

quarantine_task() {
  local task_file="$1" task_id="$2" reason="$3"
  local qf="$QUARANTINE_DIR/${task_id}.txt"
  {
    echo "task_id=${task_id}"
    echo "reason=${reason}"
    echo "ts=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "task_file=${task_file}"
  } > "$qf"
}

process_task_file() {
  local f="$1" worker="$2" id title agent attempts maxr cmd_template cmd

  id=$(yaml_get_scalar id "$f")
  title=$(yaml_get_scalar title "$f")
  agent=$(yaml_get_scalar owner_agent "$f" | awk '{print $1}')
  attempts=$(yaml_get_scalar run_attempts "$f" | awk '{print $1}')
  maxr=$(yaml_get_scalar max_retries "$f" | awk '{print $1}')
  [[ -n "$attempts" ]] || attempts=0
  [[ -n "$maxr" ]] || maxr=0

  if [[ "$DRY_RUN" == "1" ]]; then
    cmd_template=$(resolve_agent_cmd "$agent")
    if [[ -z "$cmd_template" ]]; then
      log "worker=$worker task=$id dry-run missing command for agent=$agent"
      return 1
    fi
    cmd=$(render "$cmd_template" "$f" "$id" "$title")
    log "worker=$worker dry-run dispatch: $cmd"
    while IFS= read -r c; do
      [[ -z "$c" ]] && continue
      log "worker=$worker dry-run check: $c"
    done < <(yaml_get_block_list acceptance_checks "$f")
    return 0
  fi

  yaml_set_scalar status in_progress "$f"

  cmd_template=$(resolve_agent_cmd "$agent")
  if [[ -z "$cmd_template" ]]; then
    yaml_set_scalar status blocked "$f"
    yaml_set_scalar last_error missing_agent_command "$f"
    quarantine_task "$f" "$id" "missing_agent_command"
    update_metrics
    return 1
  fi

  cmd=$(render "$cmd_template" "$f" "$id" "$title")
  log "worker=$worker dispatch task=$id agent=$agent"

  if ! (cd "$ROOT" && bash -lc "$cmd"); then
    attempts=$((attempts + 1))
    yaml_set_scalar run_attempts "$attempts" "$f"
    yaml_set_scalar last_error agent_command_failed "$f"
    if (( attempts > maxr )); then
      yaml_set_scalar status blocked "$f"
      quarantine_task "$f" "$id" "agent_command_failed"
    else
      yaml_set_scalar status todo "$f"
    fi
    update_metrics
    return 1
  fi

  if ! run_checks "$f"; then
    attempts=$((attempts + 1))
    yaml_set_scalar run_attempts "$attempts" "$f"
    yaml_set_scalar last_error acceptance_check_failed "$f"
    if (( attempts > maxr )); then
      yaml_set_scalar status blocked "$f"
      quarantine_task "$f" "$id" "acceptance_check_failed"
    else
      yaml_set_scalar status todo "$f"
    fi
    update_metrics
    return 1
  fi

  yaml_set_scalar status done "$f"
  yaml_set_scalar last_error "" "$f"
  update_metrics
  return 0
}

run_one_for_agent() {
  local agent="$1" worker="$2" f id

  f=$(next_task_for_agent "$agent")
  [[ -n "$f" ]] || return 1

  id=$(yaml_get_scalar id "$f")
  if ! acquire_task_lock "$id"; then
    return 1
  fi

  # lock is now exclusive for this task id
  {
    process_task_file "$f" "$worker"
  }
  local rc=$?
  release_task_lock "$id"
  return $rc
}

has_pending_for_agent() {
  local agent="$1" f s a
  for f in "$TASK_DIR"/TASK-*.yaml; do
    [[ -f "$f" ]] || continue
    s=$(yaml_get_scalar status "$f" | awk '{print $1}')
    is_runnable_status "$s" || continue
    a=$(yaml_get_scalar owner_agent "$f" | awk '{print $1}')
    [[ "$a" == "$agent" || ( "$agent" == "claude" && "$a" == "claude-code" ) || ( "$agent" == "hermes" && "$a" == "hermes-agent" ) ]] || continue
    echo "yes"
    return 0
  done
  return 1
}

worker_loop() {
  local agent="$1" worker="$2"
  log "worker=$worker agent=$agent started"

  if [[ "$MODE" == "once" ]]; then
    run_one_for_agent "$agent" "$worker" || true
    log "worker=$worker agent=$agent finished once"
    return 0
  fi

  while true; do
    if run_one_for_agent "$agent" "$worker"; then
      continue
    fi

    if has_pending_for_agent "$agent" >/dev/null 2>&1; then
      sleep "$SLEEP_SECONDS"
      continue
    fi

    log "worker=$worker agent=$agent no pending tasks; stop"
    break
  done
}

start_workers_for_agent() {
  local agent="$1" count="$2" i
  [[ "$count" =~ ^[0-9]+$ ]] || { echo "invalid worker count for $agent: $count" >&2; exit 2; }
  for (( i=1; i<=count; i++ )); do
    worker_loop "$agent" "${agent}-${i}" &
  done
}

log "root=$ROOT mode=$MODE dry_run=$DRY_RUN"
[[ -f "$STATE_FILE" ]] || { echo "missing state file: $STATE_FILE" >&2; exit 2; }
[[ -d "$TASK_DIR" ]] || { echo "missing task dir: $TASK_DIR" >&2; exit 2; }

if [[ "$DRY_RUN" == "1" ]]; then
  log "dry-run mode enabled"
fi

start_workers_for_agent "codex" "$PARALLEL_CODEX_WORKERS"
start_workers_for_agent "claude" "$PARALLEL_CLAUDE_WORKERS"
start_workers_for_agent "hermes" "$PARALLEL_HERMES_WORKERS"

wait
update_metrics
log "all workers completed"
