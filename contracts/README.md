# OpenAPI Baseline Contracts

This directory stores frozen snapshots of the `agenticorcha-console-web` OpenAPI specification used as the **breaking-change baseline** for the CI contract gate (`scripts/oasdiff-gate.mjs`). On the very first CI build, the freshly generated `agenticorcha-console-web/build/openapi.json` is copied here as `openapi-baseline.json`. Subsequent builds are compared against it via `oasdiff diffbreaking`; any breaking delta (removed/renamed operation, changed path, narrowed response, tightened request schema, etc.) fails the CI job. Regenerate the baseline only after a deliberate, reviewed breaking change is merged — do not regenerate casually, as it erases the audit signal.

## Layout

- `openapi-baseline.json` — frozen snapshot, regenerated only after a deliberate breaking change.
- `README.md` — this file.

## Related

- `scripts/check-api-contract-gate.mjs` — structural sanity check on the generated OpenAPI.
- `scripts/oasdiff-gate.mjs` — diff against the baseline.
- `scripts/gen-api-types.sh` — emits `src/api/types/index.d.ts` for the frontend.