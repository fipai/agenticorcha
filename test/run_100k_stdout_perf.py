#!/usr/bin/env python3
"""Single-path 100k stdout perf with production-like stream_output=True."""

from __future__ import annotations

import asyncio
import base64
import os
import subprocess
import sys
import time
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO))
os.environ.setdefault("SANDBOX_ACCESS_TOKEN", "dev")
os.environ["SANDBOX_EXECUTE_MANAGED"] = "0"

from local_command_sandbox import LocalCommandSandbox
from skill_access import agent_request_scope

LINES = int(os.environ.get("STDOUT_LINES", "100000"))
STREAM_OUTPUT = os.environ.get("STREAM_OUTPUT", "1") not in ("0", "false", "no")


def stdout_cmd(token: str) -> str:
    code = (
        "u = %r\n"
        "import sys\n"
        "sys.stdout.write('START ' + u + '\\n')\n"
        "for i in range(%d):\n"
        "    sys.stdout.write('%%s :: line=%%05d -- value=%%d !!\\n' %% (u, i, i))\n"
        "sys.stdout.write('END ' + u + '\\n')\n"
    ) % (token, LINES)
    payload = base64.b64encode(code.encode("utf-8")).decode("ascii")
    return (
        "python3 -c "
        f"\"import base64; exec(base64.b64decode('{payload}').decode())\""
    )


def docker_stats(name: str) -> str:
    try:
        return subprocess.check_output(
            [
                "docker",
                "stats",
                name,
                "--no-stream",
                "--format",
                "cpu={{.CPUPerc}} mem={{.MemUsage}}",
            ],
            text=True,
            timeout=8,
        ).strip()
    except Exception as exc:
        return f"err:{exc}"


async def main() -> int:
    sb = LocalCommandSandbox(
        base_url=os.environ.get("SANDBOX_BASE_URL", "http://localhost:44772"),
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
        stream_output=STREAM_OUTPUT,
        enable_proot=True,
        default_timeout=900,
    )
    approx = LINES * 45
    print(
        f"MANAGED=0 stream_output={STREAM_OUTPUT} lines={LINES} approx_bytes~{approx}",
        flush=True,
    )
    print(
        f"idle execd={docker_stats('agenticorcha-execd-1')} "
        f"agent={docker_stats('agenticorcha_agent')}",
        flush=True,
    )
    t0 = time.monotonic()
    with agent_request_scope(user_id="perf-100k-stream", owned_skills=[], selected_skills=[]):
        result = await sb.aexecute(stdout_cmd("P100K"), timeout=900)
    elapsed = time.monotonic() - t0
    out = result.output or ""
    print(
        f"elapsed={elapsed:.2f}s exit={result.exit_code} truncated={result.truncated} "
        f"out_chars={len(out)}",
        flush=True,
    )
    print(
        f"done execd={docker_stats('agenticorcha-execd-1')} "
        f"agent={docker_stats('agenticorcha_agent')}",
        flush=True,
    )
    print("--- head ---", flush=True)
    print(out[:600], flush=True)
    return 0 if (result.exit_code or 0) == 0 else 1


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
