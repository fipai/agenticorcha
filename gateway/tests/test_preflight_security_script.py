from __future__ import annotations

import os
import subprocess
from pathlib import Path


def test_preflight_security_script_fails_on_default_prod_values():
    repo_root = Path(__file__).resolve().parents[2]
    script = repo_root / "scripts" / "preflight_security_check.py"
    env = os.environ.copy()
    env.update(
        {
            "APP_ENV": "production",
            "CONTROL_API_TOKEN": "dev-control-token",
            "INTERNAL_API_TOKEN": "dev-internal-token",
            "INFRA_INTERNAL_TOKEN": "dev-internal-token",
            "JWT_SECRET": "agenticorcha-secret-key-2026",
        }
    )
    result = subprocess.run(
        ["python3", str(script)],
        cwd=repo_root,
        env=env,
        capture_output=True,
        text=True,
        check=False,
    )
    assert result.returncode != 0
    assert "failed" in result.stdout.lower()


def test_preflight_security_script_passes_with_strong_prod_values():
    repo_root = Path(__file__).resolve().parents[2]
    script = repo_root / "scripts" / "preflight_security_check.py"
    env = os.environ.copy()
    env.update(
        {
            "APP_ENV": "production",
            "CONTROL_API_TOKEN": "ctrl-prod-token-1234567890",
            "INTERNAL_API_TOKEN": "infra-internal-token-123456",
            "INFRA_INTERNAL_TOKEN": "gateway-internal-token-123456",
            "JWT_SECRET": "prod-jwt-secret-at-least-32-characters-long",
        }
    )
    result = subprocess.run(
        ["python3", str(script)],
        cwd=repo_root,
        env=env,
        capture_output=True,
        text=True,
        check=False,
    )
    assert result.returncode == 0, result.stdout + result.stderr
    assert "passed" in result.stdout.lower()
