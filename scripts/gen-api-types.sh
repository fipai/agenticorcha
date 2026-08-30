#!/usr/bin/env bash
# Phase 1 frontend type generation: regenerate openapi.json, then run openapi-typescript.
# Spec: AGENTICORCHA-CONSOLE-PHASE1-PLAN.md §8.1
# Run from chatbot-service-develop/. Assumes sibling directory ../nxin-manage-back-ui-develop.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
FRONTEND_DIR="${PROJECT_ROOT}/../nxin-manage-back-ui-develop"
TYPES_OUTPUT="${FRONTEND_DIR}/src/api/types/index.d.ts"

echo "[gen-api-types] Regenerating OpenAPI artifact via Gradle..."
(cd "${PROJECT_ROOT}" && ./gradlew :agenticorcha-console-web:openapi3)

OPENAPI_JSON="${PROJECT_ROOT}/agenticorcha-console-web/build/openapi.json"
if [[ ! -f "${OPENAPI_JSON}" ]]; then
  echo "[gen-api-types] FAIL: ${OPENAPI_JSON} not produced by openapi3 task" >&2
  exit 1
fi

echo "[gen-api-types] Generating TypeScript types via openapi-typescript..."
mkdir -p "$(dirname "${TYPES_OUTPUT}")"
npx --yes openapi-typescript "${OPENAPI_JSON}" --output "${TYPES_OUTPUT}"

echo "[gen-api-types] Types regenerated: ${TYPES_OUTPUT}"