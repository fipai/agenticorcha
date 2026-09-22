#!/usr/bin/env python3
"""8-way large stdout perf: MANAGED=0, bounded capture, no stream_output."""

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

STDOUT_LINES = int(os.environ.get("STDOUT_LINES", "40000"))
N_WAY = int(os.environ.get("N_WAY", "8"))


def stdout_cmd(token: str) -> str:
    code = (
        "u = %r\n"
        "import sys\n"
        "sys.stdout.write('START ' + u + '\\n')\n"
        "for i in range(%d):\n"
        "    sys.stdout.write('%%s :: line=%%05d -- value=%%d !!\\n' %% (u, i, i))\n"
        "sys.stdout.write('END ' + u + '\\n')\n"
    ) % (token, STDOUT_LINES)
    payload = base64.b64encode(code.encode("utf-8")).decode("ascii")
    return (
        "python3 -c "
        f"\"import base64; exec(base64.b64decode('{payload}').decode())\""
    )


def sandbox() -> LocalCommandSandbox:
    return LocalCommandSandbox(
        base_url=os.environ.get("SANDBOX_BASE_URL", "http://localhost:44772"),
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
        stream_output=False,
        enable_proot=True,
        visible_skills=[],
        default_timeout=600,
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


async def run_one(
    sb: LocalCommandSandbox | None,
    user_id: str,
    token: str,
) -> tuple[str, int, int, float, bool]:
    local_sb = sb or sandbox()
    t0 = time.monotonic()
    with agent_request_scope(user_id=user_id, owned_skills=[], selected_skills=[]):
        result = await local_sb.aexecute(stdout_cmd(token), timeout=600)
    elapsed = time.monotonic() - t0
    return (
        user_id,
        result.exit_code or 0,
        len(result.output or ""),
        elapsed,
        bool(result.truncated),
    )


async def main() -> int:
    approx_bytes = STDOUT_LINES * 45
    print(
        f"MANAGED=0 stream_output=False lines={STDOUT_LINES} "
        f"approx_bytes~{approx_bytes} n_way={N_WAY}",
        flush=True,
    )
    print(
        f"idle execd={docker_stats('agenticorcha-execd-1')} "
        f"agent={docker_stats('agenticorcha_agent')}",
        flush=True,
    )

    sb = sandbox()

    print("\n=== 1-way baseline ===", flush=True)
    one = await run_one(sb, "perf-8w-base", "P1W")
    print(
        f"  {one[0]} exit={one[1]} out_chars={one[2]} truncated={one[4]} "
        f"elapsed={one[3]:.2f}s execd={docker_stats('agenticorcha-execd-1')} "
        f"agent={docker_stats('agenticorcha_agent')}",
        flush=True,
    )

    await asyncio.sleep(1)

    print(f"\n=== {N_WAY}-way large stdout (parallel) ===", flush=True)
    tokens = [f"P{N_WAY}W{i:02d}" for i in range(N_WAY)]
    t0 = time.monotonic()
    rows = await asyncio.gather(
        *[run_one(None, f"perf-{N_WAY}w-{i}", tokens[i]) for i in range(N_WAY)],
        return_exceptions=True,
    )
    wall = time.monotonic() - t0
    ratio = wall / one[3] if one[3] > 0 else 0.0
    print(
        f"  wall={wall:.2f}s (1-way={one[3]:.2f}s ratio={ratio:.2f}) "
        f"execd={docker_stats('agenticorcha-execd-1')} "
        f"agent={docker_stats('agenticorcha_agent')}",
        flush=True,
    )

    fails = 0
    elapsed_list: list[float] = []
    for row in rows:
        if isinstance(row, Exception):
            print(f"  FAIL {row!r}", flush=True)
            fails += 1
            continue
        uid, code, chars, elapsed, truncated = row
        elapsed_list.append(elapsed)
        print(
            f"  {uid} exit={code} out_chars={chars} truncated={truncated} "
            f"elapsed={elapsed:.2f}s",
            flush=True,
        )
        if code != 0:
            fails += 1

    print("\n=== summary ===", flush=True)
    if elapsed_list:
        avg = sum(elapsed_list) / len(elapsed_list)
        print(
            f"  per-way min={min(elapsed_list):.2f}s "
            f"max={max(elapsed_list):.2f}s avg={avg:.2f}s",
            flush=True,
        )
    if wall < one[3] * 1.8:
        print("  OK: wall suggests parallel I/O (not full serialization)", flush=True)
    elif wall > one[3] * 3:
        print("  WARN: wall ~serialized (thread pool / single-core contention)", flush=True)
    else:
        print("  PARTIAL: some contention", flush=True)

    return fails


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
