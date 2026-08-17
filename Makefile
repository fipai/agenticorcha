.PHONY: bootstrap up down logs ps lint lint-gateway lint-platform-control lint-platform-runtime test-gateway test-platform-runtime test-platform-control test-runtime test-e2e test-scripts contract-lint contract-diff env-contract-check preflight-security-check ci-security-baseline-setup ci-security-baseline ci-pr-minimal audit-reconcile nfr-drill stability-watch middleware-routes-archive middleware-dependency-audit cutover-middleware-off rollback-middleware-on finalize-middleware-decommission decommission-signoff decommission-evidence decommission-gate decommission-overview runtime-init-pg runtime-pg-check runtime-run-pg

PYTHON ?= ../../.venv/bin/python
CI_PYTHON ?= python3
CI_VENV ?= gateway/.venv
CI_VENV_PY := $(CI_VENV)/bin/python
CI_VENV_PIP := $(CI_VENV)/bin/pip

bootstrap:
	bash scripts/bootstrap_from_existing.sh

up:
	docker compose -f deploy/docker-compose.dev.yml up --build -d

down:
	docker compose -f deploy/docker-compose.dev.yml down

logs:
	docker compose -f deploy/docker-compose.dev.yml logs -f --tail=200

ps:
	docker compose -f deploy/docker-compose.dev.yml ps

lint: lint-gateway lint-platform-control lint-platform-runtime

lint-gateway:
	cd services/gateway && $(PYTHON) -m ruff check gateway tests --select E9,F63,F7,F82

lint-platform-control:
	cd services/platform-control && ../../.venv/bin/python -m ruff check app --select E9,F63,F7,F82

lint-platform-runtime:
	cd services/platform-runtime && ../../.venv/bin/python -m ruff check app --select E9,F63,F7,F82

test-gateway:
	cd services/gateway && $(PYTHON) -m pytest -q

test-platform-runtime:
	cd services/platform-runtime && $(PYTHON) -m compileall -q app

test-platform-control:
	cd services/platform-control && ../../.venv/bin/python -m pytest -q tests

test-runtime:
	cd services/platform-runtime && ../../.venv/bin/python -m pytest -q tests

test-e2e:
	./.venv/bin/python -m pytest -q tests/e2e

test-scripts:
	./.venv/bin/python -m pytest -q tests/scripts

contract-lint:
	./.venv/bin/python scripts/contract_lint.py contracts/aocha-platform-openapi.yaml contracts/control-runtime-openapi.yaml

contract-diff:
	@if [ -z "$(BASE)" ] || [ -z "$(HEAD)" ]; then \
		echo "Usage: make contract-diff BASE=<base-spec> HEAD=<head-spec>"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/contract_diff.py --base "$(BASE)" --head "$(HEAD)"

env-contract-check:
	python3 scripts/validate_env_contract.py

preflight-security-check:
	python3 scripts/preflight_security_check.py --strict-prod

ci-security-baseline-setup:
	@if [ ! -x "$(CI_VENV_PY)" ]; then \
		$(CI_PYTHON) -m venv "$(CI_VENV)"; \
	fi
	@"$(CI_VENV_PIP)" install --upgrade pip
	@"$(CI_VENV_PIP)" install -r gateway/requirements.txt -r infrastructure/requirements.txt -r appbuilder/requirements.txt

ci-security-baseline: ci-security-baseline-setup
	"$(CI_VENV_PY)" scripts/validate_env_contract.py
	APP_ENV=production \
	CONTROL_API_TOKEN=ctrl-prod-token-1234567890 \
	INTERNAL_API_TOKEN=infra-internal-token-123456 \
	INFRA_INTERNAL_TOKEN=gateway-internal-token-123456 \
	JWT_SECRET=prod-jwt-secret-at-least-32-characters-long \
	"$(CI_VENV_PY)" scripts/preflight_security_check.py --strict-prod
	cd gateway && JWT_AUTH_MIDDLEWARE_ENABLED=false ./.venv/bin/pytest -q tests/test_env_contract_script.py tests/test_preflight_security_script.py tests/test_settings_security.py tests/test_product_proxy_config.py tests/test_interface_contract_review.py tests/test_auth_integration.py tests/test_platform_bff.py tests/test_smoke_contract.py
	cd infrastructure && ../gateway/.venv/bin/python -m pytest -q tests/test_infra_api.py tests/test_jwt_security.py
	cd appbuilder && ../gateway/.venv/bin/python -m pytest -q tests/test_runtime_module_config.py

ci-pr-minimal:
	bash scripts/ci_pr_minimal.sh

audit-reconcile:
	@if [ -z "$(TENANT_ID)" ]; then \
		echo "Usage: make audit-reconcile TENANT_ID=<tenant_id> [BASE_URL=http://localhost:8000/api/v1] [AUTH_TOKEN=<token>] [FROM_TIME=<iso>] [TO_TIME=<iso>] [OUT=reports/audit_reconcile.json]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/reconcile_audit_runtime.py \
		--base-url "$(or $(BASE_URL),http://localhost:8000/api/v1)" \
		--tenant-id "$(TENANT_ID)" \
		--auth-token "$(AUTH_TOKEN)" \
		--from-time "$(FROM_TIME)" \
		--to-time "$(TO_TIME)" \
		--output "$(or $(OUT),reports/audit_reconcile_$(TENANT_ID).json)"

nfr-drill:
	@if [ -z "$(TENANT_ID)" ]; then \
		echo "Usage: make nfr-drill TENANT_ID=<tenant_id> [BASE_URL=http://localhost:8000/api/v1] [AUTH_TOKEN=<token>] [LOAD_ITERATIONS=120] [MAX_ERROR_RATE_PCT=1.0] [MAX_P95_LATENCY_MS=800] [OUT_JSON=reports/nfr_drill.json] [OUT_MD=reports/nfr_drill.md]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/run_nfr_drills.py \
		--base-url "$(or $(BASE_URL),http://localhost:8000/api/v1)" \
		--tenant-id "$(TENANT_ID)" \
		--auth-token "$(AUTH_TOKEN)" \
		--load-iterations "$(or $(LOAD_ITERATIONS),120)" \
		--max-error-rate-pct "$(or $(MAX_ERROR_RATE_PCT),1.0)" \
		--max-p95-latency-ms "$(or $(MAX_P95_LATENCY_MS),800)" \
		--output-json "$(or $(OUT_JSON),reports/nfr_drill_$(TENANT_ID).json)" \
		--output-md "$(or $(OUT_MD),reports/nfr_drill_$(TENANT_ID).md)"

stability-watch:
	@if [ -z "$(IN)" ]; then \
		echo "Usage: make stability-watch IN=<daily_watch_json> [MIN_DAYS=7] [OUT_JSON=reports/stability_watch.json] [OUT_MD=reports/stability_watch.md]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/summarize_stability_watch.py \
		--input "$(IN)" \
		--min-days "$(or $(MIN_DAYS),7)" \
		--output-json "$(or $(OUT_JSON),reports/stability_watch.json)" \
		--output-md "$(or $(OUT_MD),reports/stability_watch.md)"

middleware-routes-archive:
	./.venv/bin/python scripts/archive_middleware_routes.py \
		--repo-root . \
		--output docs/archive/middleware-routes-archive.md

middleware-dependency-audit:
	./.venv/bin/python scripts/audit_middleware_dependencies.py \
		--output "$(or $(OUT),reports/middleware_dependency_audit.json)"

cutover-middleware-off:
	bash scripts/cutover_middleware_off.sh

rollback-middleware-on:
	bash scripts/rollback_middleware_on.sh

finalize-middleware-decommission:
	bash scripts/finalize_middleware_decommission.sh

decommission-signoff:
	./.venv/bin/python scripts/summarize_decommission_signoff.py \
		--stability-report "$(STABILITY_REPORT)" \
		--audit-report "$(AUDIT_REPORT)" \
		--nfr-report "$(NFR_REPORT)" \
		--console-pass "$(or $(CONSOLE_PASS),false)" \
		--lineage-pass "$(or $(LINEAGE_PASS),false)" \
		--canary-pass "$(or $(CANARY_PASS),false)" \
		--rollback-pass "$(or $(ROLLBACK_PASS),false)" \
		--approver "$(APPROVER)" \
		--output-json "$(or $(OUT_JSON),reports/decommission_signoff.json)" \
		--output-md "$(or $(OUT_MD),reports/decommission_signoff.md)"

decommission-evidence:
	@if [ -z "$(ENV)" ]; then \
		echo "Usage: make decommission-evidence ENV=<staging|prod> [REPORTS_DIR=reports] [OUT=reports/decommission_evidence_<env>.json]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/check_decommission_evidence.py \
		--reports-dir "$(or $(REPORTS_DIR),reports)" \
		--env "$(ENV)" \
		--output "$(or $(OUT),reports/decommission_evidence_$(ENV).json)"

decommission-gate:
	@if [ -z "$(ENV)" ]; then \
		echo "Usage: make decommission-gate ENV=<staging|prod> [REPORTS_DIR=reports] [CONSOLE_PASS=false] [LINEAGE_PASS=false] [CANARY_PASS=false] [ROLLBACK_PASS=false] [OUT=reports/decommission_gate_<env>.json]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/run_decommission_gate.py \
		--reports-dir "$(or $(REPORTS_DIR),reports)" \
		--env "$(ENV)" \
		--console-pass "$(or $(CONSOLE_PASS),false)" \
		--lineage-pass "$(or $(LINEAGE_PASS),false)" \
		--canary-pass "$(or $(CANARY_PASS),false)" \
		--rollback-pass "$(or $(ROLLBACK_PASS),false)" \
		--output "$(or $(OUT),reports/decommission_gate_$(ENV).json)"

decommission-overview:
	./.venv/bin/python scripts/summarize_decommission_overview.py \
		--reports-dir "$(or $(REPORTS_DIR),reports)" \
		--output-json "$(or $(OUT_JSON),reports/decommission_overview.json)" \
		--output-md "$(or $(OUT_MD),reports/decommission_overview.md)"

runtime-init-pg:
	@if [ -z "$(PG_HOST)" ] || [ -z "$(PG_USER)" ] || [ -z "$(PG_PASSWORD)" ]; then \
		echo "Usage: make runtime-init-pg PG_HOST=<host> PG_USER=<user> PG_PASSWORD=<password> [PG_PORT=5432] [PG_DATABASE=fipai_runtime] [PG_SSLMODE=require]"; \
		exit 2; \
	fi
	./.venv/bin/python scripts/init_runtime_postgres.py \
		--host "$(PG_HOST)" \
		--port "$(or $(PG_PORT),5432)" \
		--user "$(PG_USER)" \
		--password "$(PG_PASSWORD)" \
		--database "$(or $(PG_DATABASE),fipai_runtime)" \
		--sslmode "$(or $(PG_SSLMODE),require)"

runtime-pg-check:
	@if [ -z "$(PG_HOST)" ] || [ -z "$(PG_USER)" ] || [ -z "$(PG_PASSWORD)" ]; then \
		echo "Usage: make runtime-pg-check PG_HOST=<host> PG_USER=<user> PG_PASSWORD=<password> [PG_PORT=5432] [PG_DATABASE=fipai_runtime] [PG_SSLMODE=disable]"; \
		exit 2; \
	fi
	PATH="/opt/homebrew/opt/libpq/bin:$$PATH" PGPASSWORD="$(PG_PASSWORD)" psql "host=$(PG_HOST) port=$(or $(PG_PORT),5432) dbname=$(or $(PG_DATABASE),fipai_runtime) user=$(PG_USER) sslmode=$(or $(PG_SSLMODE),disable)" -c "\\dt runtime_*"

runtime-run-pg:
	@if [ -z "$(PG_HOST)" ] || [ -z "$(PG_USER)" ] || [ -z "$(PG_PASSWORD)" ]; then \
		echo "Usage: make runtime-run-pg PG_HOST=<host> PG_USER=<user> PG_PASSWORD=<password> [PG_PORT=5432] [PG_DATABASE=fipai_runtime] [PG_SSLMODE=disable]"; \
		exit 2; \
	fi
	cd services/platform-runtime && \
	RUNTIME_RUNS_BACKEND=postgres \
	RUNTIME_RUNS_PG_HOST="$(PG_HOST)" \
	RUNTIME_RUNS_PG_PORT="$(or $(PG_PORT),5432)" \
	RUNTIME_RUNS_PG_DATABASE="$(or $(PG_DATABASE),fipai_runtime)" \
	RUNTIME_RUNS_PG_USER="$(PG_USER)" \
	RUNTIME_RUNS_PG_PASSWORD="$(PG_PASSWORD)" \
	RUNTIME_RUNS_PG_SSLMODE="$(or $(PG_SSLMODE),disable)" \
	../../.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8011
