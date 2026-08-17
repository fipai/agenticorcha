#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

: "${TENANT_ID:?TENANT_ID is required}"
: "${AUTH_TOKEN:?AUTH_TOKEN is required}"

BASE_URL="${BASE_URL:-http://localhost:8000/api/v1}"
REPORTS_DIR="${REPORTS_DIR:-reports}"
APPROVER="${APPROVER:-$(whoami)}"
CONSOLE_PASS="${CONSOLE_PASS:-true}"
LINEAGE_PASS="${LINEAGE_PASS:-true}"
CANARY_PASS="${CANARY_PASS:-true}"
ROLLBACK_PASS="${ROLLBACK_PASS:-true}"
LOAD_ITERATIONS="${LOAD_ITERATIONS:-120}"
MAX_ERROR_RATE_PCT="${MAX_ERROR_RATE_PCT:-1.0}"
MAX_P95_LATENCY_MS="${MAX_P95_LATENCY_MS:-800}"
STABILITY_IN_STAGING="${STABILITY_IN_STAGING:-docs/stability-watch-daily-template.json}"
STABILITY_IN_PROD="${STABILITY_IN_PROD:-docs/stability-watch-daily-template.json}"
FROM_TIME="${FROM_TIME:-}"
TO_TIME="${TO_TIME:-}"

run_env() {
  local env="$1"
  local stability_in="$2"

  echo "[finalize] env=${env}: audit-reconcile"
  make audit-reconcile TENANT_ID="$TENANT_ID" BASE_URL="$BASE_URL" AUTH_TOKEN="$AUTH_TOKEN" FROM_TIME="$FROM_TIME" TO_TIME="$TO_TIME" OUT="$REPORTS_DIR/audit_reconcile_${env}.json"

  echo "[finalize] env=${env}: nfr-drill"
  make nfr-drill TENANT_ID="$TENANT_ID" BASE_URL="$BASE_URL" AUTH_TOKEN="$AUTH_TOKEN" LOAD_ITERATIONS="$LOAD_ITERATIONS" MAX_ERROR_RATE_PCT="$MAX_ERROR_RATE_PCT" MAX_P95_LATENCY_MS="$MAX_P95_LATENCY_MS" OUT_JSON="$REPORTS_DIR/nfr_drill_${env}.json" OUT_MD="$REPORTS_DIR/nfr_drill_${env}.md"

  echo "[finalize] env=${env}: stability-watch"
  make stability-watch IN="$stability_in" MIN_DAYS=7 OUT_JSON="$REPORTS_DIR/stability_watch_${env}.json" OUT_MD="$REPORTS_DIR/stability_watch_${env}.md"

  echo "[finalize] env=${env}: signoff"
  make decommission-signoff \
    STABILITY_REPORT="$REPORTS_DIR/stability_watch_${env}.json" \
    AUDIT_REPORT="$REPORTS_DIR/audit_reconcile_${env}.json" \
    NFR_REPORT="$REPORTS_DIR/nfr_drill_${env}.json" \
    CONSOLE_PASS="$CONSOLE_PASS" \
    LINEAGE_PASS="$LINEAGE_PASS" \
    CANARY_PASS="$CANARY_PASS" \
    ROLLBACK_PASS="$ROLLBACK_PASS" \
    APPROVER="$APPROVER" \
    OUT_JSON="$REPORTS_DIR/decommission_signoff_${env}.json" \
    OUT_MD="$REPORTS_DIR/decommission_signoff_${env}.md"

  echo "[finalize] env=${env}: evidence"
  make decommission-evidence ENV="$env" REPORTS_DIR="$REPORTS_DIR" OUT="$REPORTS_DIR/decommission_evidence_${env}.json"

  echo "[finalize] env=${env}: gate"
  make decommission-gate ENV="$env" REPORTS_DIR="$REPORTS_DIR" CONSOLE_PASS="$CONSOLE_PASS" LINEAGE_PASS="$LINEAGE_PASS" CANARY_PASS="$CANARY_PASS" ROLLBACK_PASS="$ROLLBACK_PASS" OUT="$REPORTS_DIR/decommission_gate_${env}.json"
}

run_env staging "$STABILITY_IN_STAGING"
run_env prod "$STABILITY_IN_PROD"

echo "[finalize] build overview"
make decommission-overview REPORTS_DIR="$REPORTS_DIR" OUT_JSON="$REPORTS_DIR/decommission_overview.json" OUT_MD="$REPORTS_DIR/decommission_overview.md"

echo "[finalize] complete"
