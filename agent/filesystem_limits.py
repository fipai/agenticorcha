"""Align deepagents read_file defaults with sandbox output limits."""

from __future__ import annotations

import os

from pydantic import Field

from agent.local_command_sandbox import MAX_TOOL_OUTPUT_LINES

GLOB_TIMEOUT_SECONDS = float(os.environ.get("GLOB_TIMEOUT_SECONDS", "5"))
GREP_TIMEOUT_SECONDS = float(os.environ.get("GREP_TIMEOUT_SECONDS", "10"))


def apply_deepagents_filesystem_limits() -> None:
    """Patch deepagents filesystem defaults to match sandbox limits."""
    import deepagents.middleware.filesystem as fs_mw

    class ReadFileSchema(fs_mw.ReadFileSchema):
        limit: int = Field(
            default=MAX_TOOL_OUTPUT_LINES,
            description="Maximum number of lines to read. Use for pagination of large files.",
        )

    fs_mw.ReadFileSchema = ReadFileSchema
    fs_mw.DEFAULT_READ_LIMIT = MAX_TOOL_OUTPUT_LINES
    fs_mw.GLOB_TIMEOUT = GLOB_TIMEOUT_SECONDS

    desc = fs_mw.READ_FILE_TOOL_DESCRIPTION
    desc = desc.replace(
        "reads up to 100 lines",
        f"reads up to {MAX_TOOL_OUTPUT_LINES} lines",
    )
    desc = desc.replace("limit=100)", f"limit={MAX_TOOL_OUTPUT_LINES})")
    desc = desc.replace(
        "offset=100, limit=200",
        f"offset={MAX_TOOL_OUTPUT_LINES}, limit={MAX_TOOL_OUTPUT_LINES}",
    )
    fs_mw.READ_FILE_TOOL_DESCRIPTION = desc


apply_deepagents_filesystem_limits()
