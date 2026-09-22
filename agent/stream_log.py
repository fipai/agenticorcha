"""Structured stream logging aligned with future exec-run SSE events.

Event names mirror the orchestrator stream contract where possible:
``user``, ``assistant``, ``tool_call:*`` (streamed via ``begin``/``delta``/``end``),
``tool_result:*``, ``stdout``, ``stderr``.
Debug mode adds ``debug:*`` events when ``AGENT_STREAM_DEBUG=1``. Debug payloads are
not truncated by default (``debug_max_output_chars=-1``). ``debug:llm_input#1``
logs the full initial context; ``debug:llm_input#N`` for ``N > 1`` logs only new
messages and any system-prompt changes since the previous model call.

``debug:api_request#N`` requires ``AGENT_LOG_API_REQUEST=1`` (separate from UI debug).
Optional JSONL: ``AGENT_API_REQUEST_LOG_PATH``.
"""

from __future__ import annotations

import os
import sys
from collections.abc import Callable
from typing import Any

WriteFn = Callable[[str], None]

ELLIPSIS = "..."
TRUNCATE_TAIL = f"{ELLIPSIS}\n"
DEFAULT_DEBUG_MAX_OUTPUT_CHARS = -1


def debug_enabled(explicit: bool | None = None) -> bool:
    """Return whether stream debug logging is enabled."""
    if explicit is not None:
        return explicit
    return os.environ.get("AGENT_STREAM_DEBUG", "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def truncate_text(text: str, max_chars: int) -> tuple[str, bool]:
    """Return text truncated to ``max_chars`` and whether truncation occurred."""
    if max_chars < 0 or len(text) <= max_chars:
        return text, False
    if max_chars <= len(TRUNCATE_TAIL):
        return TRUNCATE_TAIL[:max_chars], True
    return text[: max_chars - len(TRUNCATE_TAIL)] + TRUNCATE_TAIL, True


def _default_write(text: str) -> None:
    print(text, end="", flush=True, file=sys.stdout)


def _stderr_write(text: str) -> None:
    print(text, end="", flush=True, file=sys.stderr)


class StreamLog:
    """Emit tagged stream events for agent and sandbox output."""

    def __init__(
        self,
        write: WriteFn | None = None,
        *,
        max_output_chars: int = -1,
        debug: bool = False,
        debug_max_output_chars: int = DEFAULT_DEBUG_MAX_OUTPUT_CHARS,
    ) -> None:
        self._write = write or _default_write
        self.max_output_chars = max_output_chars
        self.debug = debug
        self.debug_max_output_chars = debug_max_output_chars
        self._open_event: str | None = None
        self._open_event_chars = 0
        self._open_event_truncated = False
        self._execute_output_open = False
        self._execute_output_streamed = False

    def _apply_limit(
        self,
        text: str,
        *,
        budget: int | None = None,
        max_output_chars: int | None = None,
    ) -> tuple[str, bool]:
        limit_setting = self.max_output_chars if max_output_chars is None else max_output_chars
        if limit_setting < 0:
            return text, False
        limit = limit_setting if budget is None else min(budget, limit_setting)
        if limit <= 0:
            return "", True
        return truncate_text(text, limit)

    def _close_open_event(self) -> None:
        if self._open_event is not None:
            self._write("\n")
            self._open_event = None
            self._open_event_chars = 0
            self._open_event_truncated = False

    def event(self, name: str, payload: str = "", *, newline: bool = True) -> None:
        """Emit a single tagged event line."""
        self._close_open_event()
        if payload:
            limited_payload, _truncated = self._apply_limit(payload)
            text = f"[{name}] {limited_payload}"
        else:
            text = f"[{name}]"
        if newline:
            text = f"{text}\n"
        self._write(text)

    def begin(self, name: str) -> None:
        """Open a streaming event without trailing newline."""
        self._close_open_event()
        self._open_event = name
        self._open_event_chars = 0
        self._open_event_truncated = False
        self._write(f"[{name}] ")

    def delta(self, text: str) -> None:
        """Append raw text to the currently open streaming event."""
        if not text or self._open_event is None:
            return
        if self.max_output_chars < 0:
            self._write(text)
            return
        if self._open_event_truncated:
            return
        remaining = self.max_output_chars - self._open_event_chars
        limited, truncated = self._apply_limit(text, budget=remaining)
        if limited:
            self._write(limited)
            self._open_event_chars += len(limited)
        if truncated:
            self._open_event_truncated = True
            self.end()
            return

    def end(self) -> None:
        """Close the current streaming event with a newline."""
        self._close_open_event()

    def begin_execute_output(self) -> None:
        """Open a streaming ``tool_result:execute`` event for live sandbox stdout."""
        if self._execute_output_open:
            return
        self._close_open_event()
        self._execute_output_open = True
        self._execute_output_streamed = True
        self.begin("tool_result:execute")

    def write_execute_output(self, text: str, *, kind: str = "stdout") -> None:
        """Append sandbox stdout/stderr to the open execute result stream."""
        if not text:
            return
        if self._execute_output_open:
            if kind == "stderr":
                for line in text.splitlines(keepends=True):
                    stripped = line.rstrip("\r\n")
                    suffix = line[len(stripped) :]
                    payload = f"[stderr] {stripped}" if stripped else ""
                    if payload:
                        self.delta(payload + suffix)
                    elif suffix:
                        self.delta(suffix)
            else:
                # execd emits one stdout line per event without a trailing newline.
                if not text.endswith(("\n", "\r\n")):
                    text = f"{text}\n"
                self.delta(text)
            return
        self.chunk("stderr" if kind == "stderr" else "stdout", text)

    def end_execute_output(self) -> None:
        """Close the streaming execute result event."""
        if not self._execute_output_open:
            return
        self.end()
        self._execute_output_open = False

    def execute_output_was_streamed(self) -> bool:
        """Return whether live output was routed to ``tool_result:execute``."""
        return self._execute_output_streamed

    def reset_execute_output_tracking(self) -> None:
        """Reset per-execute live-output tracking before a new execute call."""
        self._execute_output_streamed = False

    def chunk(self, name: str, text: str) -> None:
        """Emit one sandbox output chunk (may contain partial lines)."""
        if not text:
            return
        if name == "stdout" and self._execute_output_open:
            self.write_execute_output(text, kind="stdout")
            return
        if name == "stderr" and self._execute_output_open:
            self.write_execute_output(text, kind="stderr")
            return
        self._close_open_event()
        limited_text, _truncated = self._apply_limit(text)
        ends_with_newline = limited_text.endswith(("\n", "\r\n"))
        for line in limited_text.splitlines(keepends=True):
            stripped = line.rstrip("\r\n")
            suffix = line[len(stripped) :]
            if stripped:
                self._write(f"[{name}] {stripped}")
            if suffix:
                self._write(suffix)
            elif not line:
                self._write(f"[{name}]\n")
        if limited_text and not ends_with_newline:
            self._write("\n")

    def debug_event(
        self,
        name: str,
        payload: str = "",
        *,
        max_output_chars: int | None = None,
        force: bool = False,
    ) -> None:
        """Emit a debug-only event as ``[debug:name]``.

        While a streaming event (e.g. ``assistant``) is open, debug lines go to stderr
        so stdout token streaming is not interrupted.

        Pass ``max_output_chars=-1`` (or set ``debug_max_output_chars`` on the log)
        to disable truncation. Per-event ``max_output_chars`` overrides the default.

        Set ``force=True`` to emit even when ``self.debug`` is false (e.g. API body
        logging via ``AGENT_LOG_API_REQUEST=1`` only).
        """
        if not self.debug and not force:
            return
        if self._open_event is not None:
            writer = _stderr_write
        else:
            self._close_open_event()
            writer = self._write
        limit = self.debug_max_output_chars if max_output_chars is None else max_output_chars
        if payload:
            limited_payload, _truncated = self._apply_limit(
                payload,
                max_output_chars=limit,
            )
            text = f"[debug:{name}] {limited_payload}\n"
        else:
            text = f"[debug:{name}]\n"
        writer(text)


def format_tool_args(args: Any) -> str:
    """Format tool call arguments for a single log line."""
    if isinstance(args, str):
        return args
    if isinstance(args, dict):
        parts = [f"{key}={value!r}" for key, value in args.items()]
        return ", ".join(parts)
    return str(args)
