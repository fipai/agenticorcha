"""Verify sandbox environment variable injection via /command envs API."""

from __future__ import annotations

import os
import sys
import uuid

from local_command_sandbox import LocalCommandSandbox


def main() -> int:
    marker = f"env_test_{uuid.uuid4().hex[:8]}"
    backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
    )

    per_call = backend.execute(
        f"echo {marker}=$INJECTED_VIA_API",
        envs={"INJECTED_VIA_API": "per_call"},
    )
    assert per_call.exit_code == 0, per_call.output
    assert f"{marker}=per_call" in per_call.output
    print("[ok] per-call envs via /command API")

    default_backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
        envs={"INJECTED_VIA_API": "instance_default"},
    )
    inherited = default_backend.execute(f"echo {marker}=$INJECTED_VIA_API")
    assert inherited.exit_code == 0, inherited.output
    assert f"{marker}=instance_default" in inherited.output
    print("[ok] instance default envs injected on every execute()")

    default_backend.set_envs({"INJECTED_VIA_API": "updated_default"})
    updated = default_backend.execute(f"echo {marker}=$INJECTED_VIA_API")
    assert updated.exit_code == 0, updated.output
    assert f"{marker}=updated_default" in updated.output
    print("[ok] set_envs() updates subsequent commands")

    override = default_backend.execute(
        f"echo {marker}=$INJECTED_VIA_API",
        envs={"INJECTED_VIA_API": "per_call_override"},
    )
    assert override.exit_code == 0, override.output
    assert f"{marker}=per_call_override" in override.output
    print("[ok] per-call envs override instance defaults")

    export_backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
    )
    export_key = f"PERSIST_{uuid.uuid4().hex[:8]}"
    export_backend.execute(f"export {export_key}=from_export")
    missing = export_backend.execute(f"echo {export_key}=${{{export_key}}}")
    assert missing.exit_code == 0, missing.output
    assert f"{export_key}=" in missing.output and f"{export_key}=from_export" not in missing.output
    print("[ok] stateless /command export does not persist (use envs instead)")

    print("all sandbox env tests passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
