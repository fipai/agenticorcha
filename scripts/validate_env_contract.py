#!/usr/bin/env python3
from __future__ import annotations

from pathlib import Path
import sys


ROOT = Path(__file__).resolve().parents[1]


def _read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def _assert_contains(path: Path, needles: list[str], errors: list[str]) -> None:
    text = _read_text(path)
    for needle in needles:
        if needle not in text:
            errors.append(f"{path}: missing '{needle}'")


def _assert_not_contains(path: Path, needles: list[str], errors: list[str]) -> None:
    text = _read_text(path)
    for needle in needles:
        if needle in text:
            errors.append(f"{path}: forbidden '{needle}' found")


def main() -> int:
    errors: list[str] = []

    files_required = {
        ROOT / "deploy/production/env.example": [
            "JWT_SECRET=",
            "INTERNAL_API_TOKEN=",
            "INFRA_INTERNAL_TOKEN=",
            "INFRA_AUTH_ENABLED=true",
            "JWT_AUTH_MIDDLEWARE_ENABLED=true",
        ],
        ROOT / "deploy/.env.example": [
            "JWT_SECRET=",
            "INTERNAL_API_TOKEN=",
            "INFRA_INTERNAL_TOKEN=",
            "INFRA_AUTH_ENABLED=",
            "JWT_AUTH_MIDDLEWARE_ENABLED=",
        ],
        ROOT / "gateway/.env.example": [
            "INFRA_INTERNAL_TOKEN=",
            "JWT_AUTH_MIDDLEWARE_ENABLED=",
            "ORCHA_PROXY_BASE_URL=",
            "DATACOGNIS_PROXY_BASE_URL=",
            "DECISIONOPS_PROXY_BASE_URL=",
        ],
        ROOT / "deploy/docker-compose.dev.yml": [
            "INTERNAL_API_TOKEN=${INTERNAL_API_TOKEN",
            "INFRA_INTERNAL_TOKEN=${INFRA_INTERNAL_TOKEN",
            "JWT_SECRET=${JWT_SECRET",
            "JWT_AUTH_MIDDLEWARE_ENABLED=${JWT_AUTH_MIDDLEWARE_ENABLED",
        ],
    }

    forbidden_in_config = [
        "JWT_SIGNING_KEY",
    ]

    config_files = [
        ROOT / "deploy/production/env.example",
        ROOT / "deploy/.env.example",
        ROOT / "gateway/.env.example",
        ROOT / "deploy/docker-compose.dev.yml",
    ]

    for path, needles in files_required.items():
        if not path.exists():
            errors.append(f"{path}: file not found")
            continue
        _assert_contains(path, needles, errors)

    for path in config_files:
        if path.exists():
            _assert_not_contains(path, forbidden_in_config, errors)

    if errors:
        print("Env contract check failed:")
        for err in errors:
            print(f"- {err}")
        return 1

    print("Env contract check passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
