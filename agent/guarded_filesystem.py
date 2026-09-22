"""Filesystem backend wrapper that blocks read_file on binary paths."""

from __future__ import annotations

from deepagents.backends.filesystem import FilesystemBackend
from deepagents.backends.protocol import ReadResult

from agent.output_guard import (
    format_binary_read_blocked_error,
    format_intercepted_binary_read_error,
    should_block_binary_read,
    should_intercept_base64_read,
)


class GuardedFilesystemBackend(FilesystemBackend):
    """Refuse read_file on binary assets such as images and bin."""

    def read(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        if should_block_binary_read(file_path):
            return ReadResult(error=format_binary_read_blocked_error(file_path))
        result = super().read(file_path, offset=offset, limit=limit)
        if result.file_data is None:
            return result
        encoding = result.file_data.get("encoding", "utf-8")
        if str(encoding) == "base64" and should_intercept_base64_read(file_path):
            return ReadResult(error=format_intercepted_binary_read_error(file_path))
        return result

    async def aread(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = 2000,
    ) -> ReadResult:
        # Keep async on the same guarded path as sync read (not BaseSandbox.aread).
        return self.read(file_path, offset=offset, limit=limit)
