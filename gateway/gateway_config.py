"""Runtime flags for the orchestrator gateway."""

from __future__ import annotations

import os


def stateless_users_from_environment() -> bool:
    """When true, ignore ``users.json`` even if present; use request body skills."""
    return os.environ.get("AGENTICORCHA_STATELESS_USERS", "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }
