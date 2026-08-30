#!/usr/bin/env node
// Phase 1 contract gate: verify OpenAPI artifact exists and has required top-level fields.
// Spec: AGENTICORCHA-CONSOLE-PHASE1-PLAN.md §8.1
// Exit 0 on success, exit 1 on failure. Tolerates "build not yet run" gracefully.

import { readFileSync, existsSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const PROJECT_ROOT = resolve(__dirname, '..');
const OPENAPI_PATH = resolve(
  PROJECT_ROOT,
  'agenticorcha-console-web/build/openapi.json'
);

const REQUIRED_TOP_LEVEL_FIELDS = ['openapi', 'info', 'paths'];

function fail(message, detail) {
  console.error(`[check-api-contract-gate] FAIL: ${message}`);
  if (detail) console.error(detail);
  process.exit(1);
}

function ok(message) {
  console.log(`[check-api-contract-gate] OK: ${message}`);
}

if (!existsSync(OPENAPI_PATH)) {
  console.log(
    '[check-api-contract-gate] OpenAPI not generated yet — ' +
      "run `./gradlew :agenticorcha-console-web:openapi3` first"
  );
  process.exit(0);
}

let spec;
try {
  const raw = readFileSync(OPENAPI_PATH, 'utf8');
  spec = JSON.parse(raw);
} catch (err) {
  fail(
    `OpenAPI artifact is not valid JSON: ${OPENAPI_PATH}`,
    err instanceof Error ? err.message : String(err)
  );
}

const missing = REQUIRED_TOP_LEVEL_FIELDS.filter(
  (field) => !(field in spec)
);
if (missing.length > 0) {
  fail(
    `OpenAPI spec missing required top-level fields: ${missing.join(', ')}`,
    `Required: ${REQUIRED_TOP_LEVEL_FIELDS.join(', ')}`
  );
}

if (
  typeof spec.info === 'object' &&
  spec.info !== null &&
  typeof spec.info.title !== 'string'
) {
  fail('OpenAPI info.title must be a string', JSON.stringify(spec.info));
}

ok(
  `OpenAPI spec valid — fields present: ${REQUIRED_TOP_LEVEL_FIELDS.join(', ')}`
);
ok(`  - openapi: ${spec.openapi}`);
ok(`  - info.title: ${spec.info.title}`);
ok(`  - paths: ${Object.keys(spec.paths ?? {}).length} entries`);
process.exit(0);