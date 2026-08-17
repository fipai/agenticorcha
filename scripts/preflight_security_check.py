#!/usr/bin/env python3
from __future__ import annotations

import argparse
import os
import sys


DEFAULTS = {
    "CONTROL_API_TOKEN": "dev-control-token",
    "INTERNAL_API_TOKEN": "dev-internal-token",
    "INFRA_INTERNAL_TOKEN": "dev-internal-token",
    "JWT_SECRET": "agenticorcha-secret-key-2026",
}


def _is_prod_env(env_name: str) -> bool:
    return env_name.strip().lower() in {"prod", "production"}


def main() -> int:
    parser = argparse.ArgumentParser(description="Preflight security checks for AgenticOrcha runtime env.")
    parser.add_argument(
        "--strict-prod",
        action="store_true",
        help="Force production checks regardless of APP_ENV value.",
    )
    args = parser.parse_args()

    app_env = os.environ.get("APP_ENV", "dev")
    is_prod = args.strict_prod or _is_prod_env(app_env)
    if not is_prod:
        print(f"Security preflight skipped (APP_ENV={app_env}).")
        return 0

    errors: list[str] = []
    for key, default in DEFAULTS.items():
        value = os.environ.get(key, "").strip()
        if not value:
            errors.append(f"{key} is required in production.")
            continue
        if value == default:
            errors.append(f"{key} must not use default value in production.")

    jwt_secret = os.environ.get("JWT_SECRET", "")
    if jwt_secret and len(jwt_secret) < 32:
        errors.append("JWT_SECRET must be at least 32 characters in production.")

    if errors:
        print("Security preflight failed:")
        for item in errors:
            print(f"- {item}")
        return 1

    print("Security preflight passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
