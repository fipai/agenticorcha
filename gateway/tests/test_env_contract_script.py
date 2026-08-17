from __future__ import annotations

import subprocess
from pathlib import Path


def test_env_contract_script_passes():
    repo_root = Path(__file__).resolve().parents[2]
    script = repo_root / "scripts" / "validate_env_contract.py"
    result = subprocess.run(
        ["python3", str(script)],
        cwd=repo_root,
        capture_output=True,
        text=True,
        check=False,
    )
    assert result.returncode == 0, result.stdout + result.stderr
    assert "passed" in result.stdout.lower()
