"""Local command sandbox backend for deepagents.

Wraps a local sandbox HTTP `/command` endpoint (see command.sh) as a
``BaseSandbox`` implementation usable by ``create_deep_agent``.
"""

from __future__ import annotations

import base64
import asyncio
import json
import logging
import os
import re
import shlex
import tempfile
import time
import uuid
from collections.abc import Callable, Iterator, Mapping, Sequence
from datetime import datetime
from pathlib import PurePosixPath
from typing import Any
from urllib.parse import urlparse

import httpx
import wcmatch.glob as wcglob

from deepagents.backends.protocol import (
    EditResult,
    ExecuteResponse,
    FileDownloadResponse,
    FileInfo,
    FileUploadResponse,
    GrepResult,
    GlobResult,
    LsResult,
    ReadResult,
    WriteResult,
)
from deepagents.backends.sandbox import BaseSandbox

from agent.output_guard import (
    append_stdout_scan_buffers,
    format_binary_read_blocked_error,
    format_blob_suppressed_notice,
    format_blob_suppressed_tool_output,
    format_intercepted_binary_read_error,
    format_large_stdout_stream_stopped_notice,
    format_non_utf8_text_read_intercepted_error,
    is_probably_binary_output,
    is_text_read_suffix,
    should_block_binary_read,
    should_intercept_base64_read,
    should_suppress_stdout,
    should_suppress_stdout_buffers,
    should_suppress_stdout_text,
    STDOUT_SCAN_HEAD_CHARS,
    STDOUT_SCAN_TAIL_CHARS,
)
from agent.skill_access import get_agent_request_scope, get_request_stream_log
from shared.stream_log import StreamLog

logger = logging.getLogger(__name__)

DEFAULT_BASE_URL = os.environ.get("SANDBOX_BASE_URL", "http://localhost:44772")
DEFAULT_ACCESS_TOKEN = os.environ.get("SANDBOX_ACCESS_TOKEN", "dev")
EXECD_ACCESS_TOKEN_HEADER = "X-EXECD-ACCESS-TOKEN"
DEFAULT_EXECUTE_TIMEOUT = 120
SANDBOX_UNAVAILABLE_MARKER = "SANDBOX_UNAVAILABLE"
SANDBOX_UNAVAILABLE_EXIT_CODE = 503
SANDBOX_PROBE_CONNECT_TIMEOUT = 5.0
SANDBOX_TIMEOUT_UNIT_MS = 1000
"""Sandbox ``/command`` API expects ``timeout`` in milliseconds, not seconds."""

DEFAULT_SKILLS_ROOT = "/app/skills"
_HIDE_BASE = os.environ.get("SANDBOX_HIDE_MOUNT", "/var/empty").rstrip("/") or "/var/empty"
DEFAULT_HIDE_MOUNT = _HIDE_BASE
DEFAULT_USERS_HIDE_MOUNT = os.environ.get(
    "SANDBOX_USERS_HIDE_MOUNT",
    f"{_HIDE_BASE}/users",
)
DEFAULT_TMP_HIDE_MOUNT = os.environ.get(
    "SANDBOX_TMP_HIDE_MOUNT",
    f"{_HIDE_BASE}/tmp",
)
DEFAULT_SKILLS_HIDE_MOUNT = os.environ.get(
    "SANDBOX_SKILLS_HIDE_MOUNT",
    f"{_HIDE_BASE}/skills",
)
DEFAULT_PROC_HIDE_MOUNT = os.environ.get(
    "SANDBOX_PROC_HIDE_MOUNT",
    f"{_HIDE_BASE}/proc",
)
DEFAULT_NODE_HOME = os.environ.get("SANDBOX_NODE_HOME", "/var/node")
DEFAULT_USERS_ROOT = os.environ.get("SANDBOX_USERS_ROOT", "/var/node/users")
DEFAULT_USER_TMP_ROOT = os.environ.get("SANDBOX_USER_TMP_ROOT", "/var/node/tmp")
DEFAULT_WORKSPACE_MOUNT = "/workspace"
GLOB_CANONICAL_ROOTS: tuple[str, ...] = (DEFAULT_SKILLS_ROOT, DEFAULT_WORKSPACE_MOUNT)
GLOB_SEARCH_ROOTS: tuple[str, ...] = GLOB_CANONICAL_ROOTS
PROOT_HIDDEN_SANDBOX_ENV_NAMES: tuple[str, ...] = (
    "SANDBOX_ACCESS_TOKEN",
    "SANDBOX_BASE_URL",
    "SANDBOX_ENABLE_PROOT",
    "SANDBOX_ENVS",
    "SANDBOX_EXECUTE_MANAGED",
    "SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK",
    "SANDBOX_EXECUTE_MANAGED_SCRIPT",
    "SANDBOX_EXEC_PRE_SCAN",
    "SANDBOX_HIDE_MOUNT",
    "SANDBOX_MODE",
    "SANDBOX_NODE_HOME",
    "SANDBOX_PROC_HIDE_MOUNT",
    "SANDBOX_SCRIPTS_ROOT",
    "SANDBOX_SKILLS_HIDE_MOUNT",
    "SANDBOX_TMP_HIDE_MOUNT",
    "SANDBOX_USER_TMP_ROOT",
    "SANDBOX_USERS_HIDE_MOUNT",
    "SANDBOX_USERS_ROOT",
    "SANDBOX_VISIBLE_SKILLS",
)
ENSURE_DIRS_TIMEOUT = 30
PROOT_SHELL = "/bin/sh"
MAX_EXECUTE_TOOL_OUTPUT_CHARS = int(
    os.environ.get("MAX_EXECUTE_TOOL_OUTPUT_CHARS", "30000")
)
MAX_TOOL_OUTPUT_LINES = int(os.environ.get("MAX_TOOL_OUTPUT_LINES", "2000"))
EXECUTE_TOOL_OUTPUT_HEAD_CHARS = 6000
EXECUTE_TOOL_OUTPUT_TAIL_CHARS = 4000
EXECUTE_OUTPUT_SPILL_PREFIX = "execute-output"
EXECUTE_OUTPUT_PREVIEW_MAX_LINES = int(
    os.environ.get(
        "EXECUTE_OUTPUT_PREVIEW_MAX_LINES",
        str(MAX_TOOL_OUTPUT_LINES),
    )
)
EXECUTE_OUTPUT_META_PREFIX = "__EXECUTE_OUTPUT_META__"
JSON_SHAPE_INLINE_STRING_MAX_CHARS = 60
JSON_SHAPE_MAX_DEPTH = 5
JSON_SHAPE_MAX_DEPTH_MARKER = "max_json_depth_reached"
SANDBOX_SCRIPTS_ROOT = os.environ.get("SANDBOX_SCRIPTS_ROOT", "/var/sandbox_scripts")
EXECUTE_MANAGED_SCRIPT = os.environ.get(
    "SANDBOX_EXECUTE_MANAGED_SCRIPT",
    f"{SANDBOX_SCRIPTS_ROOT.rstrip('/')}/execute_managed.py",
)


# Phase 4 P0-C: deny-list static pre-scan of commands before they hit the
# sandbox HTTP endpoint. Off by default; opt in via SANDBOX_EXEC_PRE_SCAN=1.
# Scope is intentionally narrow: block clearly destructive shell patterns
# (rm -rf /, mkfs, fork-bomb, curl|bash, raw disk writes). Do NOT migrate this
# to an allowlist — skills legitimately need rm/dd/curl inside /workspace.
DANGEROUS_EXEC_PATTERNS: tuple[tuple[str, str], ...] = (
    # rm -rf /, rm -fr /, rm -rf /* and friends — recursive delete at root.
    (r"\brm\s+(-\w*[rR]\w*\s+)*--\s*/(?:\s|$)", "rm -rf against root filesystem"),
    (r"\brm\s+(-\w*[rR]\w*\s+)+/(?:\s|$)", "rm -rf against root filesystem"),
    (r"\brm\s+(-\w*[rR]\w*\s+)+/\*", "rm -rf against root filesystem"),
    # mkfs.* — format any block device.
    (r"\bmkfs(\.\w+)?\b", "mkfs (filesystem format)"),
    # curl|bash / wget|sh — pipe remote payload to shell.
    (r"\bcurl\b[^|]*\|\s*(sudo\s+)?(ba)?sh\b", "curl piped to shell"),
    (r"\bwget\b[^|]*\|\s*(sudo\s+)?(ba)?sh\b", "wget piped to shell"),
    # Fork bomb: signature is <name>() { <body containing BOTH | and &> } — the
    # pipe-and-background pair is the actual fork-cascade mechanism (`:(){ :|:& };:`).
    # Slow self-recursion without `&` (e.g. `:(){ :|: };:`) is not flagged here —
    # it doesn't cascade exponentially, and accepting it avoids false positives on
    # legitimate bash functions that pipe inside the body.
    (r"\S*\s*\(\s*\)\s*\{[^}]*\|[^}]*&[^}]*\};?", "fork bomb pattern"),
    # Direct writes to disk devices via dd or shell redirection.
    (r"\bdd\b[^|;]*\bof=/dev/(sd|hd|nvme|vd|xvd|mmcblk)", "dd write to block device"),
    (r">\s*/dev/(sd|hd|nvme|vd|xvd|mmcblk)", "shell redirect to block device"),
    # System state changes (sandbox is /proc hide mount; these are useless and risky).
    (r"\b(shutdown|halt|reboot|poweroff|init\s+[06])\b", "system state change"),
    # Firewall flush / mount remount / mass ownership change at root.
    (r"\biptables(-legacy)?\b[^|;]*\s-F\b", "iptables flush"),
    (r"\bmount\b[^|;]*-o\s+remount", "remount with override"),
    (r"\bchmod\b\s+(-R\s+)?0?0?0\s+/\s*$", "chmod 000 root"),
    (r"\bchown\b\s+(-R\s+)?\S+\s+/\s*$", "chown -R at root"),
)
DANGEROUS_EXEC_EXIT_CODE = 126
DANGEROUS_EXEC_REJECT_PREFIX = "[SANDBOX_PRE_SCAN_DENIED]"


def exec_pre_scan_enabled_from_environment() -> bool:
    """Return whether the deny-list pre-scan is enabled.

    Disabled by default. Set ``1`` / ``true`` / ``yes`` / ``on`` to enable.
    See ``DANGEROUS_EXEC_PATTERNS`` for what is blocked.
    """
    raw = os.environ.get("SANDBOX_EXEC_PRE_SCAN")
    if raw is None or not raw.strip():
        return False
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def scan_command_for_dangerous_patterns(command: str) -> tuple[str, str] | None:
    """Return the first matched ``(pattern_label, regex)`` or ``None``.

    Returns ``None`` when no pattern matches. The regex is the literal source
    string of the deny-list entry (useful for diagnostics); the label is a
    short human-readable reason that gets surfaced to the LLM.
    """
    if not command:
        return None
    for pattern, label in DANGEROUS_EXEC_PATTERNS:
        if re.search(pattern, command):
            return (label, pattern)
    return None


def execute_managed_enabled_from_environment() -> bool:
    """Return whether execute commands use the managed wrapper script.

    Enabled by default when unset. Set ``0``, ``false``, ``no``, or ``off`` to
    skip ``execute_managed.py`` and run user commands directly (faster, but
    large outputs are truncated instead of spilled to tmp).

    TODO: Move capture/summary into execd; see docs/execute-managed-execd.md.
    """
    raw = os.environ.get("SANDBOX_EXECUTE_MANAGED")
    if raw is None or not raw.strip():
        return True
    return raw.strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def current_time_tool_footer(now: datetime | None = None) -> str:
    """Return the compact current-time footer appended to execute results."""
    timestamp = (now or datetime.now().astimezone()).isoformat(timespec="seconds")
    return f"当前时间：{timestamp}"


def append_current_time_footer(
    output: str,
    now: datetime | None = None,
    *,
    footer: str | None = None,
) -> str:
    """Append current time to execute output without disturbing existing content."""
    base = output.rstrip()
    footer = footer or current_time_tool_footer(now)
    if not base:
        return footer
    return f"{base}\n\n{footer}"


def truncate_execute_tool_output(
    output: str,
    *,
    max_chars: int = MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    head_chars: int = EXECUTE_TOOL_OUTPUT_HEAD_CHARS,
    tail_chars: int = EXECUTE_TOOL_OUTPUT_TAIL_CHARS,
) -> str:
    """Trim model-facing execute output while preserving diagnostic head/tail."""
    if max_chars <= 0 or len(output) <= max_chars:
        return output
    head_budget = max(0, min(head_chars, max_chars // 2))
    tail_budget = max(0, min(tail_chars, max_chars - head_budget))
    if head_budget + tail_budget <= 0:
        return output[:max_chars]
    omitted = len(output) - head_budget - tail_budget
    return (
        f"{output[:head_budget].rstrip()}\n\n"
        f"[Execute output truncated: omitted {omitted} chars. "
        "Showing the beginning and end only.]\n\n"
        f"{output[-tail_budget:].lstrip()}"
    )


class _StdoutStreamCapture:
    """Capture stdout from SSE without joining huge payloads in memory."""

    def __init__(self, *, inline_limit: int, line_join: bool) -> None:
        self.inline_limit = inline_limit
        self.line_join = line_join
        self.parts: list[str] = []
        self.char_count = 0
        self.line_count = 0
        self.scan_head = ""
        self.scan_tail = ""
        self._spill_path: str | None = None
        self._spill_writer: Any = None

    @property
    def spill_mode(self) -> bool:
        return self._spill_path is not None

    def append(self, text: str, *, store: bool = True) -> None:
        self.char_count += len(text)
        newline_count = text.count("\n")
        if newline_count:
            self.line_count += newline_count
        elif text:
            # execd often delivers one logical line per SSE event without trailing \n.
            self.line_count += 1
        self.scan_head, self.scan_tail = append_stdout_scan_buffers(
            self.scan_head,
            self.scan_tail,
            text,
        )
        if not store:
            return
        if self.spill_mode:
            self._write_spill(text)
        elif self.char_count > self.inline_limit:
            self._promote_to_spill()
            self._write_spill(text)
        else:
            self.parts.append(text)

    def _join_parts(self, parts: list[str]) -> str:
        if not parts:
            return ""
        if self.line_join:
            return "\n".join(parts)
        return "".join(parts)

    def _promote_to_spill(self) -> None:
        fd, path = tempfile.mkstemp(prefix="execute-spill-", suffix=".txt")
        self._spill_path = path
        self._spill_writer = os.fdopen(fd, "wb")
        if self.parts:
            self._spill_writer.write(
                self._join_parts(self.parts).encode("utf-8", errors="replace")
            )
            self.parts = []

    def _write_spill(self, text: str) -> None:
        if self._spill_writer is None:
            fd, path = tempfile.mkstemp(prefix="execute-spill-", suffix=".txt")
            self._spill_path = path
            self._spill_writer = os.fdopen(fd, "wb")
        self._spill_writer.write(text.encode("utf-8", errors="replace"))

    def inline_text(self) -> str:
        return self._join_parts(self.parts)

    def read_spill_bytes(self) -> bytes:
        if self._spill_writer is not None:
            self._spill_writer.flush()
        if not self._spill_path:
            return b""
        with open(self._spill_path, "rb") as spill_file:
            return spill_file.read()

    def cleanup(self) -> None:
        if self._spill_writer is not None:
            self._spill_writer.close()
            self._spill_writer = None
        if self._spill_path and os.path.exists(self._spill_path):
            try:
                os.remove(self._spill_path)
            except OSError:
                logger.debug("failed to remove spill temp %s", self._spill_path)
        self._spill_path = None


def _text_preview_from_windows(
    head: str,
    tail: str,
    *,
    max_lines: int = 6,
    max_chars: int = 2000,
) -> str:
    head_lines = head.splitlines()
    tail_lines = tail.splitlines()
    if not head_lines and not tail_lines:
        return "<empty>"
    selected: list[str] = []
    if head_lines:
        selected.extend(head_lines[:max_lines])
    if tail_lines:
        if selected:
            selected.append("...")
        overlap = 0
        if head_lines and tail_lines:
            for index in range(1, min(len(head_lines), len(tail_lines)) + 1):
                if head_lines[-index:] == tail_lines[:index]:
                    overlap = index
        tail_slice = tail_lines[overlap:]
        if len(tail_slice) > max_lines:
            if not selected:
                selected.extend(tail_slice[:max_lines])
                selected.append("...")
            selected.extend(tail_slice[-max_lines:])
        else:
            selected.extend(tail_slice)
    preview = "\n".join(selected)
    if len(preview) > max_chars:
        preview = f"{preview[:max_chars].rstrip()}\n..."
    return preview


def _execute_output_features_from_windows(
    head: str,
    tail: str,
    *,
    byte_size: int,
    line_count: int | None = None,
) -> tuple[str, str]:
    """Classify large stdout using bounded head/tail windows only."""
    head_window = head[:STDOUT_SCAN_HEAD_CHARS]
    tail_window = tail[-STDOUT_SCAN_TAIL_CHARS:]
    stripped_head = head_window.strip()
    try:
        parsed = json.loads(stripped_head)
    except json.JSONDecodeError:
        parsed = None
    if parsed is not None:
        shape = json.dumps(_json_shape(parsed), ensure_ascii=False, indent=2)
        return "json", shape
    outline = _markdown_outline(head_window)
    if outline:
        return "markdown", outline
    sample = head_window + (
        tail_window if tail_window and tail_window not in head_window else ""
    )
    stripped_sample = sample.strip()
    if (
        is_probably_binary_output(stripped_sample)
        or stripped_sample.startswith("data:image/")
        or any(
            marker in sample
            for marker in ("iVBORw0KGgo", "/9j/", "R0lGOD", "UklGR")
        )
        or should_suppress_stdout_buffers(head_window, tail_window)
    ):
        return (
            "binary/base64",
            (
                "Large binary or base64-like output detected. Do not print the whole "
                "file back into the conversation; inspect metadata or write a script "
                "to extract only the required information."
            ),
        )
    count_label = line_count if line_count is not None else "unknown"
    return (
        "text",
        f"Line count: {count_label}\nPreview:\n"
        f"{_text_preview_from_windows(head_window, tail_window)}",
    )


def _json_shape(value: Any, *, depth: int = 0, max_depth: int = JSON_SHAPE_MAX_DEPTH) -> Any:
    if depth >= max_depth:
        return JSON_SHAPE_MAX_DEPTH_MARKER
    if isinstance(value, dict):
        shaped: dict[str, Any] = {}
        for index, (key, item) in enumerate(value.items()):
            if index >= 20:
                shaped["..."] = f"{len(value) - index} more keys"
                break
            shaped[str(key)] = _json_shape(item, depth=depth + 1, max_depth=max_depth)
        return shaped
    if isinstance(value, list):
        if not value:
            return "list[0]"
        samples = [_json_shape(item, depth=depth + 1, max_depth=max_depth) for item in value[:5]]
        return {
            "type": f"list[{len(value)}]",
            "items": samples,
            "sample_count": len(samples),
        }
    if isinstance(value, str) and len(value) <= JSON_SHAPE_INLINE_STRING_MAX_CHARS:
        return value
    if isinstance(value, str):
        return f"str[{len(value)}]"
    if value is None:
        return "null"
    return type(value).__name__


def _markdown_outline(text: str, *, max_headings: int = 40) -> str:
    headings: list[str] = []
    for line in text.splitlines():
        match = re.match(r"^(#{1,6})\s+(.+?)\s*$", line)
        if not match:
            continue
        level = len(match.group(1))
        title = match.group(2).strip()
        indent = "  " * (level - 1)
        headings.append(f"{indent}- {title}")
        if len(headings) >= max_headings:
            headings.append("- ...")
            break
    return "\n".join(headings)


def _text_preview(text: str, *, max_lines: int = 6, max_chars: int = 2000) -> str:
    lines = text.splitlines()
    if not lines:
        return "<empty>"
    selected = lines[:max_lines]
    if len(lines) > max_lines:
        selected.extend(["...", *lines[-max_lines:]])
    preview = "\n".join(selected)
    if len(preview) > max_chars:
        preview = f"{preview[:max_chars].rstrip()}\n..."
    return preview


def _execute_output_features(
    output: str,
    *,
    line_count: int | None = None,
) -> tuple[str, str]:
    if len(output) > STDOUT_SCAN_HEAD_CHARS:
        return _execute_output_features_from_windows(
            output[:STDOUT_SCAN_HEAD_CHARS],
            output[-STDOUT_SCAN_TAIL_CHARS:],
            byte_size=len(output.encode("utf-8", errors="replace")),
            line_count=line_count if line_count is not None else output.count("\n"),
        )
    stripped = output.strip()
    try:
        parsed = json.loads(stripped)
    except json.JSONDecodeError:
        parsed = None
    if parsed is not None:
        shape = json.dumps(_json_shape(parsed), ensure_ascii=False, indent=2)
        return "json", shape
    outline = _markdown_outline(output)
    if outline:
        return "markdown", outline
    if (
        is_probably_binary_output(stripped)
        or stripped.startswith("data:image/")
        or any(marker in stripped for marker in ("iVBORw0KGgo", "/9j/", "R0lGOD", "UklGR"))
    ):
        return (
            "binary/base64",
            (
                "Large binary or base64-like output detected. Do not print the whole "
                "file back into the conversation; inspect metadata or write a script "
                "to extract only the required information."
            ),
        )
    line_count = len(output.splitlines())
    return "text", f"Line count: {line_count}\nPreview:\n{_text_preview(output)}"


def _execute_output_summary(
    *,
    sandbox_path: str,
    byte_size: int,
    detected_type: str,
    feature_preview: str,
    exit_code: int,
    current_time_footer: str | None,
) -> str:
    lines = [
        "Execute output is too large and was saved to a file.",
        f"Path: {sandbox_path}",
        f"Size: {byte_size} bytes",
        f"Detected type: {detected_type}",
        "",
        "Suggested handling:",
        "- First inspect a small slice with read_file offset/limit or an execute script.",
        "- Do not print the whole file back into the conversation.",
        "- Write a small script to summarize, filter, or extract the needed fields.",
        "",
        "Structure preview:",
        feature_preview,
        "",
        f"Exit code: {exit_code}",
    ]
    if current_time_footer:
        lines.append(current_time_footer)
    return "\n".join(lines)


def _read_large_file_summary(
    *,
    file_path: str,
    content: str,
    encoding: str,
    offset: int,
    limit: int,
) -> str:
    byte_size = len(content.encode("utf-8", errors="replace"))
    if encoding != "utf-8":
        detected_type = "binary/base64"
        feature_preview = (
            "The read_file result is not UTF-8 text. Do not print the whole "
            "content back into the conversation. Use execute scripts or file "
            "metadata tools to inspect only the required parts."
        )
    else:
        detected_type, feature_preview = _execute_output_features(content)
    return "\n".join(
        [
            "Read file output is too large and was summarized.",
            f"Path: {file_path}",
            f"Returned size: {byte_size} bytes",
            f"Encoding: {encoding}",
            f"Detected type: {detected_type}",
            f"Read window: offset={offset}, limit={limit}",
            "",
            "Suggested handling:",
            "- Inspect a smaller slice with read_file offset/limit.",
            "- Do not print the whole file back into the conversation.",
            "- Write an execute script to summarize, filter, or extract the needed fields.",
            "",
            "Structure preview:",
            feature_preview,
        ]
    )


def _build_execute_capture_command(
    command: str,
    *,
    stdout_path: str,
    stderr_path: str,
    max_chars: int = MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    max_lines: int = EXECUTE_OUTPUT_PREVIEW_MAX_LINES,
) -> str:
    """Wrap a user command so full output lands in /tmp and only a preview streams."""
    payload = {
        "command": command,
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
        "max_chars": max_chars,
        "max_lines": max_lines,
        "meta_prefix": EXECUTE_OUTPUT_META_PREFIX,
    }
    payload_b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
    script = r'''
import base64
import json
import os
import selectors
import subprocess
import sys

cfg = json.loads(base64.b64decode("__PAYLOAD_B64__").decode("utf-8"))
stdout_path = cfg["stdout_path"]
stderr_path = cfg["stderr_path"]
os.makedirs(os.path.dirname(stdout_path) or ".", exist_ok=True)
os.makedirs(os.path.dirname(stderr_path) or ".", exist_ok=True)
max_chars = int(cfg["max_chars"])
max_lines = int(cfg["max_lines"])
preview_bytes = 0
preview_lines = 0
preview_truncated = False

proc = subprocess.Popen(
    cfg["command"],
    shell=True,
    executable="/bin/sh",
    stdout=subprocess.PIPE,
    stderr=subprocess.PIPE,
)
sel = selectors.DefaultSelector()
assert proc.stdout is not None
assert proc.stderr is not None
sel.register(proc.stdout, selectors.EVENT_READ, ("stdout", sys.stdout.buffer, stdout_path))
sel.register(proc.stderr, selectors.EVENT_READ, ("stderr", sys.stderr.buffer, stderr_path))

files = {
    "stdout": open(stdout_path, "wb"),
    "stderr": open(stderr_path, "wb"),
}
sizes = {"stdout": 0, "stderr": 0}
line_counts = {"stdout": 0, "stderr": 0}
try:
    while sel.get_map():
        for key, _ in sel.select():
            kind, target, path = key.data
            chunk = key.fileobj.read(4096)
            if not chunk:
                sel.unregister(key.fileobj)
                continue
            files[kind].write(chunk)
            sizes[kind] += len(chunk)
            newlines = chunk.count(b"\n")
            line_counts[kind] += newlines
            if not preview_truncated:
                remaining_chars = max_chars - preview_bytes
                remaining_lines = max_lines - preview_lines
                if remaining_chars > 0 and remaining_lines > 0:
                    allowed = chunk[:remaining_chars]
                    if allowed.count(b"\n") > remaining_lines:
                        parts = allowed.splitlines(keepends=True)
                        allowed = b"".join(parts[:remaining_lines])
                    if allowed:
                        target.write(allowed)
                        target.flush()
                        preview_bytes += len(allowed)
                        preview_lines += allowed.count(b"\n")
                if preview_bytes >= max_chars or preview_lines >= max_lines:
                    preview_truncated = True
                    notice = (
                        b"\n[execute output preview truncated; full output is being "
                        b"captured in /tmp for analysis]\n"
                    )
                    sys.stderr.buffer.write(notice)
                    sys.stderr.buffer.flush()
finally:
    for handle in files.values():
        handle.close()

exit_code = proc.wait()
meta = {
    "stdout_path": stdout_path,
    "stderr_path": stderr_path,
    "stdout_bytes": sizes["stdout"],
    "stderr_bytes": sizes["stderr"],
    "stdout_lines": line_counts["stdout"],
    "stderr_lines": line_counts["stderr"],
    "preview_truncated": preview_truncated
        or sizes["stdout"] + sizes["stderr"] > max_chars
        or line_counts["stdout"] + line_counts["stderr"] > max_lines,
    "exit_code": exit_code,
}
sys.stdout.write("\n" + cfg["meta_prefix"] + json.dumps(meta, ensure_ascii=False) + "\n")
sys.exit(exit_code)
'''.replace("__PAYLOAD_B64__", payload_b64)
    return f"python3 - <<'PY'\n{script}\nPY"


def _parse_execute_output_meta(text: str) -> dict[str, Any] | None:
    if not text.startswith(EXECUTE_OUTPUT_META_PREFIX):
        return None
    raw = text[len(EXECUTE_OUTPUT_META_PREFIX) :].strip()
    try:
        data = json.loads(raw)
    except json.JSONDecodeError:
        return None
    return data if isinstance(data, dict) else None


def _build_execute_managed_inline_command(
    command: str,
    *,
    stdout_path: str,
    stderr_path: str,
    max_chars: int = MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    max_lines: int = EXECUTE_OUTPUT_PREVIEW_MAX_LINES,
    max_preview_chars: int = 4000,
) -> str:
    """Run a command fully inside sandbox and return inline output or summary meta."""
    payload = {
        "command": command,
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
        "max_chars": max_chars,
        "max_lines": max_lines,
        "max_preview_chars": max_preview_chars,
        "meta_prefix": EXECUTE_OUTPUT_META_PREFIX,
    }
    payload_b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
    script = r'''
import base64
import json
import os
import re
import subprocess
import sys

cfg = json.loads(base64.b64decode("__PAYLOAD_B64__").decode("utf-8"))
stdout_path = cfg["stdout_path"]
stderr_path = cfg["stderr_path"]
max_chars = int(cfg["max_chars"])
max_lines = int(cfg["max_lines"])
max_preview_chars = int(cfg["max_preview_chars"])
os.makedirs(os.path.dirname(stdout_path) or ".", exist_ok=True)
os.makedirs(os.path.dirname(stderr_path) or ".", exist_ok=True)

with open(stdout_path, "wb") as stdout_fh, open(stderr_path, "wb") as stderr_fh:
    proc = subprocess.run(
        cfg["command"],
        shell=True,
        executable="/bin/sh",
        stdout=stdout_fh,
        stderr=stderr_fh,
        check=False,
    )
exit_code = proc.returncode

def file_size(path):
    try:
        return os.path.getsize(path)
    except FileNotFoundError:
        return 0

def count_lines(path):
    try:
        with open(path, "rb") as fh:
            return sum(chunk.count(b"\n") for chunk in iter(lambda: fh.read(1024 * 1024), b""))
    except FileNotFoundError:
        return 0

def read_bytes(path, limit=None):
    try:
        with open(path, "rb") as fh:
            return fh.read() if limit is None else fh.read(limit + 1)
    except FileNotFoundError:
        return b""

stdout_size = file_size(stdout_path)
stderr_size = file_size(stderr_path)
stdout_lines = count_lines(stdout_path)
stderr_lines = count_lines(stderr_path)
is_large = (
    stdout_size + stderr_size > max_chars
    or stdout_lines + stderr_lines > max_lines
)

def decode(data):
    return data.decode("utf-8", errors="replace")

def json_shape(value, depth=0, max_depth=5):
    if depth >= max_depth:
        return "max_json_depth_reached"
    if isinstance(value, dict):
        out = {}
        for idx, (key, item) in enumerate(value.items()):
            if idx >= 20:
                out["..."] = f"{len(value) - idx} more keys"
                break
            out[str(key)] = json_shape(item, depth + 1, max_depth)
        return out
    if isinstance(value, list):
        if not value:
            return "list[0]"
        samples = [json_shape(item, depth + 1, max_depth) for item in value[:5]]
        return {"type": f"list[{len(value)}]", "items": samples, "sample_count": len(samples)}
    if isinstance(value, str) and len(value) <= 60:
        return value
    if isinstance(value, str):
        return f"str[{len(value)}]"
    if value is None:
        return "null"
    return type(value).__name__

def markdown_outline(text, max_headings=40):
    headings = []
    for line in text.splitlines():
        match = re.match(r"^(#{1,6})\s+(.+?)\s*$", line)
        if not match:
            continue
        headings.append("  " * (len(match.group(1)) - 1) + "- " + match.group(2).strip())
        if len(headings) >= max_headings:
            headings.append("- ...")
            break
    return "\n".join(headings)

def text_preview(text, max_lines=6):
    lines = text.splitlines()
    if not lines:
        return "<empty>"
    selected = lines[:max_lines]
    if len(lines) > max_lines:
        selected.extend(["...", *lines[-max_lines:]])
    preview = "\n".join(selected)
    if len(preview) > max_preview_chars:
        preview = preview[:max_preview_chars].rstrip() + "\n..."
    return preview

def compact(text):
    return "".join(text.split())

def printable_ratio(text):
    if not text:
        return 1.0
    printable = 0
    for ch in text:
        if ch in "\n\r\t":
            printable += 1
        elif 32 <= ord(ch) <= 126:
            printable += 1
        elif ch.isprintable() and ch != "\ufffd":
            printable += 1
    return printable / len(text)

def has_binary_magic(text):
    sample = text[:512].encode("utf-8", errors="surrogateescape")
    if any(marker in sample for marker in (b"\x7fELF", b"\x89PNG\r\n", b"GIF87a", b"GIF89a", b"PK\x03\x04", b"%PDF")):
        return True
    head = text[:16]
    return "ELF" in head and printable_ratio(text[: min(len(text), 256)]) < 0.7

def is_probably_base64_output(text, min_chars=200):
    stripped = text.strip()
    if len(stripped) < min_chars:
        return False
    if stripped.startswith(("data:image/", "data:application/", "data:text/")):
        return True
    if any(marker in stripped for marker in ("iVBORw0KGgo", "/9j/", "R0lGOD", "UklGR", "SUVORK5CYII=")):
        return True
    if len(stripped.splitlines()) > 4:
        return False
    compacted = compact(stripped)
    if len(compacted) < min_chars:
        return False
    base64_chars = sum(ch.isalnum() or ch in "+/=" for ch in compacted)
    return base64_chars / len(compacted) >= 0.95

def is_probably_binary_output(text, min_chars=80):
    if not text:
        return False
    if has_binary_magic(text):
        return True
    if len(text) < min_chars:
        return False
    if text.count("\ufffd") / len(text) > 0.02:
        return True
    control_chars = sum(1 for ch in text if ord(ch) < 32 and ch not in "\n\r\t")
    if control_chars / len(text) > 0.05:
        return True
    return printable_ratio(text) < 0.78

if not is_large:
    stdout = decode(read_bytes(stdout_path))
    stderr = decode(read_bytes(stderr_path))
    for path in (stdout_path, stderr_path):
        try:
            os.remove(path)
        except FileNotFoundError:
            pass
    result = {
        "mode": "inline",
        "stdout": stdout,
        "stderr": stderr,
        "exit_code": exit_code,
        "stdout_bytes": stdout_size,
        "stderr_bytes": stderr_size,
        "stdout_lines": stdout_lines,
        "stderr_lines": stderr_lines,
    }
else:
    data = read_bytes(stdout_path, 8_000_000)
    content_truncated = len(data) > 8_000_000
    if content_truncated:
        data = data[:8_000_000]
    text = decode(data)
    stripped = text.strip()
    detected_type = "text"
    try:
        parsed = json.loads(stripped)
    except Exception:
        parsed = None
    if parsed is not None:
        detected_type = "json"
        feature_preview = json.dumps(json_shape(parsed), ensure_ascii=False, indent=2)
    else:
        outline = markdown_outline(text)
        if outline:
            detected_type = "markdown"
            feature_preview = outline
        elif is_probably_base64_output(stripped) or is_probably_binary_output(text):
            detected_type = "binary/base64"
            feature_preview = (
                "Output appears to contain binary or base64-like data. "
                "Do not print the whole file back into the conversation; "
                "inspect metadata or process only the required parts with a script."
            )
        else:
            feature_preview = f"Line count: {len(text.splitlines())}\nPreview:\n{text_preview(text)}"
    if stderr_size:
        feature_preview += f"\n\nstderr file: {stderr_path} ({stderr_size} bytes)"
    if content_truncated:
        feature_preview += "\n\nAnalysis read was capped; use scripts for full-file processing."
    result = {
        "mode": "summary",
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
        "stdout_size": stdout_size,
        "stderr_size": stderr_size,
        "stdout_lines": stdout_lines,
        "stderr_lines": stderr_lines,
        "detected_type": detected_type,
        "feature_preview": feature_preview,
        "exit_code": exit_code,
    }

sys.stdout.write(cfg["meta_prefix"] + json.dumps(result, ensure_ascii=False) + "\n")
sys.exit(exit_code)
'''.replace("__PAYLOAD_B64__", payload_b64)
    return f"python3 - <<'PY'\n{script}\nPY"


def _build_execute_managed_command(
    command: str,
    *,
    stdout_path: str,
    stderr_path: str,
    max_chars: int = MAX_EXECUTE_TOOL_OUTPUT_CHARS,
    max_lines: int = EXECUTE_OUTPUT_PREVIEW_MAX_LINES,
    max_preview_chars: int = 4000,
) -> str:
    """Build the command that invokes the managed execute sandbox script."""
    if os.environ.get("SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK", "").lower() in {
        "1",
        "true",
        "yes",
        "on",
    }:
        return _build_execute_managed_inline_command(
            command,
            stdout_path=stdout_path,
            stderr_path=stderr_path,
            max_chars=max_chars,
            max_lines=max_lines,
            max_preview_chars=max_preview_chars,
        )
    payload = {
        "command": command,
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
        "max_chars": max_chars,
        "max_lines": max_lines,
        "max_preview_chars": max_preview_chars,
        "meta_prefix": EXECUTE_OUTPUT_META_PREFIX,
    }
    payload_b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
    return f"python3 {shlex.quote(EXECUTE_MANAGED_SCRIPT)} {shlex.quote(payload_b64)}"


def _build_execute_analyzer_command(
    *,
    stdout_path: str,
    stderr_path: str,
    max_preview_chars: int = 4000,
) -> str:
    payload = {
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
        "max_preview_chars": max_preview_chars,
    }
    payload_b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
    script = r'''
import base64
import json
import os
import re

cfg = json.loads(base64.b64decode("__PAYLOAD_B64__").decode("utf-8"))
stdout_path = cfg["stdout_path"]
stderr_path = cfg["stderr_path"]
max_preview_chars = int(cfg["max_preview_chars"])

def read_text(path, limit=8_000_000):
    try:
        with open(path, "rb") as fh:
            data = fh.read(limit + 1)
    except FileNotFoundError:
        return "", 0, False
    truncated = len(data) > limit
    if truncated:
        data = data[:limit]
    return data.decode("utf-8", errors="replace"), os.path.getsize(path), truncated

def json_shape(value, depth=0, max_depth=5):
    if depth >= max_depth:
        return "max_json_depth_reached"
    if isinstance(value, dict):
        out = {}
        for idx, (key, item) in enumerate(value.items()):
            if idx >= 20:
                out["..."] = f"{len(value) - idx} more keys"
                break
            out[str(key)] = json_shape(item, depth + 1, max_depth)
        return out
    if isinstance(value, list):
        if not value:
            return "list[0]"
        samples = [json_shape(item, depth + 1, max_depth) for item in value[:5]]
        return {"type": f"list[{len(value)}]", "items": samples, "sample_count": len(samples)}
    if isinstance(value, str) and len(value) <= 60:
        return value
    if isinstance(value, str):
        return f"str[{len(value)}]"
    if value is None:
        return "null"
    return type(value).__name__

def markdown_outline(text, max_headings=40):
    headings = []
    for line in text.splitlines():
        match = re.match(r"^(#{1,6})\s+(.+?)\s*$", line)
        if not match:
            continue
        headings.append("  " * (len(match.group(1)) - 1) + "- " + match.group(2).strip())
        if len(headings) >= max_headings:
            headings.append("- ...")
            break
    return "\n".join(headings)

def text_preview(text, max_lines=6):
    lines = text.splitlines()
    if not lines:
        return "<empty>"
    selected = lines[:max_lines]
    if len(lines) > max_lines:
        selected.extend(["...", *lines[-max_lines:]])
    preview = "\n".join(selected)
    if len(preview) > max_preview_chars:
        preview = preview[:max_preview_chars].rstrip() + "\n..."
    return preview

def compact(text):
    return "".join(text.split())

def printable_ratio(text):
    if not text:
        return 1.0
    printable = 0
    for ch in text:
        if ch in "\n\r\t":
            printable += 1
        elif 32 <= ord(ch) <= 126:
            printable += 1
        elif ch.isprintable() and ch != "\ufffd":
            printable += 1
    return printable / len(text)

def has_binary_magic(text):
    sample = text[:512].encode("utf-8", errors="surrogateescape")
    if any(marker in sample for marker in (b"\x7fELF", b"\x89PNG\r\n", b"GIF87a", b"GIF89a", b"PK\x03\x04", b"%PDF")):
        return True
    head = text[:16]
    return "ELF" in head and printable_ratio(text[: min(len(text), 256)]) < 0.7

def is_probably_base64_output(text, min_chars=200):
    stripped = text.strip()
    if len(stripped) < min_chars:
        return False
    if stripped.startswith(("data:image/", "data:application/", "data:text/")):
        return True
    if any(marker in stripped for marker in ("iVBORw0KGgo", "/9j/", "R0lGOD", "UklGR", "SUVORK5CYII=")):
        return True
    if len(stripped.splitlines()) > 4:
        return False
    compacted = compact(stripped)
    if len(compacted) < min_chars:
        return False
    base64_chars = sum(ch.isalnum() or ch in "+/=" for ch in compacted)
    return base64_chars / len(compacted) >= 0.95

def is_probably_binary_output(text, min_chars=80):
    if not text:
        return False
    if has_binary_magic(text):
        return True
    if len(text) < min_chars:
        return False
    if text.count("\ufffd") / len(text) > 0.02:
        return True
    control_chars = sum(1 for ch in text if ord(ch) < 32 and ch not in "\n\r\t")
    if control_chars / len(text) > 0.05:
        return True
    return printable_ratio(text) < 0.78

text, stdout_size, content_truncated = read_text(stdout_path)
_stderr_text, stderr_size, _stderr_truncated = read_text(stderr_path, limit=200_000)
stripped = text.strip()
detected_type = "text"
try:
    parsed = json.loads(stripped)
except Exception:
    parsed = None
if parsed is not None:
    detected_type = "json"
    feature_preview = json.dumps(json_shape(parsed), ensure_ascii=False, indent=2)
else:
    outline = markdown_outline(text)
    if outline:
        detected_type = "markdown"
        feature_preview = outline
    elif is_probably_base64_output(stripped) or is_probably_binary_output(text):
        detected_type = "binary/base64"
        feature_preview = (
            "Output appears to contain binary or base64-like data. "
            "Do not print the whole file back into the conversation; "
            "inspect metadata or process only the required parts with a script."
        )
    else:
        feature_preview = f"Line count: {len(text.splitlines())}\nPreview:\n{text_preview(text)}"
if stderr_size:
    feature_preview += f"\n\nstderr file: {stderr_path} ({stderr_size} bytes)"
if content_truncated:
    feature_preview += "\n\nAnalysis read was capped; use scripts for full-file processing."
print(json.dumps({
    "detected_type": detected_type,
    "feature_preview": feature_preview,
    "stdout_size": stdout_size,
    "stderr_size": stderr_size,
}, ensure_ascii=False))
'''.replace("__PAYLOAD_B64__", payload_b64)
    return f"python3 - <<'PY'\n{script}\nPY"


def _build_execute_read_and_cleanup_command(
    *,
    stdout_path: str,
    stderr_path: str,
) -> str:
    payload = {
        "stdout_path": stdout_path,
        "stderr_path": stderr_path,
    }
    payload_b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
    script = r'''
import base64
import json
import os
import sys

cfg = json.loads(base64.b64decode("__PAYLOAD_B64__").decode("utf-8"))
stdout_path = cfg["stdout_path"]
stderr_path = cfg["stderr_path"]

def read_bytes(path):
    try:
        with open(path, "rb") as fh:
            return fh.read()
    except FileNotFoundError:
        return b""

stdout = read_bytes(stdout_path)
stderr = read_bytes(stderr_path)
for path in (stdout_path, stderr_path):
    try:
        os.remove(path)
    except FileNotFoundError:
        pass
sys.stdout.write(json.dumps({
    "stdout": stdout.decode("utf-8", errors="replace"),
    "stderr": stderr.decode("utf-8", errors="replace"),
}, ensure_ascii=False))
'''.replace("__PAYLOAD_B64__", payload_b64)
    return f"python3 - <<'PY'\n{script}\nPY"


def build_proot_unset_env_args() -> str:
    """Return ``env -u`` flags that strip deployment ``SANDBOX_*`` variables."""
    unset_names = ("LD_PRELOAD", *PROOT_HIDDEN_SANDBOX_ENV_NAMES)
    return " ".join(f"-u {name}" for name in unset_names)


def build_proot_env_prefix(
    user_id: str | None = None,
    *,
    users_root: str = DEFAULT_USERS_ROOT,
    user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
) -> str:
    """Build proot ``env`` prefix for a sandboxed command.

    With ``user_id``, ``HOME`` is ``/workspace`` (bind from ``.../users/{uid}/files``)
    and ``TMPDIR`` is ``/tmp`` (bind from ``.../tmp/{uid}``). Do not set ``TMPDIR`` to
    the host tmp path: ``/var/node/tmp`` is hidden and writes would land under
    ``/var/empty/tmp``.

    Inherited ``SANDBOX_*`` deployment variables are unset so agent commands cannot
    read host layout configuration from the execd process environment.
    """
    unset_args = build_proot_unset_env_args()
    if user_id:
        workspace = DEFAULT_WORKSPACE_MOUNT
        return (
            f"env {unset_args} "
            f"HOME={shlex.quote(workspace)} "
            "TMPDIR=/tmp "
            f"XDG_CACHE_HOME={shlex.quote(f'{workspace}/.cache')} "
            f"XDG_CONFIG_HOME={shlex.quote(f'{workspace}/.config')} "
            f"XDG_DATA_HOME={shlex.quote(f'{workspace}/.local/share')} "
        )
    users = users_root.rstrip("/") or DEFAULT_USERS_ROOT
    tmp_root = user_tmp_root.rstrip("/") or DEFAULT_USER_TMP_ROOT
    return (
        f"env {unset_args} "
        f"HOME={shlex.quote(users)} "
        f"TMPDIR={shlex.quote(tmp_root)} "
        f"XDG_CACHE_HOME={shlex.quote(f'{users}/.cache')} "
        f"XDG_CONFIG_HOME={shlex.quote(f'{users}/.config')} "
        f"XDG_DATA_HOME={shlex.quote(f'{users}/.local/share')} "
    )
_PROOT_BASE_ARGS = (
    "proot "
    "-r / "
    "-b /dev "
    f"-b {shlex.quote(DEFAULT_PROC_HIDE_MOUNT)}:/proc "
    "-b /sys "
)
_PROOT_LEGACY_TMP_BIND = "-b /tmp "

# Legacy Python upload template removed; use _iter_shell_upload_commands for proot parity.
# Keep each printf argument well below ARG_MAX (large skill tar uploads are chunked).
_SHELL_UPLOAD_B64_CHUNK_CHARS = 32_000
# Python ``os.*`` inside proot. ``execute("ls …")`` and ``ls`` tool must see the
# same bind-mounted view of ``/app/skills`` and user workspaces.
_SHELL_LS_ERR = "__LS_ERR__"
_SHELL_READ_ERR = "__READ_ERR__"
_SHELL_READ_TEXT = "__READ_TEXT__"
_SHELL_READ_B64 = "__READ_B64__"
_GLOB_MATCH_FLAGS = wcglob.BRACE | wcglob.GLOBSTAR | wcglob.EXTMATCH
GLOB_MAX_MATCHES = int(os.environ.get("GLOB_MAX_MATCHES", "2000"))
GLOB_MAX_LS_CALLS = int(os.environ.get("GLOB_MAX_LS_CALLS", "120"))
GREP_MAX_MATCHES = int(os.environ.get("GREP_MAX_MATCHES", "2000"))
GREP_TIMEOUT_SECONDS = float(os.environ.get("GREP_TIMEOUT_SECONDS", "10"))
_GLOB_SKIP_DIR_NAMES = frozenset({"node_modules", "__pycache__", ".git"})


def _shell_ls_command(path: str) -> str:
    """List one directory via ``find`` (same namespace as interactive ``ls``)."""
    quoted = shlex.quote(path)
    return (
        f"if [ ! -e {quoted} ]; then printf '%s:%s\\n' '{_SHELL_LS_ERR}' path_not_found; "
        f"elif [ ! -d {quoted} ]; then printf '%s:%s\\n' '{_SHELL_LS_ERR}' not_a_directory; "
        f"else find {quoted} -mindepth 1 -maxdepth 1 -printf '%p\\t%y\\n' 2>/dev/null; fi"
    )


def _parse_shell_ls_output(path: str, output: str) -> LsResult:
    text = (output or "").strip()
    if not text:
        return LsResult(entries=[])
    file_infos: list[FileInfo] = []
    for line in text.splitlines():
        if line.startswith(f"{_SHELL_LS_ERR}:"):
            error_code = line.split(":", 1)[1].strip()
            return LsResult(entries=None, error=f"Path '{path}': {error_code}")
        if "\t" not in line:
            continue
        entry_path, kind = line.split("\t", 1)
        file_infos.append(
            {
                "path": entry_path,
                "is_dir": kind == "d",
            }
        )
    return LsResult(entries=file_infos)


def _is_literal_glob_segment(segment: str) -> bool:
    return bool(segment) and not any(char in segment for char in "*?[")


_GLOB_LEADING_DIR_RE = re.compile(r"^\*\*/([^*?\[/]+)(?:/(?:\*\*|\*)|$)")


def _glob_leading_directory(pattern: str) -> str | None:
    stripped = pattern.strip()
    # ``**/daily_guide.py`` is a recursive filename glob, not ``**/daily_guide.py/**``.
    if _is_recursive_literal_filename_glob(stripped):
        return None
    match = _GLOB_LEADING_DIR_RE.match(stripped)
    if not match:
        return None
    segment = match.group(1)
    return segment if _is_literal_glob_segment(segment) else None


def _normalize_glob_root(path: str) -> str:
    """Map legacy ``/app`` glob roots to ``/app/skills``."""
    normalized = _normalize_glob_search_path(path)
    if normalized == "/app":
        return DEFAULT_SKILLS_ROOT.rstrip("/")
    return normalized


def _glob_effective_search_bases(search_paths: Sequence[str]) -> list[str]:
    """Normalize glob roots to the directories agents actually search."""
    return [_normalize_glob_root(path) for path in search_paths]


def _is_broad_extension_glob_pattern(pattern: str) -> bool:
    """Return True for filename-only extension globs such as ``**/*.xlsx``."""
    stripped = pattern.strip()
    bare = _glob_bare_pattern(stripped)
    if not bare.startswith("*") or "." not in bare:
        return False
    if "/" not in bare:
        return True
    for part in PurePosixPath(bare).parts[:-1]:
        if _is_literal_glob_segment(part):
            return False
    return True


def _is_recursive_literal_filename_glob(pattern: str) -> bool:
    """Return True for patterns such as ``**/daily_guide.py``."""
    stripped = pattern.strip()
    if not stripped.startswith("**/"):
        return False
    bare = stripped[3:]
    if not bare or "/" in bare:
        return False
    return not any(char in bare for char in "*?[")


def _glob_should_use_find(pattern: str) -> bool:
    """Return True when a single ``find -name`` is enough."""
    return _is_broad_extension_glob_pattern(pattern) or _is_recursive_literal_filename_glob(
        pattern
    )


def _glob_find_name_arg(pattern: str) -> str:
    """Build the ``find -name`` argument for find-friendly globs."""
    stripped = pattern.strip()
    if _is_recursive_literal_filename_glob(stripped):
        return stripped[3:]
    return _glob_bare_pattern(stripped)


def _clamp_broad_glob_roots(search_paths: Sequence[str]) -> list[str]:
    """Keep broad extension globs inside ``/app/skills`` and ``/workspace``."""
    canonical = list(GLOB_CANONICAL_ROOTS)
    if not search_paths:
        return canonical
    clamped: list[str] = []
    for raw in search_paths:
        norm = _normalize_glob_root(raw)
        if norm in GLOB_CANONICAL_ROOTS:
            if norm not in clamped:
                clamped.append(norm)
            continue
        if any(norm.startswith(f"{root}/") for root in GLOB_CANONICAL_ROOTS):
            if norm not in clamped:
                clamped.append(norm)
    if not clamped:
        return canonical
    return clamped


def _narrow_glob_search_paths(pattern: str, search_paths: Sequence[str]) -> list[str]:
    segment = _glob_leading_directory(pattern)
    if segment is None:
        return list(search_paths)
    narrowed: list[str] = []
    skills_root = DEFAULT_SKILLS_ROOT.rstrip("/")
    for base in search_paths:
        base_norm = base.rstrip("/")
        if segment == "skills" and (
            base_norm == skills_root or base_norm.endswith("/skills")
        ):
            narrowed.append(base_norm)
            continue
        narrowed.append(f"{base_norm}/{segment}")
    seen: set[str] = set()
    unique: list[str] = []
    for item in narrowed:
        if item not in seen:
            seen.add(item)
            unique.append(item)
    return unique


def _adapt_glob_pattern_for_search_roots(
    pattern: str,
    search_paths: Sequence[str],
) -> str:
    segment = _glob_leading_directory(pattern)
    if segment is None or not search_paths:
        return pattern
    for search_path in search_paths:
        root_name = search_path.rstrip("/").split("/")[-1]
        if root_name != segment:
            return pattern
    stripped = pattern.strip()
    suffix = stripped[3 + len(segment) :]
    if suffix.startswith("/"):
        suffix = suffix[1:]
    if suffix in {"**", "*", ""}:
        return "**/*" if suffix == "**" else "*"
    return suffix or "**/*"


def _prepare_glob_query(
    pattern: str,
    search_paths: Sequence[str],
) -> tuple[list[str], str]:
    effective = _glob_effective_search_bases(search_paths)
    narrowed = _narrow_glob_search_paths(pattern, effective)
    if _glob_should_use_find(pattern):
        narrowed = _clamp_broad_glob_roots(narrowed)
    adapted = _adapt_glob_pattern_for_search_roots(pattern, narrowed)
    return narrowed, adapted


def _glob_bare_pattern(pattern: str) -> str:
    stripped = pattern.strip()
    if stripped.startswith("**/"):
        return stripped[3:]
    return stripped


def _glob_skip_dir_name(name: str) -> bool:
    if name.startswith("."):
        return True
    return name in _GLOB_SKIP_DIR_NAMES


def _glob_should_skip_path(path: str) -> bool:
    """Skip hidden dirs and known cache folders such as ``__pycache__``."""
    return any(_glob_skip_dir_name(part) for part in PurePosixPath(path.strip("/")).parts)


def _glob_should_skip_entry(pattern: str, entry_path: str) -> bool:
    """Skip paths that should not participate in a glob walk or match."""
    if _glob_should_skip_path(entry_path):
        return True
    if not _glob_should_use_find(pattern):
        return False
    norm = entry_path.rstrip("/")
    workspace_root = DEFAULT_WORKSPACE_MOUNT.rstrip("/")
    # Skill scripts live under /app/skills; avoid duplicating that tree from /workspace/skills.
    return norm == f"{workspace_root}/skills" or norm.startswith(f"{workspace_root}/skills/")


def _glob_requires_full_dir_walk(pattern: str) -> bool:
    """Return True when the pattern may match files in arbitrary subdirectories."""
    stripped = pattern.strip()
    if stripped.startswith("**/"):
        return True
    if stripped in {"**/*", "*", "**"}:
        return True
    if stripped.endswith("/**") or stripped.endswith("/*"):
        return True
    bare = _glob_bare_pattern(stripped)
    if "/" in bare:
        return True
    # Filename patterns such as ``*.md`` must walk all non-skipped directories.
    return bare.startswith("*") and "." in bare


def _glob_should_recurse_into_dir(pattern: str, dir_name: str) -> bool:
    if _glob_skip_dir_name(dir_name):
        return False
    if _glob_requires_full_dir_walk(pattern):
        return True
    bare = _glob_bare_pattern(pattern.strip())
    if not any(char in bare for char in "*?["):
        return dir_name == bare
    return wcglob.globmatch(dir_name, bare, flags=_GLOB_MATCH_FLAGS)


def _glob_entry_matches_pattern(
    pattern: str,
    *,
    search_root: str,
    entry_path: str,
) -> bool:
    root = search_root.rstrip("/")
    path = entry_path.rstrip("/")
    if root and not path.startswith(root):
        return False
    rel = path[len(root) :].lstrip("/") if root else path.lstrip("/")
    if not rel:
        return False
    if wcglob.globmatch(rel, pattern, flags=_GLOB_MATCH_FLAGS):
        return True
    if wcglob.globmatch(path, pattern, flags=_GLOB_MATCH_FLAGS):
        return True
    bare = _glob_bare_pattern(pattern)
    if bare == pattern:
        return False
    if wcglob.globmatch(PurePosixPath(rel).name, bare, flags=_GLOB_MATCH_FLAGS):
        return True
    return any(
        wcglob.globmatch(part, bare, flags=_GLOB_MATCH_FLAGS)
        for part in PurePosixPath(rel).parts
    )


def _should_skip_workspace_skills_in_broad_glob(
    search_roots: Sequence[str],
    pattern: str,
) -> bool:
    if not _glob_should_use_find(pattern):
        return False
    workspace_root = DEFAULT_WORKSPACE_MOUNT.rstrip("/")
    return any(
        root.rstrip("/") == workspace_root or root.startswith(f"{workspace_root}/")
        for root in search_roots
    )


def _shell_broad_extension_glob_command(
    search_roots: Sequence[str],
    pattern: str,
    *,
    max_matches: int = GLOB_MAX_MATCHES,
) -> str:
    """Build one ``find`` command for filename-oriented recursive globs."""
    name_pattern = _glob_find_name_arg(pattern)
    quoted_roots = " ".join(shlex.quote(root) for root in search_roots)
    quoted_name = shlex.quote(name_pattern)
    excludes = [
        "! -path '*/.*/*'",
        "! -path '*/__pycache__/*'",
        "! -path '*/node_modules/*'",
        "! -path '*/.git/*'",
    ]
    if _should_skip_workspace_skills_in_broad_glob(search_roots, pattern):
        ws_skills = shlex.quote(f"{DEFAULT_WORKSPACE_MOUNT.rstrip('/')}/skills/*")
        excludes.append(f"! -path {ws_skills}")
    exclude_clause = " ".join(excludes)
    return (
        f"find {quoted_roots} -type f -name {quoted_name} "
        f"{exclude_clause} -print 2>/dev/null | head -n {max_matches}"
    )


def _parse_find_glob_output(output: str) -> list[FileInfo]:
    matches: list[FileInfo] = []
    for line in (output or "").splitlines():
        path = line.strip()
        if not path or path == "<no output>":
            continue
        matches.append({"path": path, "is_dir": False})
    matches.sort(key=lambda item: str(item.get("path", "")))
    return matches


def _glob_collect_via_find(
    execute_func: Callable[[str], ExecuteResponse],
    search_roots: Sequence[str],
    pattern: str,
) -> GlobResult:
    """Run a single ``find`` for broad extension globs (one sandbox round-trip)."""
    if not search_roots:
        return GlobResult(matches=[])
    cmd = _shell_broad_extension_glob_command(search_roots, pattern)
    result = execute_func(cmd)
    if result.exit_code not in (0, None):
        detail = (result.output or "").strip() or f"exit code {result.exit_code}"
        return GlobResult(matches=None, error=detail)
    return GlobResult(matches=_parse_find_glob_output(result.output or ""))


def _glob_collect_via_ls(
    ls_func: Callable[[str], LsResult],
    search_roots: Sequence[str],
    pattern: str,
    *,
    max_matches: int = GLOB_MAX_MATCHES,
    max_ls_calls: int = GLOB_MAX_LS_CALLS,
) -> GlobResult:
    """Walk directories with ``ls`` and filter entries by glob pattern."""
    matches: list[FileInfo] = []
    seen_paths: set[str] = set()
    ls_calls = 0
    for root in search_roots:
        search_root = root.rstrip("/") or "/"
        stack = [search_root]
        while stack:
            if len(matches) >= max_matches or ls_calls >= max_ls_calls:
                return GlobResult(matches=matches)
            current = stack.pop()
            result = ls_func(current)
            ls_calls += 1
            if result.error:
                if current == search_root:
                    continue
                continue
            for entry in result.entries or []:
                entry_path = str(entry.get("path", ""))
                if not entry_path or entry_path in seen_paths:
                    continue
                if _glob_should_skip_entry(pattern, entry_path):
                    continue
                is_dir = bool(entry.get("is_dir"))
                if _glob_entry_matches_pattern(
                    pattern,
                    search_root=search_root,
                    entry_path=entry_path,
                ):
                    seen_paths.add(entry_path)
                    matches.append({"path": entry_path, "is_dir": is_dir})
                if is_dir:
                    dir_name = PurePosixPath(entry_path).name
                    if _glob_should_recurse_into_dir(pattern, dir_name):
                        stack.append(entry_path.rstrip("/"))
    matches.sort(key=lambda item: str(item.get("path", "")))
    return GlobResult(matches=matches)


def _normalize_glob_search_path(path: str) -> str:
    return (path or "/").rstrip("/") or "/"


def _is_glob_search_path_allowed(path: str) -> bool:
    normalized = _normalize_glob_search_path(path)
    if normalized in {"/", "/app"}:
        return True
    return any(
        normalized == root or normalized.startswith(f"{root}/")
        for root in GLOB_CANONICAL_ROOTS
    )


def _resolve_glob_search_paths(path: str) -> tuple[list[str], str | None]:
    normalized = _normalize_glob_search_path(path)
    if normalized == "/":
        return list(GLOB_CANONICAL_ROOTS), None
    if normalized == "/app":
        return [DEFAULT_SKILLS_ROOT.rstrip("/")], None
    if not _is_glob_search_path_allowed(normalized):
        roots = " and ".join(GLOB_CANONICAL_ROOTS)
        return [], f"Path '{path}': glob is limited to {roots}"
    return [_normalize_glob_root(normalized)], None


def _should_skip_workspace_skills_in_grep(search_roots: Sequence[str]) -> bool:
    workspace_root = DEFAULT_WORKSPACE_MOUNT.rstrip("/")
    return any(
        root.rstrip("/") == workspace_root or root.startswith(f"{workspace_root}/")
        for root in search_roots
    )


def _grep_include_arg(glob_filter: str | None) -> str:
    """Build ``grep --include`` for simple filename globs such as ``*.py``."""
    if not glob_filter:
        return ""
    stripped = glob_filter.strip()
    if stripped.startswith("**/"):
        stripped = stripped[3:]
    if not stripped or "/" in stripped:
        return ""
    return f"--include={shlex.quote(stripped)}"


def _shell_grep_command(
    pattern: str,
    search_roots: Sequence[str],
    *,
    glob_filter: str | None = None,
    max_matches: int = GREP_MAX_MATCHES,
) -> str:
    """Build one ``find | xargs grep`` command scoped to canonical sandbox roots.

    When ``glob_filter`` is omitted, every regular file under the roots is searched
    (``.md``, ``.json``, ``.html``, ``.py``, etc.). ``--include`` is added only when
    the caller passes a simple filename glob such as ``*.py``.
    """
    quoted_roots = " ".join(shlex.quote(root) for root in search_roots)
    excludes = [
        "! -path '*/.*/*'",
        "! -path '*/__pycache__/*'",
        "! -path '*/node_modules/*'",
        "! -path '*/.git/*'",
    ]
    if _should_skip_workspace_skills_in_grep(search_roots):
        ws_skills = shlex.quote(f"{DEFAULT_WORKSPACE_MOUNT.rstrip('/')}/skills/*")
        excludes.append(f"! -path {ws_skills}")
    exclude_clause = " ".join(excludes)
    include_clause = _grep_include_arg(glob_filter)
    pattern_quoted = shlex.quote(pattern)
    include_prefix = f"{include_clause} " if include_clause else ""
    return (
        f"find {quoted_roots} -type f {exclude_clause} -print0 2>/dev/null | "
        f"xargs -0 -r grep -HnFZ {include_prefix}-e {pattern_quoted} -- 2>/dev/null | "
        f"head -n {max_matches}"
    )


def _parse_grep_shell_output(output: str, context_path: str | None) -> GrepResult:
    text = (output or "").strip()
    if text == "<no output>":
        return GrepResult(matches=[])
    if not text:
        return GrepResult(matches=[])
    matches: list[dict[str, Any]] = []
    parse_error: str | None = None
    for line in text.splitlines():
        try:
            file_path, rest = line.split("\0", 1)
            line_num_str, match_text = rest.split(":", 1)
            matches.append(
                {
                    "path": file_path,
                    "line": int(line_num_str),
                    "text": match_text,
                }
            )
        except ValueError:
            parse_error = line
    if parse_error is not None and not matches:
        label = context_path or "/"
        return GrepResult(error=f"Path '{label}': {parse_error}")
    return GrepResult(matches=matches)


def _grep_collect_via_shell(
    execute_func: Callable[[str], ExecuteResponse],
    pattern: str,
    search_roots: Sequence[str],
    glob_filter: str | None,
) -> GrepResult:
    if not search_roots:
        return GrepResult(matches=[])
    cmd = _shell_grep_command(search_roots=search_roots, pattern=pattern, glob_filter=glob_filter)
    result = execute_func(cmd)
    if result.exit_code not in (0, None):
        detail = (result.output or "").strip() or f"exit code {result.exit_code}"
        return GrepResult(matches=None, error=detail)
    return _parse_grep_shell_output(result.output or "", search_roots[0] if len(search_roots) == 1 else "/")


def _resolve_grep_search_paths(path: str) -> tuple[list[str], str | None]:
    search_paths, error = _resolve_glob_search_paths(path)
    if error:
        error = error.replace("glob is limited to", "grep is limited to")
    return search_paths, error


def _shell_read_command(file_path: str, offset: int, limit: int) -> str:
    """Read a file page via ``sed`` for text or ``base64`` for binary.

    Text-suffix paths never take the base64 branch: invalid UTF-8 / binary
    bytes become ``non_utf8_text`` so the agent gets a no-retry intercept.
    """
    quoted = shlex.quote(file_path)
    start = int(offset) + 1
    end = int(offset) + int(limit)
    if is_text_read_suffix(file_path):
        # grep -I treats many non-UTF-8 streams as text; require a real UTF-8 decode.
        text_ok = (
            f"LC_ALL=C grep -Iq . {quoted} 2>/dev/null "
            f"&& python3 -c 'import sys; open(sys.argv[1], \"rb\").read().decode(\"utf-8\")' "
            f"{quoted} 2>/dev/null"
        )
        fail_branch = f"printf '%s:%s\\n' '{_SHELL_READ_ERR}' non_utf8_text; "
    else:
        text_ok = f"LC_ALL=C grep -Iq . {quoted} 2>/dev/null"
        fail_branch = (
            f"printf '%s\\n' '{_SHELL_READ_B64}'; "
            f"(base64 -w 0 {quoted} 2>/dev/null || base64 {quoted} | tr -d '\\n'); "
        )
    return (
        f"if [ ! -e {quoted} ]; then printf '%s:%s\\n' '{_SHELL_READ_ERR}' file_not_found; "
        f"elif [ -d {quoted} ]; then printf '%s:%s\\n' '{_SHELL_READ_ERR}' not_a_file; "
        f"elif [ ! -r {quoted} ]; then printf '%s:%s\\n' '{_SHELL_READ_ERR}' permission_denied; "
        f"elif [ ! -s {quoted} ]; then printf '%s\\n' '{_SHELL_READ_TEXT}'; "
        f"printf '%s\\n' 'System reminder: File exists but has empty contents'; "
        f"elif {text_ok}; then "
        f"printf '%s\\n' '{_SHELL_READ_TEXT}'; sed -n '{start},{end}p' {quoted}; "
        f"else {fail_branch}"
        f"fi"
    )


def _parse_shell_read_output(file_path: str, output: str) -> ReadResult:
    text = output or ""
    if text.startswith(f"{_SHELL_READ_ERR}:"):
        error_code = text.split(":", 1)[1].strip().splitlines()[0]
        if error_code == "non_utf8_text":
            return ReadResult(error=format_non_utf8_text_read_intercepted_error(file_path))
        return ReadResult(error=f"File '{file_path}': {error_code}")
    if text.startswith(_SHELL_READ_TEXT):
        content = text[len(_SHELL_READ_TEXT) :]
        if content.startswith("\n"):
            content = content[1:]
        if content.endswith("\n"):
            content = content[:-1]
        return ReadResult(file_data={"content": content, "encoding": "utf-8"})
    if text.startswith(_SHELL_READ_B64):
        payload = text[len(_SHELL_READ_B64) :].lstrip("\n").strip()
        return ReadResult(file_data={"content": payload, "encoding": "base64"})
    detail = text[:200] if text else "(empty)"
    return ReadResult(error=f"File '{file_path}': unexpected server response: {detail}")


_READONLY_FS_RE = re.compile(
    r"Read-only file system:\s*(?P<path>'(?:[^'\\]|\\.)*'|\"(?:[^\"\\]|\\.)*\")",
    re.IGNORECASE,
)


def format_readonly_filesystem_error(path: str) -> str:
    """Return a short read-only filesystem error for model-facing tool output."""
    return f"Error: Read-only file system: '{path}'"


def skills_readonly_in_execution_sandbox() -> bool:
    """Return whether Agent writes under ``/app/skills`` should be gated."""
    raw = os.environ.get("SANDBOX_SKILLS_READONLY", "")
    if not raw.strip():
        return False
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def is_platform_skills_path(path: str) -> bool:
    """Return whether ``path`` is under the platform skills root."""
    normalized = path.rstrip("/") or path
    root = DEFAULT_SKILLS_ROOT.rstrip("/")
    return normalized == root or normalized.startswith(f"{root}/")


def deny_readonly_skills_write(
    path: str,
    *,
    skills_writable: bool | None = None,
) -> str | None:
    """Return a read-only error when writing under ``/app/skills`` is forbidden.

    When ``skills_writable`` is provided, it reflects the actual sandbox mount
    (deploy execd is writable; agent execd may be read-only). When omitted,
    falls back to the ``SANDBOX_SKILLS_READONLY`` env gate only.
    """
    if not is_platform_skills_path(path):
        return None
    if skills_writable is True:
        return None
    if skills_writable is False:
        return format_readonly_filesystem_error(path)
    if skills_readonly_in_execution_sandbox():
        return format_readonly_filesystem_error(path)
    return None


def normalize_filesystem_operation_error(error: str, file_path: str) -> str:
    """Collapse sandbox traceback noise into a short I/O error when possible."""
    if not error:
        return error
    detail = error
    for marker in ("unexpected server response: ", "permission_denied: "):
        idx = error.find(marker)
        if idx >= 0:
            detail = error[idx + len(marker) :]
            break
    match = _READONLY_FS_RE.search(detail)
    if match:
        path = match.group("path").strip("'\"")
        return format_readonly_filesystem_error(path)
    if "Read-only file system" in detail:
        return format_readonly_filesystem_error(file_path)
    return error


def _shell_upload_decode_command(staging_b64_path: str, target_path: str) -> str:
    quoted_staging = shlex.quote(staging_b64_path)
    quoted_target = shlex.quote(target_path)
    return (
        f"(base64 -d {quoted_staging} 2>/dev/null || base64 -D < {quoted_staging})"
        f" > {quoted_target} && rm -f {quoted_staging}"
    )


def _shell_upload_command(path: str, content_b64: str) -> str:
    """Build a single-shot upload command (small payloads only)."""
    quoted_path = shlex.quote(path)
    quoted_b64 = shlex.quote(content_b64)
    return (
        f"mkdir -p $(dirname {quoted_path}) && "
        f"printf '%s' {quoted_b64} | (base64 -d 2>/dev/null || base64 -D) > {quoted_path}"
    )


def _iter_shell_upload_commands(path: str, content_b64: str) -> Iterator[tuple[str, str | None]]:
    """Yield shell upload steps as ``(command, staging_b64_path)`` pairs.

    Large base64 payloads are appended in chunks to avoid ``argument list too long``.
    """
    quoted_path = shlex.quote(path)
    if len(content_b64) <= _SHELL_UPLOAD_B64_CHUNK_CHARS:
        yield _shell_upload_command(path, content_b64), None
        return

    staging_b64_path = f"{path}.b64part-{uuid.uuid4().hex[:12]}"
    quoted_staging = shlex.quote(staging_b64_path)
    yield (
        f"mkdir -p $(dirname {quoted_path}) && :> {quoted_staging}",
        staging_b64_path,
    )
    for offset in range(0, len(content_b64), _SHELL_UPLOAD_B64_CHUNK_CHARS):
        chunk = content_b64[offset : offset + _SHELL_UPLOAD_B64_CHUNK_CHARS]
        yield (
            f"printf '%s' {shlex.quote(chunk)} >> {quoted_staging}",
            staging_b64_path,
        )
    yield _shell_upload_decode_command(staging_b64_path, path), staging_b64_path


def _shell_download_command(path: str) -> str:
    quoted = shlex.quote(path)
    return (
        f"if [ ! -e {quoted} ]; then echo '{{\"error\":\"file_not_found\"}}'; "
        f"elif [ -d {quoted} ]; then echo '{{\"error\":\"is_directory\"}}'; "
        f"elif [ ! -r {quoted} ]; then echo '{{\"error\":\"permission_denied\"}}'; "
        f"else (base64 -w 0 {quoted} 2>/dev/null || base64 {quoted} | tr -d '\\n'); fi"
    )


def format_sandbox_unavailable_message(
    *,
    base_url: str,
    reason: str,
    detail: str = "",
) -> str:
    """Build a fatal, model-facing sandbox connectivity error."""
    endpoint = f"{base_url.rstrip('/')}/command"
    lines = [
        f"{SANDBOX_UNAVAILABLE_MARKER}: Sandbox service is not reachable.",
        f"endpoint: {endpoint}",
        f"reason: {reason}",
    ]
    if detail:
        lines.append(f"detail: {detail}")
    lines.extend(
        [
            "action: Stop immediately. Do NOT retry execute, read, write, or other sandbox tools.",
            "action: Report this failure to the user and end the task.",
            f"hint: Start the sandbox service and verify SANDBOX_BASE_URL (current: {base_url}).",
        ]
    )
    return "\n".join(lines)


def is_sandbox_unavailable_message(content: str) -> bool:
    """Return True when tool/backend output indicates sandbox connectivity failure."""
    return SANDBOX_UNAVAILABLE_MARKER in content


def _validate_user_id(user_id: str) -> str:
    if not user_id or user_id in {".", ".."}:
        msg = f"invalid user_id: {user_id!r}"
        raise ValueError(msg)
    if "/" in user_id or ":" in user_id or " " in user_id or ".." in user_id:
        msg = f"user_id must not contain '/', ':', spaces, or '..': {user_id!r}"
        raise ValueError(msg)
    return user_id


def _validate_skill_folder_name(name: str) -> str:
    if not name or name in {".", ".."}:
        msg = f"invalid skill folder name: {name!r}"
        raise ValueError(msg)
    if "/" in name or ":" in name or " " in name:
        msg = f"skill folder name must not contain '/', ':', or spaces: {name!r}"
        raise ValueError(msg)
    return name


def node_home_from_users_root(users_root: str) -> str:
    """Derive sandbox node home from ``.../users`` (default ``/var/node``)."""
    path = users_root.rstrip("/")
    if path.endswith("/users"):
        parent = path[: -len("/users")]
        return parent or DEFAULT_NODE_HOME
    return DEFAULT_NODE_HOME


def user_workspace_paths(
    user_id: str,
    *,
    users_root: str = DEFAULT_USERS_ROOT,
    user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
) -> tuple[str, str]:
    """Return host paths for a user's ``files`` and per-user ``tmp`` directories."""
    uid = _validate_user_id(user_id)
    users = users_root.rstrip("/") or DEFAULT_USERS_ROOT
    tmp_root = user_tmp_root.rstrip("/") or DEFAULT_USER_TMP_ROOT
    return f"{users}/{uid}/files", f"{tmp_root}/{uid}"


def build_ensure_user_dirs_command(
    user_id: str,
    *,
    users_root: str = DEFAULT_USERS_ROOT,
    user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
) -> str:
    """Build ``mkdir -p`` for this user's ``files`` and ``tmp`` only (no overwrite)."""
    files_path, tmp_path = user_workspace_paths(
        user_id,
        users_root=users_root,
        user_tmp_root=user_tmp_root,
    )
    quoted = f"{shlex.quote(files_path)} {shlex.quote(tmp_path)}"
    return f"mkdir -p {quoted}"


def build_proot_user_bind_args(
    user_id: str,
    *,
    users_root: str = DEFAULT_USERS_ROOT,
    user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
    users_hide_mount: str = DEFAULT_USERS_HIDE_MOUNT,
    tmp_hide_mount: str = DEFAULT_TMP_HIDE_MOUNT,
) -> str:
    """Hide ``users``/``tmp`` trees, then bind this user's ``files`` → ``/workspace`` and ``tmp`` → ``/tmp``.

    Use dedicated hide mounts (e.g. ``/var/empty/users``, ``/var/empty/tmp``), not the
    same path for both; sharing one empty dir across binds can leak names under
    ``users_root`` when skill whitelist binds are enabled.
    """
    files_path, tmp_path = user_workspace_paths(
        user_id,
        users_root=users_root,
        user_tmp_root=user_tmp_root,
    )
    users_root_path = users_root.rstrip("/") or DEFAULT_USERS_ROOT
    tmp_root_path = user_tmp_root.rstrip("/") or DEFAULT_USER_TMP_ROOT
    users_hide = shlex.quote(users_hide_mount)
    tmp_hide = shlex.quote(tmp_hide_mount)
    workspace = DEFAULT_WORKSPACE_MOUNT
    return (
        f"-b {users_hide}:{shlex.quote(users_root_path)} "
        f"-b {shlex.quote(files_path)}:{shlex.quote(workspace)} "
        f"-b {tmp_hide}:{shlex.quote(tmp_root_path)} "
        f"-b {shlex.quote(tmp_path)}:/tmp "
    )


def build_proot_skill_bind_args(
    visible_skills: Sequence[str],
    *,
    private_skill_owners: Mapping[str, str] | None = None,
    skills_root: str = DEFAULT_SKILLS_ROOT,
    skills_hide_mount: str = DEFAULT_SKILLS_HIDE_MOUNT,
) -> str:
    """Hide ``skills_root`` then bind each whitelisted skill folder back in.

    ``visible_skills`` are logical skill names. For ``owner_type=2`` skills,
    ``private_skill_owners`` maps logical name to ``owner_id``; the physical
    folder ``{owner_id}_{name}`` is bound to ``/app/skills/{name}``.

    ``skills_hide_mount`` should be a dedicated empty dir (e.g. ``/var/empty/skills``),
    separate from user/tmp hide mounts.
    """
    root = skills_root.rstrip("/") or "/"
    hide = shlex.quote(skills_hide_mount)
    root_q = shlex.quote(root)
    owners = private_skill_owners or {}
    parts = [f"-b {hide}:{root_q} "]
    for raw_name in visible_skills:
        logical_name = _validate_skill_folder_name(raw_name)
        owner_id = owners.get(logical_name)
        if owner_id:
            source_path = f"{root}/{owner_id}_{logical_name}"
        else:
            source_path = f"{root}/{logical_name}"
        target_path = f"{root}/{logical_name}"
        parts.append(f"-b {shlex.quote(f'{source_path}:{target_path}')} ")
    return "".join(parts)


def wrap_command_in_proot(
    command: str,
    visible_skills: Sequence[str] = (),
    *,
    user_id: str | None = None,
    private_skill_owners: Mapping[str, str] | None = None,
    users_root: str = DEFAULT_USERS_ROOT,
    user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
    skills_root: str = DEFAULT_SKILLS_ROOT,
    skills_hide_mount: str = DEFAULT_SKILLS_HIDE_MOUNT,
    users_hide_mount: str = DEFAULT_USERS_HIDE_MOUNT,
    tmp_hide_mount: str = DEFAULT_TMP_HIDE_MOUNT,
    shell: str = PROOT_SHELL,
) -> str:
    """Wrap a user shell command for execution inside the proot sandbox."""
    if not command or not isinstance(command, str):
        msg = "command must be a non-empty string"
        raise ValueError(msg)
    skill_binds = build_proot_skill_bind_args(
        visible_skills,
        private_skill_owners=private_skill_owners,
        skills_root=skills_root,
        skills_hide_mount=skills_hide_mount,
    )
    env_prefix = build_proot_env_prefix(
        user_id,
        users_root=users_root,
        user_tmp_root=user_tmp_root,
    )
    if user_id:
        user_binds = build_proot_user_bind_args(
            user_id,
            users_root=users_root,
            user_tmp_root=user_tmp_root,
            users_hide_mount=users_hide_mount,
            tmp_hide_mount=tmp_hide_mount,
        )
        tmp_bind = ""
        workspace = DEFAULT_WORKSPACE_MOUNT
        inner = (
            f"mkdir -p {shlex.quote(workspace + '/.cache')} "
            f"{shlex.quote(workspace + '/.config')} "
            f"{shlex.quote(workspace + '/.local/share')} "
            "2>/dev/null; "
            f"cd {shlex.quote(workspace)} && {command}"
        )
    else:
        user_binds = ""
        tmp_bind = _PROOT_LEGACY_TMP_BIND
        users = users_root.rstrip("/") or DEFAULT_USERS_ROOT
        inner = (
            f"mkdir -p {shlex.quote(users + '/.cache')} "
            f"{shlex.quote(users + '/.config')} "
            f"{shlex.quote(users + '/.local/share')} "
            "2>/dev/null; "
            f"cd {shlex.quote(users)} && {command}"
        )
    return (
        f"{env_prefix}"
        f"{_PROOT_BASE_ARGS}"
        f"{tmp_bind}"
        f"{user_binds}"
        f"{skill_binds}"
        f"{shell} -c {shlex.quote(inner)}"
    )


def _finalize_sandbox_read_result(
    file_path: str,
    parsed: ReadResult,
    *,
    offset: int,
    limit: int,
) -> ReadResult:
    """Apply size/base64 guards after a successful shell read parse.

    deepagents turns ``encoding=base64`` into multimodal ``type=file`` blocks,
    which vLLM rejects. Intercept non-image base64 reads as plain errors.
    Text-suffix + non-UTF-8 uses a dedicated no-retry message.
    """
    if parsed.file_data is None:
        return parsed
    content = parsed.file_data.get("content", "")
    encoding = parsed.file_data.get("encoding", "utf-8")
    if str(encoding) == "base64" and should_intercept_base64_read(file_path):
        return ReadResult(error=format_intercepted_binary_read_error(file_path))
    if isinstance(content, str) and len(content) > MAX_EXECUTE_TOOL_OUTPUT_CHARS:
        summary = _read_large_file_summary(
            file_path=file_path,
            content=content,
            encoding=str(encoding),
            offset=offset,
            limit=limit,
        )
        file_data = dict(parsed.file_data)
        file_data["content"] = summary
        file_data["encoding"] = "utf-8"
        return ReadResult(file_data=file_data)
    return parsed


class LocalCommandSandbox(BaseSandbox):
    """Sandbox backend that executes commands via a local HTTP /command API."""

    def __init__(
        self,
        *,
        base_url: str = DEFAULT_BASE_URL,
        access_token: str | None = None,
        default_timeout: int = DEFAULT_EXECUTE_TIMEOUT,
        sandbox_id: str | None = None,
        user_id: str | None = None,
        stream_output: bool = False,
        output_writer: Callable[[str], None] | None = None,
        stderr_writer: Callable[[str], None] | None = None,
        allow_overwrite: bool = True,
        envs: Mapping[str, str] | None = None,
        stream_log: StreamLog | None = None,
        enable_proot: bool = False,
        visible_skills: Sequence[str] = (),
        skills_root: str = DEFAULT_SKILLS_ROOT,
        skills_hide_mount: str = DEFAULT_SKILLS_HIDE_MOUNT,
        users_hide_mount: str = DEFAULT_USERS_HIDE_MOUNT,
        tmp_hide_mount: str = DEFAULT_TMP_HIDE_MOUNT,
        users_root: str = DEFAULT_USERS_ROOT,
        user_tmp_root: str = DEFAULT_USER_TMP_ROOT,
    ) -> None:
        """Initialize the local command sandbox backend.

        Args:
            base_url: Sandbox gateway base URL (without trailing slash).
            access_token: Value for the ``X-EXECD-ACCESS-TOKEN`` header. Falls back to
                ``SANDBOX_ACCESS_TOKEN`` env var, then ``dev``.
            default_timeout: Default command timeout in seconds.
            sandbox_id: Optional stable backend identifier.
            user_id: Default user for ``/command`` payload when no request context is set.
            stream_output: Print sandbox stdout/stderr as command events arrive.
            output_writer: Callable for stdout chunks when ``stream_output`` is enabled.
                Defaults to tagged ``[stdout]`` events via ``StreamLog``.
            stderr_writer: Callable for stderr chunks when ``stream_output`` is enabled.
                Defaults to tagged ``[stderr]`` events via ``StreamLog``.
            allow_overwrite: When ``True`` (default), ``write()`` overwrites
                existing files. When ``False``, matches ``BaseSandbox`` and
                rejects writes to existing paths.
            envs: Default environment variables injected into every command via
                the sandbox ``/command`` API ``envs`` field. Stateless ``/command``
                calls do not persist ``export`` across executions; use this or
                ``execute(..., envs=...)`` instead.
            stream_log: Optional shared ``StreamLog`` for stdout/stderr/debug events.
            enable_proot: When ``True``, wrap every ``execute()`` command with the
                proot sandbox template (env prefix, base bind mounts, skill visibility).
            visible_skills: Skill folder names under ``skills_root`` to expose inside
                proot (e.g. ``["fast-search"]``). The skills root is hidden first, then
                each listed folder is bind-mounted back in.
            skills_root: Container path for the skills tree (default ``/app/skills``).
            skills_hide_mount: Empty dir bound over ``skills_root`` (default
                ``/var/empty/skills``).
            users_hide_mount: Empty dir bound over ``users_root`` (default
                ``/var/empty/users``).
            tmp_hide_mount: Empty dir bound over ``user_tmp_root`` (default
                ``/var/empty/tmp``).
            users_root: Host path for per-user ``files`` (default ``/var/node/users``).
            user_tmp_root: Host path for per-user tmp dirs (default ``/var/node/tmp``).
        """
        if default_timeout <= 0:
            msg = f"default_timeout must be positive, got {default_timeout}"
            raise ValueError(msg)

        self._base_url = base_url.rstrip("/")
        self._access_token = access_token or os.environ.get(
            "SANDBOX_ACCESS_TOKEN",
            DEFAULT_ACCESS_TOKEN,
        )
        self._default_timeout = default_timeout
        self._user_id = user_id
        self._stream_output = stream_output
        self._stream_log = stream_log or StreamLog()
        self._output_writer = output_writer or (
            lambda text: self._stream_log.chunk("stdout", text)
        )
        self._stderr_writer = stderr_writer or (
            lambda text: self._stream_log.chunk("stderr", text)
        )
        self._allow_overwrite = allow_overwrite
        self._envs: dict[str, str] = dict(envs or {})
        self._unavailable_message: str | None = None
        self._enable_proot = enable_proot
        self._visible_skills = tuple(
            _validate_skill_folder_name(name) for name in visible_skills
        )
        self._skills_root = skills_root
        self._skills_hide_mount = skills_hide_mount
        self._users_hide_mount = users_hide_mount
        self._tmp_hide_mount = tmp_hide_mount
        self._users_root = users_root
        self._user_tmp_root = user_tmp_root
        self._ensured_user_ids: set[str] = set()
        self._suppress_execute_time_footer = False
        self._suppress_execute_output_spill = False
        self._structured_backend_call = False
        self._platform_skills_writable: bool | None = None
        # execd may split stdout across multiple SSE chunks. Join with newlines
        # for command output so shell-read sentinel lines remain parseable.
        self._stdout_line_join = True

        if sandbox_id is not None:
            self._sandbox_id = sandbox_id
        else:
            parsed = urlparse(self._base_url)
            host = parsed.netloc or parsed.path
            self._sandbox_id = f"local-command-{host}"

    @property
    def id(self) -> str:
        """Unique identifier for this sandbox backend instance."""
        return self._sandbox_id

    @property
    def envs(self) -> dict[str, str]:
        """Copy of default environment variables injected into each command."""
        return dict(self._envs)

    def set_envs(self, envs: Mapping[str, str], *, merge: bool = True) -> None:
        """Set or update default environment variables for subsequent commands."""
        if merge:
            self._envs.update(envs)
        else:
            self._envs = dict(envs)

    @property
    def enable_proot(self) -> bool:
        """Whether ``execute()`` wraps commands in the proot sandbox template."""
        return self._enable_proot

    @property
    def visible_skills(self) -> tuple[str, ...]:
        """Skill folder names exposed inside the proot sandbox."""
        return self._visible_skills

    def set_visible_skills(self, visible_skills: Sequence[str]) -> None:
        """Deprecated: use ``agent_request_scope`` or ``execute(visible_skills=...)``."""
        self._visible_skills = tuple(
            _validate_skill_folder_name(name) for name in visible_skills
        )

    def set_stream_log(self, stream_log: StreamLog) -> None:
        """Deprecated: use ``agent_request_scope(..., stream_log=...)``."""
        self._stream_log = stream_log
        if self._stream_output:
            self._output_writer = lambda text: stream_log.write_execute_output(
                text, kind="stdout"
            )
            self._stderr_writer = lambda text: stream_log.write_execute_output(
                text, kind="stderr"
            )

    def _active_stream_log(self) -> StreamLog:
        return get_request_stream_log() or self._stream_log

    def _execute_time_footer_enabled(self, *, should_stream: bool) -> bool:
        return should_stream and not self._suppress_execute_time_footer

    def _execute_capture_enabled(self, *, user_id: str | None) -> bool:
        return (
            self._enable_proot
            and user_id is not None
            and not self._suppress_execute_output_spill
            and execute_managed_enabled_from_environment()
        )

    def _analyze_captured_execute_output(
        self,
        meta: dict[str, Any],
        *,
        user_id: str,
        current_time_footer: str | None,
    ) -> str | None:
        stdout_path = meta.get("stdout_path")
        stderr_path = meta.get("stderr_path")
        if not isinstance(stdout_path, str) or not isinstance(stderr_path, str):
            return None
        cmd = _build_execute_analyzer_command(
            stdout_path=stdout_path,
            stderr_path=stderr_path,
        )
        result = self._run_structured_backend_call(
            lambda: self.execute(
                cmd,
                stream=False,
                visible_skills=(),
                user_id=user_id,
            )
        )
        if result.exit_code != 0:
            logger.warning(
                "execute output analyzer failed stdout_path=%s exit=%s output=%s",
                stdout_path,
                result.exit_code,
                (result.output or "")[:300],
            )
            return None
        try:
            analysis = json.loads(result.output.strip())
        except json.JSONDecodeError:
            logger.warning(
                "execute output analyzer returned invalid json stdout_path=%s output=%s",
                stdout_path,
                (result.output or "")[:300],
            )
            return None
        if not isinstance(analysis, dict):
            return None
        detected_type = str(analysis.get("detected_type") or "text")
        feature_preview = str(analysis.get("feature_preview") or "")
        stdout_size = int(analysis.get("stdout_size") or meta.get("stdout_bytes") or 0)
        stderr_size = int(analysis.get("stderr_size") or meta.get("stderr_bytes") or 0)
        byte_size = stdout_size + stderr_size
        return _execute_output_summary(
            sandbox_path=stdout_path,
            byte_size=byte_size,
            detected_type=detected_type,
            feature_preview=feature_preview,
            exit_code=int(meta.get("exit_code") or 0),
            current_time_footer=current_time_footer,
        )

    def _read_and_cleanup_captured_execute_output(
        self,
        meta: dict[str, Any],
        *,
        user_id: str,
    ) -> tuple[str, str] | None:
        stdout_path = meta.get("stdout_path")
        stderr_path = meta.get("stderr_path")
        if not isinstance(stdout_path, str) or not isinstance(stderr_path, str):
            return None
        cmd = _build_execute_read_and_cleanup_command(
            stdout_path=stdout_path,
            stderr_path=stderr_path,
        )
        result = self._run_structured_backend_call(
            lambda: self.execute(
                cmd,
                stream=False,
                visible_skills=(),
                user_id=user_id,
            )
        )
        if result.exit_code != 0:
            logger.warning(
                "execute output cleanup read failed stdout_path=%s exit=%s output=%s",
                stdout_path,
                result.exit_code,
                (result.output or "")[:300],
            )
            return None
        try:
            data = json.loads(result.output.strip())
        except json.JSONDecodeError:
            return None
        if not isinstance(data, dict):
            return None
        stdout = data.get("stdout")
        stderr = data.get("stderr")
        if not isinstance(stdout, str) or not isinstance(stderr, str):
            return None
        return stdout, stderr

    def _prepare_execute_tool_output(
        self,
        output: str,
        *,
        user_id: str | None,
        exit_code: int,
        current_time_footer: str | None,
        spill_bytes: bytes | None = None,
        scan_head: str = "",
        scan_tail: str = "",
        line_count: int | None = None,
    ) -> tuple[str, bool]:
        """Return model-facing execute output, spilling large content into /tmp."""
        spill_data = spill_bytes
        if spill_data is None and len(output) > MAX_EXECUTE_TOOL_OUTPUT_CHARS:
            spill_data = output.encode("utf-8", errors="replace")
        if spill_data is None:
            if len(output) <= MAX_EXECUTE_TOOL_OUTPUT_CHARS:
                return output, False
            spill_data = output.encode("utf-8", errors="replace")
        byte_size = len(spill_data)
        if byte_size <= MAX_EXECUTE_TOOL_OUTPUT_CHARS and spill_bytes is None:
            return output, False
        if self._suppress_execute_output_spill:
            return output, False
        if user_id is None:
            return truncate_execute_tool_output(output), True

        filename = (
            f"{EXECUTE_OUTPUT_SPILL_PREFIX}-"
            f"{datetime.now().strftime('%Y%m%d-%H%M%S')}-"
            f"{uuid.uuid4().hex[:8]}.txt"
        )
        sandbox_path = f"/tmp/{filename}"
        if not self._spill_execute_output_to_sandbox(
            sandbox_path,
            spill_data,
            user_id=user_id,
        ):
            logger.warning(
                "execute output spill failed path=%s; falling back to truncation",
                sandbox_path,
            )
            return truncate_execute_tool_output(output), True
        if spill_bytes is not None or byte_size > STDOUT_SCAN_HEAD_CHARS:
            detected_type, feature_preview = _execute_output_features_from_windows(
                scan_head,
                scan_tail,
                byte_size=byte_size,
                line_count=line_count,
            )
        else:
            detected_type, feature_preview = _execute_output_features(
                output,
                line_count=line_count,
            )
        summary = _execute_output_summary(
            sandbox_path=sandbox_path,
            byte_size=byte_size,
            detected_type=detected_type,
            feature_preview=feature_preview,
            exit_code=exit_code,
            current_time_footer=current_time_footer,
        )
        return summary, True

    def _execute_shell_upload(
        self,
        path: str,
        content_b64: str,
        *,
        visible_skills: Sequence[str] = (),
        user_id: str | None = None,
    ) -> ExecuteResponse:
        """Write base64-encoded bytes to ``path`` via one or more sandbox commands."""
        last_result = ExecuteResponse(output="", exit_code=1, truncated=False)
        for cmd, staging_b64_path in _iter_shell_upload_commands(path, content_b64):
            last_result = self._run_structured_backend_call(
                lambda command=cmd: self.execute(
                    command,
                    stream=False,
                    visible_skills=visible_skills,
                    user_id=user_id,
                )
            )
            if last_result.exit_code != 0:
                if staging_b64_path is not None:
                    cleanup_cmd = f"rm -f {shlex.quote(staging_b64_path)}"
                    self._run_structured_backend_call(
                        lambda: self.execute(
                            cleanup_cmd,
                            stream=False,
                            visible_skills=visible_skills,
                            user_id=user_id,
                        )
                    )
                break
        return last_result

    def _spill_execute_output_to_sandbox(
        self,
        sandbox_path: str,
        data: bytes,
        *,
        user_id: str,
    ) -> bool:
        """Write a large execute output file through the sandbox/proot itself."""
        content_b64 = base64.b64encode(data).decode("ascii")
        result = self._execute_shell_upload(
            sandbox_path,
            content_b64,
            visible_skills=(),
            user_id=user_id,
        )
        if result.exit_code == 0:
            return True
        logger.warning(
            "execute output spill command failed path=%s exit=%s output=%s",
            sandbox_path,
            result.exit_code,
            (result.output or "")[:300],
        )
        return False

    def _run_structured_backend_call(
        self,
        func: Callable[[], Any],
        *,
        stdout_line_join: bool = True,
    ) -> Any:
        """Run read/grep/glob internals without execute-only stream annotations."""
        previous_footer = self._suppress_execute_time_footer
        previous_spill = self._suppress_execute_output_spill
        previous_stream = self._stream_output
        previous_stdout_join = self._stdout_line_join
        previous_structured = self._structured_backend_call
        self._suppress_execute_time_footer = True
        self._suppress_execute_output_spill = True
        self._stream_output = False
        self._stdout_line_join = stdout_line_join
        self._structured_backend_call = True
        try:
            return func()
        finally:
            self._structured_backend_call = previous_structured
            self._stdout_line_join = previous_stdout_join
            self._stream_output = previous_stream
            self._suppress_execute_output_spill = previous_spill
            self._suppress_execute_time_footer = previous_footer

    def _stream_writers(
        self,
        stream_log: StreamLog,
    ) -> tuple[Callable[[str], None], Callable[[str], None]]:
        if self._stream_output:
            return (
                lambda text: stream_log.write_execute_output(text, kind="stdout"),
                lambda text: stream_log.write_execute_output(text, kind="stderr"),
            )
        return self._output_writer, self._stderr_writer

    def _resolve_visible_skills(
        self,
        visible_skills: Sequence[str] | None,
    ) -> tuple[str, ...]:
        if visible_skills is not None:
            return tuple(
                _validate_skill_folder_name(name) for name in visible_skills
            )
        scope = get_agent_request_scope()
        if scope is not None:
            return scope.visible_skills_for_execute()
        return self._visible_skills

    def _resolve_user_id(self, user_id: str | None) -> str | None:
        if user_id is not None:
            return _validate_user_id(user_id)
        scope = get_agent_request_scope()
        if scope is not None and scope.user_id:
            return _validate_user_id(scope.user_id)
        return self._user_id

    def _resolve_private_skill_owners(
        self,
    ) -> dict[str, str]:
        scope = get_agent_request_scope()
        if scope is not None:
            return scope.private_skill_owner_map()
        return {}

    def _wrap_command(
        self,
        command: str,
        *,
        visible_skills: Sequence[str] | None = None,
        user_id: str | None = None,
    ) -> str:
        if not self._enable_proot:
            return command
        skills = self._resolve_visible_skills(visible_skills)
        effective_user = self._resolve_user_id(user_id)
        return wrap_command_in_proot(
            command,
            skills,
            user_id=effective_user,
            private_skill_owners=self._resolve_private_skill_owners(),
            skills_root=self._skills_root,
            skills_hide_mount=self._skills_hide_mount,
            users_hide_mount=self._users_hide_mount,
            tmp_hide_mount=self._tmp_hide_mount,
        )

    @property
    def unavailable_message(self) -> str | None:
        """Fatal connectivity error message when sandbox is marked unavailable."""
        return self._unavailable_message

    def probe(self, *, connect_timeout: float = SANDBOX_PROBE_CONNECT_TIMEOUT) -> str | None:
        """Check sandbox connectivity. Returns error message or ``None`` if reachable."""
        if self._unavailable_message is not None:
            return self._unavailable_message

        headers = {
            EXECD_ACCESS_TOKEN_HEADER: self._access_token,
            "Content-Type": "application/json",
        }
        payload = {
            "command": "true",
            "timeout": 5000,
        }
        url = f"{self._base_url}/command"
        try:
            timeout = httpx.Timeout(connect=connect_timeout, read=connect_timeout + 5, write=5.0, pool=5.0)
            with httpx.Client(timeout=timeout) as client:
                with client.stream("POST", url, headers=headers, json=payload) as response:
                    if response.status_code >= 500:
                        body = response.read().decode("utf-8", errors="replace")
                        message = format_sandbox_unavailable_message(
                            base_url=self._base_url,
                            reason=f"HTTP {response.status_code}",
                            detail=body[:300] or response.reason_phrase,
                        )
                        self._unavailable_message = message
                        return message
                    if response.status_code >= 400:
                        body = response.read().decode("utf-8", errors="replace")
                        return format_sandbox_unavailable_message(
                            base_url=self._base_url,
                            reason=f"HTTP {response.status_code}",
                            detail=body[:300] or response.reason_phrase,
                        )
                    next(response.iter_lines(), None)
        except httpx.HTTPError as exc:
            message = format_sandbox_unavailable_message(
                base_url=self._base_url,
                reason=type(exc).__name__,
                detail=str(exc) or "connection failed",
            )
            self._unavailable_message = message
            return message

        return None

    def _mark_unavailable(
        self,
        *,
        reason: str,
        detail: str = "",
        stream: bool,
    ) -> ExecuteResponse:
        message = format_sandbox_unavailable_message(
            base_url=self._base_url,
            reason=reason,
            detail=detail,
        )
        self._unavailable_message = message
        if stream:
            self._stderr_writer(f"{message}\n")
        return ExecuteResponse(
            output=message,
            exit_code=SANDBOX_UNAVAILABLE_EXIT_CODE,
            truncated=False,
        )

    def _unavailable_response(self, *, stream: bool) -> ExecuteResponse:
        message = self._unavailable_message or format_sandbox_unavailable_message(
            base_url=self._base_url,
            reason="unknown",
            detail="sandbox marked unavailable",
        )
        if stream:
            self._stderr_writer(f"{message}\n")
        return ExecuteResponse(
            output=message,
            exit_code=SANDBOX_UNAVAILABLE_EXIT_CODE,
            truncated=False,
        )

    def platform_skills_writable(self) -> bool:
        """Probe whether ``/app/skills`` is writable in this sandbox (cached).

        Deploy execd mounts skills read-write; the agent execution sandbox may
        mount the same path read-only. Prefer the live mount state over the
        ``SANDBOX_SKILLS_READONLY`` env flag alone.
        """
        if self._platform_skills_writable is not None:
            return self._platform_skills_writable
        root = self._skills_root.rstrip("/") or DEFAULT_SKILLS_ROOT
        cmd = (
            f"mkdir -p {shlex.quote(root)} >/dev/null 2>&1; "
            f"test -w {shlex.quote(root)}"
        )
        result = self._execute_plain(cmd, timeout=min(10, ENSURE_DIRS_TIMEOUT))
        self._platform_skills_writable = result.exit_code == 0
        return self._platform_skills_writable

    def deny_readonly_skills_write(self, path: str) -> str | None:
        """Reject writes under platform skills when the mount is read-only."""
        if not is_platform_skills_path(path):
            return None
        if not skills_readonly_in_execution_sandbox():
            return None
        return deny_readonly_skills_write(
            path,
            skills_writable=self.platform_skills_writable(),
        )

    def write(self, file_path: str, content: str) -> WriteResult:
        """Write a file, overwriting when ``allow_overwrite`` is enabled."""
        deny = self.deny_readonly_skills_write(file_path)
        if deny:
            return WriteResult(error=deny)

        if not self._allow_overwrite:
            return super().write(file_path, content)

        if not file_path.startswith("/"):
            return WriteResult(error=f"Invalid path '{file_path}': must be absolute")

        responses = self.upload_files([(file_path, content.encode("utf-8"))])
        if not responses:
            return WriteResult(error=f"Failed to write file '{file_path}': no response")

        response = responses[0]
        if response.error:
            normalized = normalize_filesystem_operation_error(response.error, file_path)
            if normalized != response.error:
                return WriteResult(error=normalized)
            return WriteResult(error=f"Failed to write file '{file_path}': {response.error}")

        return WriteResult(path=file_path)

    def edit(
        self,
        file_path: str,
        old_string: str,
        new_string: str,
        replace_all: bool = False,
    ) -> EditResult:
        """Edit a file without execute-only stream annotations on JSON stdout."""
        deny = self.deny_readonly_skills_write(file_path)
        if deny:
            return EditResult(error=deny)

        def run_edit() -> EditResult:
            result = BaseSandbox.edit(
                self,
                file_path,
                old_string,
                new_string,
                replace_all=replace_all,
            )
            if result.error:
                normalized = normalize_filesystem_operation_error(result.error, file_path)
                if normalized != result.error:
                    return EditResult(
                        error=normalized,
                        path=result.path,
                        occurrences=result.occurrences,
                    )
            return result

        return self._run_structured_backend_call(run_edit)

    def _execute_plain(
        self,
        command: str,
        *,
        timeout: int = ENSURE_DIRS_TIMEOUT,
    ) -> ExecuteResponse:
        """Run a command on execd without proot and without SSE execute streaming."""
        if self._unavailable_message is not None:
            return self._unavailable_response(stream=False)

        payload: dict[str, Any] = {
            "command": command,
            "timeout": timeout * SANDBOX_TIMEOUT_UNIT_MS,
        }
        merged_envs = self._merge_envs(None)
        if merged_envs:
            payload["envs"] = merged_envs

        headers = {
            EXECD_ACCESS_TOKEN_HEADER: self._access_token,
            "Content-Type": "application/json",
        }
        stdout_parts: list[str] = []
        stderr_parts: list[str] = []
        exit_code: int | None = None
        request_timeout = httpx.Timeout(
            connect=10.0,
            read=float(timeout + 30),
            write=10.0,
            pool=10.0,
        )

        try:
            with httpx.Client(timeout=request_timeout) as client:
                with client.stream(
                    "POST",
                    f"{self._base_url}/command",
                    headers=headers,
                    json=payload,
                ) as response:
                    if response.status_code >= 400:
                        body = response.read().decode("utf-8", errors="replace")
                        detail = body[:500] or response.reason_phrase
                        if response.status_code >= 500:
                            return self._mark_unavailable(
                                reason=f"HTTP {response.status_code}",
                                detail=detail,
                                stream=False,
                            )
                        return ExecuteResponse(
                            output=(
                                f"Error: Sandbox HTTP {response.status_code} at "
                                f"{self._base_url}/command: {detail}"
                            ),
                            exit_code=1,
                            truncated=False,
                        )

                    for line in response.iter_lines():
                        if not line:
                            continue
                        event = self._parse_event_line(line)
                        if event is None:
                            continue
                        event_type = event.get("type")
                        text = event.get("text")
                        if event_type == "stdout" and isinstance(text, str):
                            stdout_parts.append(text)
                        elif event_type == "stderr" and isinstance(text, str):
                            stderr_parts.append(text)
                        elif event_type == "execution_complete":
                            exit_code = 0
                        elif event_type == "error":
                            exit_code = 1

        except httpx.HTTPError as exc:
            return self._mark_unavailable(
                reason=type(exc).__name__,
                detail=str(exc) or "request failed",
                stream=False,
            )
        except Exception as exc:  # noqa: BLE001
            return ExecuteResponse(
                output=f"Error executing command ({type(exc).__name__}): {exc}",
                exit_code=1,
                truncated=False,
            )

        output = self._format_output(stdout_parts, stderr_parts)
        if exit_code is None:
            exit_code = 0 if not stderr_parts else 1
        return ExecuteResponse(
            output=output or "<no output>",
            exit_code=exit_code,
            truncated=False,
        )

    def _ensure_user_dirs(self, user_id: str) -> None:
        uid = _validate_user_id(user_id)
        if uid in self._ensured_user_ids:
            return
        command = build_ensure_user_dirs_command(
            uid,
            users_root=self._users_root,
            user_tmp_root=self._user_tmp_root,
        )
        result = self._execute_plain(command)
        if result.exit_code != 0:
            logger.warning(
                "sandbox mkdir user dirs failed user_id=%s exit=%s output=%s",
                uid,
                result.exit_code,
                (result.output or "")[:300],
            )
        self._ensured_user_ids.add(uid)

    def _ensure_sandbox_layout(self, user_id: str | None) -> None:
        """Create per-user ``files`` and ``tmp`` via execd (``mkdir -p``, no overwrite)."""
        if user_id:
            self._ensure_user_dirs(user_id)

    def ls(self, path: str) -> LsResult:
        """List a directory using shell ``find`` (proot-compatible)."""
        cmd = _shell_ls_command(path)

        def run_ls() -> LsResult:
            result = self.execute(cmd, stream=False)
            if result.exit_code not in (0, None):
                detail = (result.output or "").strip() or f"exit code {result.exit_code}"
                return LsResult(entries=None, error=f"Path '{path}': {detail}")
            return _parse_shell_ls_output(path, result.output)

        return self._run_structured_backend_call(run_ls)

    def read(self, file_path: str, offset: int = 0, limit: int = MAX_TOOL_OUTPUT_LINES) -> ReadResult:
        """Read a file, refusing known binary paths such as images and upload-bin."""
        log = self._active_stream_log()
        if log.debug:
            log.debug_event(
                "sandbox_read",
                f"path={file_path} offset={offset} limit={limit}",
            )
        if should_block_binary_read(file_path):
            return ReadResult(error=format_binary_read_blocked_error(file_path))
        cmd = _shell_read_command(file_path, offset, limit)
        result = self._run_structured_backend_call(
            lambda: self.execute(cmd, stream=False),
        )
        if result.exit_code not in (0, None):
            detail = (result.output or "").strip() or f"exit code {result.exit_code}"
            return ReadResult(error=f"File '{file_path}': {detail}")
        parsed = _parse_shell_read_output(file_path, result.output)
        return _finalize_sandbox_read_result(
            file_path,
            parsed,
            offset=offset,
            limit=limit,
        )

    async def aread(
        self,
        file_path: str,
        offset: int = 0,
        limit: int = MAX_TOOL_OUTPUT_LINES,
    ) -> ReadResult:
        """Async read for the default agent path (``read_file`` uses ``aread``).

        Do **not** call ``BaseSandbox.aread``: that path returns ``encoding=base64``
        for non-UTF8 bytes and deepagents turns it into ``type=file`` content
        blocks, which vLLM rejects with ``Unknown part type: file``.
        """
        return await asyncio.to_thread(self.read, file_path, offset, limit)

    def grep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        """Search files under ``/app/skills`` and ``/workspace`` via ``find | grep``."""

        def run_grep() -> GrepResult:
            search_paths, resolve_error = _resolve_grep_search_paths(path or "/")
            if resolve_error:
                return GrepResult(matches=None, error=resolve_error)
            return _grep_collect_via_shell(
                lambda cmd: self.execute(cmd, stream=False),
                pattern,
                search_paths,
                glob,
            )

        return self._run_structured_backend_call(run_grep)

    def glob(self, pattern: str, path: str | None = None) -> GlobResult:
        """Find files by walking directories with ``ls`` and matching in Python.

        Searches are limited to ``/app/skills`` and ``/workspace``. A root path
        (``/``) queries both; other paths must lie under one of them. Broad
        extension patterns such as ``**/*.xlsx`` use a single ``find`` command.
        """
        def run_glob() -> GlobResult:
            search_paths, resolve_error = _resolve_glob_search_paths(path or "/")
            if resolve_error:
                return GlobResult(matches=None, error=resolve_error)
            search_paths, query_pattern = _prepare_glob_query(pattern, search_paths)
            if _glob_should_use_find(query_pattern):
                return _glob_collect_via_find(
                    lambda cmd: self.execute(cmd, stream=False),
                    search_paths,
                    query_pattern,
                )
            return _glob_collect_via_ls(self.ls, search_paths, query_pattern)

        return self._run_structured_backend_call(run_glob)

    async def aglob(self, pattern: str, path: str | None = None) -> GlobResult:
        """Async glob must use the same sandbox search logic as ``glob``."""
        return await asyncio.to_thread(self.glob, pattern, path)

    async def als(self, path: str) -> LsResult:
        """Async ls must use the same shell ``find`` path as ``ls``."""
        return await asyncio.to_thread(self.ls, path)

    async def agrep(
        self,
        pattern: str,
        path: str | None = None,
        glob: str | None = None,
    ) -> GrepResult:
        """Async grep with the same scoped search logic and timeout as ``grep``."""
        try:
            return await asyncio.wait_for(
                asyncio.to_thread(self.grep, pattern, path, glob),
                timeout=GREP_TIMEOUT_SECONDS,
            )
        except TimeoutError:
            return GrepResult(
                error=(
                    f"Error: grep timed out after {GREP_TIMEOUT_SECONDS}s. "
                    "Try a more specific pattern or a narrower path."
                ),
            )

    async def awrite(self, file_path: str, content: str) -> WriteResult:
        """Async write must use the same overwrite policy as ``write``."""
        return await asyncio.to_thread(self.write, file_path, content)

    async def aedit(
        self,
        file_path: str,
        old_string: str,
        new_string: str,
        replace_all: bool = False,
    ) -> EditResult:
        """Async edit must use the same structured backend path as ``edit``."""
        return await asyncio.to_thread(
            self.edit,
            file_path,
            old_string,
            new_string,
            replace_all,
        )

    def execute(
        self,
        command: str,
        *,
        timeout: int | None = None,
        stream: bool | None = None,
        envs: Mapping[str, str] | None = None,
        visible_skills: Sequence[str] | None = None,
        user_id: str | None = None,
    ) -> ExecuteResponse:
        """Execute a shell command in the sandbox via POST /command.

        When ``enable_proot`` is set, the command is wrapped with proot binds.
        ``visible_skills`` and ``user_id`` default from ``agent_request_scope``
        when omitted (see ``skill_access.py``).
        """
        if self._unavailable_message is not None:
            should_stream = self._stream_output if stream is None else stream
            return self._unavailable_response(stream=should_stream)

        if not command or not isinstance(command, str):
            return ExecuteResponse(
                output="Error: Command must be a non-empty string.",
                exit_code=1,
                truncated=False,
            )

        if exec_pre_scan_enabled_from_environment():
            dangerous = scan_command_for_dangerous_patterns(command)
            if dangerous is not None:
                label, pattern = dangerous
                logger.warning(
                    "sandbox_execute_pre_scan_denied pattern=%r label=%r command_preview=%r",
                    pattern, label, command[:240],
                )
                return ExecuteResponse(
                    output=(
                        f"{DANGEROUS_EXEC_REJECT_PREFIX} {label}\n"
                        f"matched_pattern: {pattern}\n"
                        f"command (first 240 chars): {command[:240]!r}"
                    ),
                    exit_code=DANGEROUS_EXEC_EXIT_CODE,
                    truncated=False,
                )

        effective_timeout = timeout if timeout is not None else self._default_timeout
        if effective_timeout <= 0:
            msg = f"timeout must be positive, got {effective_timeout}"
            raise ValueError(msg)

        effective_user = self._resolve_user_id(user_id)
        if self._enable_proot:
            self._ensure_sandbox_layout(effective_user)
        effective_skills = self._resolve_visible_skills(visible_skills)
        capture_enabled = self._execute_capture_enabled(user_id=effective_user)
        capture_stdout_path: str | None = None
        capture_stderr_path: str | None = None
        if capture_enabled:
            capture_name = (
                f"{EXECUTE_OUTPUT_SPILL_PREFIX}-"
                f"{datetime.now().strftime('%Y%m%d-%H%M%S')}-"
                f"{uuid.uuid4().hex[:8]}"
            )
            capture_stdout_path = f"/tmp/{capture_name}.stdout.txt"
            capture_stderr_path = f"/tmp/{capture_name}.stderr.txt"
            command = _build_execute_managed_command(
                command,
                stdout_path=capture_stdout_path,
                stderr_path=capture_stderr_path,
            )
        sandbox_command = self._wrap_command(
            command,
            visible_skills=effective_skills,
            user_id=effective_user,
        )
        payload: dict[str, Any] = {
            "command": sandbox_command,
            # deepagents/clients pass seconds; sandbox gateway expects milliseconds.
            "timeout": effective_timeout * SANDBOX_TIMEOUT_UNIT_MS,
        }
        merged_envs = self._merge_envs(envs)
        if merged_envs:
            payload["envs"] = merged_envs
        if effective_user is not None:
            payload["user_id"] = effective_user

        headers = {
            EXECD_ACCESS_TOKEN_HEADER: self._access_token,
            "Content-Type": "application/json",
        }

        stdout_capture = _StdoutStreamCapture(
            inline_limit=MAX_EXECUTE_TOOL_OUTPUT_CHARS,
            line_join=self._stdout_line_join,
        )
        stderr_parts: list[str] = []
        exit_code: int | None = None
        error_event: dict[str, Any] | None = None
        capture_meta: dict[str, Any] | None = None
        stdout_suppressed = False
        stdout_suppression_notice_sent = False
        stdout_stream_cutoff_notice_sent = False
        stdout_head_scanned = False
        current_time_footer_text: str | None = None
        stream_log = self._active_stream_log()
        stream_log.reset_execute_output_tracking()
        output_writer, stderr_writer = self._stream_writers(stream_log)
        requested_stream = self._stream_output if stream is None else stream
        if self._structured_backend_call:
            requested_stream = False
        should_stream = requested_stream and not capture_enabled
        stdout_stream_active = should_stream
        include_time_footer = self._execute_time_footer_enabled(
            should_stream=requested_stream
        )
        if stream_log.debug:
            preview = (
                sandbox_command
                if len(sandbox_command) <= 1200
                else f"{sandbox_command[:1200]}..."
            )
            stream_log.debug_event(
                "sandbox_execute",
                f"timeout={effective_timeout}s user_id={effective_user!r} "
                f"visible_skills={list(effective_skills)!r}\ncommand={preview}",
            )
        started_at = time.monotonic()
        if should_stream:
            stream_log.begin_execute_output()

        def _cut_stdout_stream_if_large() -> None:
            nonlocal stdout_stream_active, stdout_stream_cutoff_notice_sent
            if not stdout_stream_active:
                return
            if (
                stdout_capture.spill_mode
                or stdout_capture.char_count > MAX_EXECUTE_TOOL_OUTPUT_CHARS
            ):
                stdout_stream_active = False
                if should_stream and not stdout_stream_cutoff_notice_sent:
                    stderr_writer(
                        f"{format_large_stdout_stream_stopped_notice(char_count=stdout_capture.char_count)}\n"
                    )
                    stdout_stream_cutoff_notice_sent = True

        def _write_stream_footer() -> None:
            nonlocal current_time_footer_text
            if not include_time_footer:
                return
            current_time_footer_text = current_time_footer_text or current_time_tool_footer()
            if stdout_stream_active:
                output_writer(f"{current_time_footer_text}\n")
            elif should_stream:
                stderr_writer(f"{current_time_footer_text}\n")

        request_timeout = httpx.Timeout(
            connect=10.0,
            read=float(effective_timeout + 30),
            write=10.0,
            pool=10.0,
        )

        try:
            try:
                with httpx.Client(timeout=request_timeout) as client:
                    with client.stream(
                        "POST",
                        f"{self._base_url}/command",
                        headers=headers,
                        json=payload,
                    ) as response:
                        if response.status_code >= 400:
                            body = response.read().decode("utf-8", errors="replace")
                            detail = body[:500] or response.reason_phrase
                            if response.status_code >= 500:
                                return self._mark_unavailable(
                                    reason=f"HTTP {response.status_code}",
                                    detail=detail,
                                    stream=should_stream,
                                )
                            return ExecuteResponse(
                                output=(
                                    f"Error: Sandbox HTTP {response.status_code} at "
                                    f"{self._base_url}/command: {detail}"
                                ),
                                exit_code=1,
                                truncated=False,
                            )

                        for line in response.iter_lines():
                            if not line:
                                continue
                            event = self._parse_event_line(line)
                            if event is None:
                                continue

                            event_type = event.get("type")
                            text = event.get("text")

                            if event_type == "stdout" and isinstance(text, str):
                                parsed_meta = (
                                    _parse_execute_output_meta(text)
                                    if capture_enabled
                                    else None
                                )
                                if parsed_meta is not None:
                                    capture_meta = parsed_meta
                                    continue
                                store_stdout = not stdout_suppressed
                                stdout_capture.append(text, store=store_stdout)
                                _cut_stdout_stream_if_large()
                                if not stdout_suppressed and not self._structured_backend_call:
                                    scan_head = False
                                    if (
                                        not stdout_head_scanned
                                        and len(stdout_capture.scan_head) >= STDOUT_SCAN_HEAD_CHARS
                                    ):
                                        scan_head = True
                                        stdout_head_scanned = True
                                    if should_suppress_stdout(
                                        chunk=text,
                                        accumulated=stdout_capture.scan_head,
                                        tail=stdout_capture.scan_tail,
                                        scan_head=scan_head,
                                    ):
                                        stdout_suppressed = True
                                        stdout_stream_active = False
                                        if should_stream and not stdout_suppression_notice_sent:
                                            stderr_writer(
                                                f"{format_blob_suppressed_notice(char_count=stdout_capture.char_count)}\n"
                                            )
                                            stdout_suppression_notice_sent = True
                                    elif stdout_stream_active:
                                        output_writer(text)
                            elif event_type == "stderr" and isinstance(text, str):
                                stderr_parts.append(text)
                                if should_stream:
                                    stderr_writer(text)
                            elif event_type == "execution_complete":
                                exit_code = 0
                                _write_stream_footer()
                            elif event_type == "error":
                                error_event = event
                                elapsed_seconds = time.monotonic() - started_at
                                exit_code = self._parse_error_exit_code(
                                    event,
                                    elapsed_seconds=elapsed_seconds,
                                    command_timeout=effective_timeout,
                                )
                                _write_stream_footer()

            except httpx.TimeoutException as exc:
                elapsed_seconds = time.monotonic() - started_at
                if isinstance(exc, httpx.ConnectTimeout):
                    return self._mark_unavailable(
                        reason="ConnectTimeout",
                        detail=(
                            f"Could not connect to {self._base_url}/command within "
                            f"{request_timeout.connect}s."
                        ),
                        stream=should_stream,
                    )
                return ExecuteResponse(
                    output=(
                        f"Error: HTTP request timed out after {elapsed_seconds:.1f}s "
                        f"(read limit={effective_timeout + 30}s, command timeout={effective_timeout}s)."
                    ),
                    exit_code=124,
                    truncated=False,
                )
            except httpx.ConnectError as exc:
                return self._mark_unavailable(
                    reason="ConnectError",
                    detail=str(exc) or "connection refused",
                    stream=should_stream,
                )
            except httpx.HTTPError as exc:
                return self._mark_unavailable(
                    reason=type(exc).__name__,
                    detail=str(exc) or "request failed",
                    stream=should_stream,
                )
            except Exception as exc:  # noqa: BLE001
                return ExecuteResponse(
                    output=f"Error executing command ({type(exc).__name__}): {exc}",
                    exit_code=1,
                    truncated=False,
                )
            finally:
                if should_stream:
                    stream_log.end_execute_output()

            if capture_meta is not None:
                try:
                    captured_exit_code = int(capture_meta.get("exit_code", exit_code or 0))
                except (TypeError, ValueError):
                    captured_exit_code = exit_code or 1
                exit_code = captured_exit_code
                mode = capture_meta.get("mode")
                if mode == "summary":
                    detected_type = str(capture_meta.get("detected_type") or "text")
                    feature_preview = str(capture_meta.get("feature_preview") or "")
                    stdout_size = int(capture_meta.get("stdout_size") or 0)
                    stderr_size = int(capture_meta.get("stderr_size") or 0)
                    stdout_path = str(capture_meta.get("stdout_path") or "")
                    if stdout_path and feature_preview:
                        output = _execute_output_summary(
                            sandbox_path=stdout_path,
                            byte_size=stdout_size + stderr_size,
                            detected_type=detected_type,
                            feature_preview=feature_preview,
                            exit_code=exit_code,
                            current_time_footer=current_time_footer_text,
                        )
                        return ExecuteResponse(
                            output=output,
                            exit_code=exit_code,
                            truncated=True,
                        )
                elif mode == "inline":
                    captured_stdout = capture_meta.get("stdout")
                    captured_stderr = capture_meta.get("stderr")
                    if isinstance(captured_stdout, str) and isinstance(captured_stderr, str):
                        output = self._format_output(
                            [captured_stdout] if captured_stdout else [],
                            [captured_stderr] if captured_stderr else [],
                        )
                        if not output:
                            output = "<no output>"
                        if exit_code != 0:
                            output = f"{output.rstrip()}\n\nExit code: {exit_code}"
                        if include_time_footer:
                            output = append_current_time_footer(
                                output,
                                footer=current_time_footer_text,
                            )
                        return ExecuteResponse(
                            output=output,
                            exit_code=exit_code,
                            truncated=False,
                        )
            if (
                not self._structured_backend_call
                and (
                    stdout_suppressed
                    or should_suppress_stdout_buffers(
                        stdout_capture.scan_head,
                        stdout_capture.scan_tail,
                    )
                )
            ):
                char_count = stdout_capture.char_count
                if should_stream and not stdout_suppression_notice_sent:
                    stderr_writer(
                        f"{format_blob_suppressed_notice(char_count=char_count)}\n"
                    )
                stderr_output = self._format_output([], stderr_parts)
                output = format_blob_suppressed_tool_output(char_count=char_count)
                if stderr_output:
                    output = f"{stderr_output.rstrip()}\n\n{output}"
                if include_time_footer:
                    output = append_current_time_footer(output, footer=current_time_footer_text)
                output, truncated = self._prepare_execute_tool_output(
                    output,
                    user_id=effective_user,
                    exit_code=1,
                    current_time_footer=current_time_footer_text,
                )
                return ExecuteResponse(
                    output=output,
                    exit_code=1,
                    truncated=truncated,
                )

            if stdout_capture.spill_mode:
                spill_bytes = stdout_capture.read_spill_bytes()
                output = self._format_output([], stderr_parts)
                if stream_log.debug:
                    stream_log.debug_event(
                        "sandbox_execute_done",
                        f"exit_code={exit_code} stdout_bytes={len(spill_bytes)} "
                        f"stderr_parts={len(stderr_parts)} spill_mode=1",
                    )
                if error_event is not None:
                    elapsed_seconds = time.monotonic() - started_at
                    output = self._append_error_event(
                        output,
                        error_event,
                        effective_timeout,
                        elapsed_seconds,
                    )
                if exit_code is None:
                    exit_code = 1
                    if not output:
                        output = "Error: Sandbox returned no execution result."
                if exit_code != 0:
                    output = f"{output.rstrip()}\n\nExit code: {exit_code}"
                output = output or "<no output>"
                if include_time_footer:
                    output = append_current_time_footer(
                        output,
                        footer=current_time_footer_text,
                    )
                output, truncated = self._prepare_execute_tool_output(
                    output,
                    user_id=effective_user,
                    exit_code=exit_code,
                    current_time_footer=current_time_footer_text,
                    spill_bytes=spill_bytes,
                    scan_head=stdout_capture.scan_head,
                    scan_tail=stdout_capture.scan_tail,
                    line_count=stdout_capture.line_count,
                )
                return ExecuteResponse(
                    output=output,
                    exit_code=exit_code,
                    truncated=truncated,
                )

            output = self._format_output(stdout_capture.parts, stderr_parts)
            if stream_log.debug:
                stream_log.debug_event(
                    "sandbox_execute_done",
                    f"exit_code={exit_code} stdout_chars={stdout_capture.char_count} "
                    f"stderr_parts={len(stderr_parts)}",
                )
            if error_event is not None:
                elapsed_seconds = time.monotonic() - started_at
                output = self._append_error_event(
                    output,
                    error_event,
                    effective_timeout,
                    elapsed_seconds,
                )
            if exit_code is None:
                exit_code = 1
                if not output:
                    output = "Error: Sandbox returned no execution result."

            if exit_code != 0:
                output = f"{output.rstrip()}\n\nExit code: {exit_code}"
            output = output or "<no output>"
            if include_time_footer:
                output = append_current_time_footer(
                    output,
                    footer=current_time_footer_text,
                )
            output, truncated = self._prepare_execute_tool_output(
                output,
                user_id=effective_user,
                exit_code=exit_code,
                current_time_footer=current_time_footer_text,
                line_count=stdout_capture.line_count,
            )

            return ExecuteResponse(
                output=output,
                exit_code=exit_code,
                truncated=truncated,
            )
        finally:
            stdout_capture.cleanup()

    def upload_files(self, files: list[tuple[str, bytes]]) -> list[FileUploadResponse]:
        """Upload files by writing them inside the sandbox via execute()."""
        responses: list[FileUploadResponse] = []
        for path, content in files:
            if not path.startswith("/"):
                responses.append(FileUploadResponse(path=path, error="invalid_path"))
                continue

            deny = self.deny_readonly_skills_write(path)
            if deny:
                responses.append(FileUploadResponse(path=path, error=deny))
                continue

            content_b64 = base64.b64encode(content).decode("ascii")
            result = self._execute_shell_upload(path, content_b64)
            if result.exit_code == 0:
                responses.append(FileUploadResponse(path=path, error=None))
            else:
                detail = result.output.strip() or "upload failed"
                normalized = normalize_filesystem_operation_error(detail, path)
                if normalized != detail:
                    responses.append(FileUploadResponse(path=path, error=normalized))
                else:
                    responses.append(
                        FileUploadResponse(path=path, error=f"permission_denied: {detail}")
                    )
        return responses

    def download_files(self, paths: list[str]) -> list[FileDownloadResponse]:
        """Download files by reading them inside the sandbox via execute()."""
        responses: list[FileDownloadResponse] = []
        for path in paths:
            if not path.startswith("/"):
                responses.append(
                    FileDownloadResponse(path=path, content=None, error="invalid_path")
                )
                continue

            cmd = _shell_download_command(path)
            result = self._run_structured_backend_call(
                lambda: self.execute(cmd, stream=False)
            )
            if result.exit_code != 0:
                error = self._map_download_error(result.output)
                responses.append(
                    FileDownloadResponse(path=path, content=None, error=error)
                )
                continue

            payload_line = self._last_non_empty_line(result.output)
            if payload_line is None:
                responses.append(
                    FileDownloadResponse(path=path, content=None, error="file_not_found")
                )
                continue

            if payload_line.startswith("{") and payload_line.endswith("}"):
                try:
                    data = json.loads(payload_line)
                except json.JSONDecodeError:
                    responses.append(
                        FileDownloadResponse(
                            path=path,
                            content=None,
                            error="file_not_found",
                        )
                    )
                    continue
                error = data.get("error")
                if isinstance(error, str):
                    responses.append(
                        FileDownloadResponse(path=path, content=None, error=error)
                    )
                else:
                    responses.append(
                        FileDownloadResponse(path=path, content=None, error="file_not_found")
                    )
                continue

            try:
                content = base64.b64decode(payload_line.encode("ascii"))
            except (ValueError, UnicodeEncodeError):
                responses.append(
                    FileDownloadResponse(path=path, content=None, error="file_not_found")
                )
                continue

            responses.append(FileDownloadResponse(path=path, content=content, error=None))
        return responses

    def _merge_envs(self, envs: Mapping[str, str] | None) -> dict[str, str]:
        if not self._envs and not envs:
            return {}
        merged = dict(self._envs)
        if envs:
            merged.update(envs)
        return merged

    @staticmethod
    def _parse_event_line(line: str) -> dict[str, Any] | None:
        try:
            data = json.loads(line)
        except json.JSONDecodeError:
            return None
        return data if isinstance(data, dict) else None

    @staticmethod
    def _parse_error_exit_code(
        event: dict[str, Any],
        *,
        elapsed_seconds: float | None = None,
        command_timeout: int | None = None,
    ) -> int:
        error = event.get("error")
        if isinstance(error, dict):
            traceback = error.get("traceback") or []
            if any("killed" in str(line).lower() for line in traceback):
                if (
                    elapsed_seconds is not None
                    and command_timeout is not None
                    and elapsed_seconds >= command_timeout * 0.9
                ):
                    return 124
                return 137
            evalue = error.get("evalue")
            if isinstance(evalue, int):
                return evalue
            if isinstance(evalue, str):
                try:
                    return int(evalue)
                except ValueError:
                    pass
        return 1

    @staticmethod
    def _append_error_event(
        output: str,
        event: dict[str, Any],
        command_timeout: int,
        elapsed_seconds: float,
    ) -> str:
        error = event.get("error")
        if not isinstance(error, dict):
            return output

        parts: list[str] = []
        if output:
            parts.append(output.rstrip())

        ename = error.get("ename")
        evalue = error.get("evalue")
        if ename or evalue is not None:
            parts.append(f"Error: {ename}: {evalue}")

        traceback = error.get("traceback") or []
        for line in traceback:
            parts.append(str(line))

        joined = "\n".join(parts)
        if "killed" in joined.lower():
            if elapsed_seconds >= command_timeout * 0.9:
                joined = (
                    f"{joined.rstrip()}\n\n"
                    f"Command reached the sandbox timeout limit ({command_timeout}s) "
                    f"after {elapsed_seconds:.1f}s."
                )
            else:
                joined = (
                    f"{joined.rstrip()}\n\n"
                    f"Process was killed after {elapsed_seconds:.1f}s "
                    f"(timeout limit={command_timeout}s). "
                    f"This was likely not a normal timeout; check OOM, missing dependencies, "
                    f"or sandbox policy limits."
                )
        return joined

    def _format_output(self, stdout_parts: list[str], stderr_parts: list[str]) -> str:
        output_parts: list[str] = []
        if stdout_parts:
            if self._stdout_line_join:
                output_parts.append("\n".join(stdout_parts))
            else:
                output_parts.append("".join(stdout_parts))
        if stderr_parts and not self._structured_backend_call:
            output_parts.extend(f"[stderr] {line}" for line in stderr_parts)
        return "\n".join(output_parts)

    @staticmethod
    def _last_non_empty_line(output: str) -> str | None:
        for line in reversed(output.splitlines()):
            stripped = line.strip()
            if stripped.startswith("[stderr]"):
                continue
            if stripped.startswith("Exit code:"):
                continue
            if stripped:
                return stripped
        return None

    @staticmethod
    def _map_download_error(output: str) -> str:
        lowered = output.lower()
        if "no such file" in lowered or "file_not_found" in lowered:
            return "file_not_found"
        if "is a directory" in lowered or "is_directory" in lowered:
            return "is_directory"
        if "permission denied" in lowered or "permission_denied" in lowered:
            return "permission_denied"
        return "file_not_found"


__all__ = [
    "DEFAULT_ACCESS_TOKEN",
    "DEFAULT_BASE_URL",
    "DEFAULT_EXECUTE_TIMEOUT",
    "DEFAULT_HIDE_MOUNT",
    "DEFAULT_PROC_HIDE_MOUNT",
    "DEFAULT_SKILLS_HIDE_MOUNT",
    "DEFAULT_SKILLS_ROOT",
    "DEFAULT_TMP_HIDE_MOUNT",
    "DEFAULT_USERS_HIDE_MOUNT",
    "build_ensure_user_dirs_command",
    "user_workspace_paths",
    "PROOT_SHELL",
    "LocalCommandSandbox",
    "SANDBOX_UNAVAILABLE_EXIT_CODE",
    "SANDBOX_UNAVAILABLE_MARKER",
    "DEFAULT_NODE_HOME",
    "DEFAULT_USER_TMP_ROOT",
    "DEFAULT_USERS_ROOT",
    "DEFAULT_WORKSPACE_MOUNT",
    "EXECD_ACCESS_TOKEN_HEADER",
    "node_home_from_users_root",
    "PROOT_HIDDEN_SANDBOX_ENV_NAMES",
    "build_proot_env_prefix",
    "build_proot_unset_env_args",
    "build_proot_skill_bind_args",
    "build_proot_user_bind_args",
    "deny_readonly_skills_write",
    "format_readonly_filesystem_error",
    "format_sandbox_unavailable_message",
    "is_platform_skills_path",
    "is_sandbox_unavailable_message",
    "normalize_filesystem_operation_error",
    "skills_readonly_in_execution_sandbox",
    "wrap_command_in_proot",
]
