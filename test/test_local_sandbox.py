"""Smoke tests for LocalCommandSandbox (no LLM required)."""

from __future__ import annotations

import os
import sys
import uuid

from local_command_sandbox import LocalCommandSandbox


def main() -> int:
    backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
    )

    print(f"backend id: {backend.id}")

    echo = backend.execute("echo hello")
    assert echo.exit_code == 0, echo.output
    assert "hello" in echo.output
    print("[ok] execute echo")

    smoke_path = f"/tmp/deepagents-smoke-{uuid.uuid4().hex}.txt"
    write = backend.write(smoke_path, "test")
    assert write.error is None, write.error
    print("[ok] write file")

    read = backend.read(smoke_path)
    assert read.error is None, read.error
    assert read.file_data is not None
    assert "test" in read.file_data["content"]
    print("[ok] read file")

    overwrite = backend.write(smoke_path, "updated")
    assert overwrite.error is None, overwrite.error
    read_again = backend.read(smoke_path)
    assert read_again.file_data is not None
    assert "updated" in read_again.file_data["content"]
    print("[ok] overwrite file")

    fail = backend.execute("exit 42")
    assert fail.exit_code == 42, fail.output
    print("[ok] non-zero exit code")

    print("all smoke tests passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
