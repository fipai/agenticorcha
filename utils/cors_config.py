"""Shared CORS configuration.

Audit 2026-09-23 P4: every service module set `allow_origins=['*']` with
`allow_credentials=True` (browser silent rejection) or `allow_methods=['*']`
(overpermissive). Consolidate here so the policy lives in one place.

Reading order:
  1. ``AGENTICORCHA_CORS_ALLOWED_ORIGINS`` env var (comma-separated).
  2. The empty list (fail closed — service is offline for browsers until
     explicitly enabled).

Production-only safe defaults: dev servers that want * localhost should
set the env var to include http://localhost:*. Token issuance to anything
else requires explicit consent via the env var.
"""
from __future__ import annotations

import os
from typing import Iterable

from fastapi.middleware.cors import CORSMiddleware


def _read_origins() -> list[str]:
    raw = os.environ.get("AGENTICORCHA_CORS_ALLOWED_ORIGINS", "")
    return [item.strip() for item in raw.split(",") if item.strip()]


def install_cors(app, *, allow_credentials: bool = False) -> None:
    """Apply the standard CORS middleware to a FastAPI app.

    :param app: FastAPI application
    :param allow_credentials: only True for endpoints that actually set
        cookies; mixed mode (`*` + credentials) is forbidden by spec and
        silently rejected by browsers.
    """
    origins: list[str] = _read_origins()
    if not origins and allow_credentials:
        # Hard fail-safe: credentials + empty allow-list would default to
        # no CORS (browser rejects). Better to be explicit than silent.
        allow_credentials = False
    app.add_middleware(
        CORSMiddleware,
        allow_origins=origins,
        allow_credentials=allow_credentials,
        allow_methods=["GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"],
        allow_headers=["Authorization", "Content-Type", "Accept", "Origin"],
        expose_headers=["X-Total-Count"],
    )