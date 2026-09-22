"""Local mock execd (dev fallback for the execd sandbox).

Implements the same NDJSON ``POST /command`` contract as the real execd sandbox
(see ``local_command_sandbox.py``) so ``LocalCommandSandbox`` runs unchanged
against it on the host. Skill paths under ``/app/skills`` and ``/workspace`` are
mapped to the host repo's ``agent/skills`` and ``agent/data/workspace`` dirs.

Dev only: no auth, no isolation. Production deployments use the real execd.
"""

from __future__ import annotations

import asyncio
import json
import os
from pathlib import Path
from typing import Any

from fastapi import FastAPI, Request
from fastapi.responses import Response

PROJECT_ROOT = Path(__file__).resolve().parent
SKILLS_HOST_DIR = PROJECT_ROOT / "skills"
WORKSPACE_HOST_DIR = PROJECT_ROOT / "data" / "workspace"

app = FastAPI(title="local-execd (dev mock)")

_PATH_MAP = (
    ("/app/skills", str(SKILLS_HOST_DIR)),
    ("/workspace", str(WORKSPACE_HOST_DIR)),
)


def _map_path(command: str) -> str:
    for virtual, host in _PATH_MAP:
        command = command.replace(virtual, host)
    return command


def _ndjson(*objs: dict[str, Any]) -> Response:
    return Response(
        "\n".join(json.dumps(o, ensure_ascii=False) for o in objs) + "\n",
        media_type="application/json",
    )


def _error_event(evalue: int, *, ename: str = "ExitCode", traceback: list[str] | None = None) -> dict[str, Any]:
    return {
        "type": "error",
        "error": {"ename": ename, "evalue": evalue, "traceback": traceback or []},
    }


@app.post("/command")
async def command(request: Request) -> Response:
    try:
        body = await request.json()
    except Exception:
        return _ndjson(_error_event(1, ename="BadRequest", traceback=["invalid JSON body"]))

    raw_command = body.get("command") or ""
    if not isinstance(raw_command, str) or not raw_command.strip():
        return _ndjson(_error_event(1, ename="BadRequest", traceback=["command is required"]))

    command = _map_path(raw_command)
    try:
        timeout_ms = int(body.get("timeout") or 5000)
    except (TypeError, ValueError):
        timeout_ms = 5000
    envs = body.get("envs") or {}
    merged_env = {**os.environ, **{str(k): str(v) for k, v in envs.items()}}

    WORKSPACE_HOST_DIR.mkdir(parents=True, exist_ok=True)
    cwd = str(SKILLS_HOST_DIR) if SKILLS_HOST_DIR.is_dir() else str(PROJECT_ROOT)

    try:
        proc = await asyncio.create_subprocess_shell(
            command,
            cwd=cwd,
            env=merged_env,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
    except Exception as exc:  # noqa: BLE001 - surface host launch failure as an event
        return _ndjson(_error_event(1, ename=type(exc).__name__, traceback=[str(exc)]))

    try:
        stdout, stderr = await asyncio.wait_for(proc.communicate(), timeout=timeout_ms / 1000.0)
    except asyncio.TimeoutError:
        proc.kill()
        await proc.communicate()
        return _ndjson(_error_event(124, ename="Timeout", traceback=["killed"]))

    events: list[dict[str, Any]] = []
    for line in stdout.decode("utf-8", errors="replace").splitlines():
        events.append({"type": "stdout", "text": line})
    for line in stderr.decode("utf-8", errors="replace").splitlines():
        events.append({"type": "stderr", "text": line})

    rc = proc.returncode
    if rc == 0:
        events.append({"type": "execution_complete"})
    else:
        events.append(_error_event(rc))
    return _ndjson(*events)


@app.get("/healthz")
async def healthz() -> dict[str, str]:
    return {"status": "ok", "mode": "local-execd"}


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("local_execd:app", host="0.0.0.0", port=44772)
