"""Test sandbox command timeout: sleep should be killed early."""

from __future__ import annotations

import os
import sys
import time

from local_command_sandbox import LocalCommandSandbox

SLEEP_SECONDS = 30
TIMEOUT_SECONDS = 3
MAX_ELAPSED_SECONDS = TIMEOUT_SECONDS + 2
MIN_ELAPSED_SECONDS = TIMEOUT_SECONDS - 1


def main() -> int:
    backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
    )

    print(
        f"Running: sleep {SLEEP_SECONDS} with timeout={TIMEOUT_SECONDS}s "
        f"(expect finish in ~{TIMEOUT_SECONDS}s, not {SLEEP_SECONDS}s)",
        flush=True,
    )

    start = time.monotonic()
    result = backend.execute(f"sleep {SLEEP_SECONDS}", timeout=TIMEOUT_SECONDS)
    elapsed = time.monotonic() - start

    print(f"elapsed: {elapsed:.2f}s", flush=True)
    print(f"exit_code: {result.exit_code}", flush=True)
    print(f"output:\n{result.output}", flush=True)

    if elapsed >= TIMEOUT_SECONDS + 2 or elapsed < TIMEOUT_SECONDS - 1:
        print(
            f"[fail] expected kill near {TIMEOUT_SECONDS}s, took {elapsed:.2f}s",
            flush=True,
        )
        return 1

    if result.exit_code not in (124, 137):
        print("[fail] expected non-zero exit code after timeout kill", flush=True)
        return 1

    if "killed" not in result.output.lower():
        print("[fail] expected sandbox to report process killed", flush=True)
        return 1

    print("[ok] sandbox killed long-running sleep before timeout elapsed", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
