#!/usr/bin/env node
// Phase 1 contract gate: detect breaking OpenAPI changes against baseline.
// Spec: AGENTICORCHA-CONSOLE-PHASE1-PLAN.md §8.1
// Uses oasdiff (https://github.com/oasdiff/oasdiff) binary.
// Behavior:
//   - First build (baseline missing): copies current to baseline, prints notice, exit 0.
//   - Subsequent builds: `oasdiff diffbreaking <baseline> <current>` — exit 0 clean, exit 1 breaking.

import {
  copyFileSync,
  existsSync,
  readFileSync,
  writeFileSync,
} from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const PROJECT_ROOT = resolve(__dirname, '..');
const CONTRACTS_DIR = resolve(PROJECT_ROOT, 'contracts');
const BASELINE_PATH = resolve(CONTRACTS_DIR, 'openapi-baseline.json');
const CURRENT_PATH = resolve(
  PROJECT_ROOT,
  'agenticorcha-console-web/build/openapi.json'
);

function logOk(msg) {
  console.log(`[oasdiff-gate] OK: ${msg}`);
}
function logInfo(msg) {
  console.log(`[oasdiff-gate] ${msg}`);
}
function fail(msg, detail) {
  console.error(`[oasdiff-gate] FAIL: ${msg}`);
  if (detail) console.error(detail);
  process.exit(1);
}

if (!existsSync(CURRENT_PATH)) {
  logInfo(
    'Current OpenAPI artifact not found — run `./gradlew :agenticorcha-console-web:openapi3` first'
  );
  process.exit(0);
}

if (!existsSync(BASELINE_PATH)) {
  logInfo('Baseline not found — first build, creating baseline.');
  try {
    copyFileSync(CURRENT_PATH, BASELINE_PATH);
  } catch (err) {
    fail(
      `Failed to create baseline at ${BASELINE_PATH}`,
      err instanceof Error ? err.message : String(err)
    );
  }
  logOk(`Baseline created at ${BASELINE_PATH}`);
  process.exit(0);
}

let oasdiff;
try {
  oasdiff = execFileSync('which', ['oasdiff'], { encoding: 'utf8' }).trim();
} catch {
  fail(
    'oasdiff binary not found on PATH',
    'Install via: curl -fsSL https://raw.githubusercontent.com/oasdiff/oasdiff/main/install.sh | sh'
  );
}
if (!oasdiff) fail('oasdiff binary not found on PATH');

let stdout = '';
let stderr = '';
let exitCode = 0;
try {
  stdout = execFileSync(
    'oasdiff',
    ['diffbreaking', BASELINE_PATH, CURRENT_PATH],
    { encoding: 'utf8' }
  );
} catch (err) {
  exitCode = typeof err.status === 'number' ? err.status : 1;
  stdout = err.stdout ? err.stdout.toString() : '';
  stderr = err.stderr ? err.stderr.toString() : '';
}

if (exitCode === 0) {
  if (stdout.trim().length > 0) {
    logInfo(stdout.trim());
  }
  logOk('No breaking OpenAPI changes detected.');
  process.exit(0);
}

if (exitCode === 1) {
  console.error('[oasdiff-gate] BREAKING CHANGES DETECTED:');
  if (stdout.trim()) console.error(stdout.trim());
  if (stderr.trim()) console.error(stderr.trim());
  console.error(
    '[oasdiff-gate] Review endpoint changes; if intentional, regenerate baseline manually.'
  );
  process.exit(1);
}

fail(`oasdiff exited with code ${exitCode}`, stderr || stdout);