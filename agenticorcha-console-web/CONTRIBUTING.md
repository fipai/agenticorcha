# Contributing to agenticorcha-console-web

## CI Checks

Every push to `main` / `develop` and every PR that touches `agenticorcha-console-web/**` or `scripts/**` runs four gates via `.github/workflows/agenticorcha-console-ci.yml`:

1. **Gradle build + tests** — `./gradlew :agenticorcha-console-web:build` against Testcontainers Postgres + WireMock `fip` mock.
2. **OpenAPI generation** — `./gradlew :agenticorcha-console-web:openapi3` produces `agenticorcha-console-web/build/openapi.json`.
3. **Contract gate** — `node scripts/check-api-contract-gate.mjs` confirms the artifact has `openapi`, `info.title`, `paths`. `node scripts/oasdiff-gate.mjs` runs `oasdiff diffbreaking` against `contracts/openapi-baseline.json`; any breaking change fails the build.
4. **Frontend type regen + typecheck** — `scripts/gen-api-types.sh` runs `openapi-typescript` against the freshly produced `openapi.json`, emitting `nxin-manage-back-ui-develop/src/api/types/index.d.ts`, then `tsc --noEmit` must pass.

## Adding a new endpoint

1. Edit the relevant `@RestController` under `agenticorcha-console-web/src/main/java/**`.
2. Annotate with `@Operation`, define request/response DTOs, register in `ErrorResponse` / `ErrorCode` as needed.
3. Add or update a Testcontainers integration test.
4. Push the branch — CI will run `oasdiff` against `contracts/openapi-baseline.json` automatically. Reviewers must confirm the diff is **non-breaking** before merge.
5. If you genuinely need a breaking change, call it out in the PR description and regenerate `contracts/openapi-baseline.json` as a separate, intentional commit.