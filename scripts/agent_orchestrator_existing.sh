#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TASK_DIR="$ROOT/ops/agent-workflow/tasks"
STATE_FILE="$ROOT/ops/agent-workflow/state/project_state.yaml"
MODE="once"
DRY_RUN="${DRY_RUN:-0}"
SLEEP_SECONDS="${SLEEP_SECONDS:-5}"

ORCH_AGENT_CMD_CODEX="${ORCH_AGENT_CMD_CODEX:-}"
ORCH_AGENT_CMD_CLAUDE="${ORCH_AGENT_CMD_CLAUDE:-}"
ORCH_AGENT_CMD_HERMES="${ORCH_AGENT_CMD_HERMES:-}"

usage() {
  cat <<EOF
Usage:
  bash scripts/agent_orchestrator_existing.sh [--once|--loop] [--dry-run]
EOF
}

log() { printf '[agent-orch] %s\n' "$*"; }

for arg in "$@"; do
  case "$arg" in
    --once) MODE="once" ;;
    --loop) MODE="loop" ;;
    --dry-run) DRY_RUN="1" ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown arg: $arg" >&2; usage; exit 2 ;;
  esac
done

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
  f=$(rg -l -F "id: ${dep}" "$TASK_DIR"/*.yaml | head -n1 || true)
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

priority_rank(){ case "$1" in P0) echo 0;; P1) echo 1;; P2) echo 2;; P3) echo 3;; *) echo 9;; esac; }

is_runnable_status(){
  case "$1" in
    todo|pending) return 0 ;;
    *) return 1 ;;
  esac
}

next_task(){
  local best="" best_r=99 f s p r
  for f in "$TASK_DIR"/TASK-*.yaml; do
    [[ -f "$f" ]] || continue
    s=$(yaml_get_scalar status "$f" | awk '{print $1}')
    is_runnable_status "$s" || continue
    task_ready "$f" || continue
    p=$(yaml_get_scalar priority "$f" | awk '{print $1}')
    r=$(priority_rank "$p")
    if (( r < best_r )); then best_r=$r; best="$f"; fi
  done
  echo "$best"
}

resolve_agent_cmd(){
  case "$1" in
    codex) echo "$ORCH_AGENT_CMD_CODEX" ;;
    claude|claude-code) echo "$ORCH_AGENT_CMD_CLAUDE" ;;
    hermes|hermes-agent) echo "$ORCH_AGENT_CMD_HERMES" ;;
    *) echo "" ;;
  esac
}

render(){
  local t="$1" file="$2" id="$3" title="$4"
  t="${t//\{task_file\}/$file}"
  t="${t//\{task_id\}/$id}"
  t="${t//\{task_title\}/$title}"
  echo "$t"
}

run_checks(){
  local f="$1" cmd
  while IFS= read -r cmd; do
    [[ -z "$cmd" ]] && continue
    log "check: $cmd"
    [[ "$DRY_RUN" == "1" ]] && continue
    (cd "$ROOT" && bash -lc "$cmd") || return 1
  done < <(yaml_get_block_list acceptance_checks "$f")
  return 0
}

update_metrics(){
  local total done blocked
  total=$(ls "$TASK_DIR"/TASK-*.yaml 2>/dev/null | wc -l | tr -d ' ')
  done=$(rg -l '^status:\s*done$' "$TASK_DIR"/TASK-*.yaml 2>/dev/null | wc -l | tr -d ' ')
  blocked=$(rg -l '^status:\s*blocked$' "$TASK_DIR"/TASK-*.yaml 2>/dev/null | wc -l | tr -d ' ')
  sed -i.bak -E "s|^  tasks_total:.*$|  tasks_total: ${total}|" "$STATE_FILE"
  sed -i.bak -E "s|^  tasks_done:.*$|  tasks_done: ${done}|" "$STATE_FILE"
  sed -i.bak -E "s|^  tasks_blocked:.*$|  tasks_blocked: ${blocked}|" "$STATE_FILE"
  rm -f "$STATE_FILE.bak"
}

process_one(){
  local f id title agent attempts maxr cmd_template cmd
  f=$(next_task)
  if [[ -z "$f" ]]; then log "no runnable todo task"; update_metrics; return 1; fi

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
      log "dry-run: missing command for agent=$agent"
      return 1
    fi
    cmd=$(render "$cmd_template" "$f" "$id" "$title")
    log "dry-run dispatch: $cmd"
    while IFS= read -r c; do
      [[ -z "$c" ]] && continue
      log "dry-run check: $c"
    done < <(yaml_get_block_list acceptance_checks "$f")
    return 0
  fi

  yaml_set_scalar status in_progress "$f"
  cmd_template=$(resolve_agent_cmd "$agent")
  if [[ -z "$cmd_template" ]]; then
    yaml_set_scalar status blocked "$f"
    yaml_set_scalar last_error missing_agent_command "$f"
    update_metrics
    return 1
  fi

  cmd=$(render "$cmd_template" "$f" "$id" "$title")
  log "dispatch: $cmd"

  if [[ "$DRY_RUN" != "1" ]]; then
    if ! (cd "$ROOT" && bash -lc "$cmd"); then
      attempts=$((attempts+1))
      yaml_set_scalar run_attempts "$attempts" "$f"
      yaml_set_scalar last_error agent_command_failed "$f"
      if (( attempts > maxr )); then yaml_set_scalar status blocked "$f"; else yaml_set_scalar status todo "$f"; fi
      update_metrics
      return 1
    fi
  fi

  if ! run_checks "$f"; then
    attempts=$((attempts+1))
    yaml_set_scalar run_attempts "$attempts" "$f"
    yaml_set_scalar last_error acceptance_check_failed "$f"
    if (( attempts > maxr )); then yaml_set_scalar status blocked "$f"; else yaml_set_scalar status todo "$f"; fi
    update_metrics
    return 1
  fi

  yaml_set_scalar status done "$f"
  yaml_set_scalar last_error "" "$f"
  update_metrics
  return 0
}

log "root=$ROOT"
[[ -f "$STATE_FILE" ]] || { echo "missing state file: $STATE_FILE" >&2; exit 2; }
[[ -d "$TASK_DIR" ]] || { echo "missing task dir: $TASK_DIR" >&2; exit 2; }

if [[ "$MODE" == "once" ]]; then
  process_one || true
  exit 0
fi

while true; do
  process_one || true
  if rg -q '^status:\s*todo$' "$TASK_DIR"/TASK-*.yaml 2>/dev/null; then
    sleep "$SLEEP_SECONDS"
    continue
  fi
  log "no pending todo tasks; stop"
  break
done
