"""StreamLog adapter that forwards tagged events to an SSE consumer."""

from __future__ import annotations

import json
from collections.abc import Callable
from typing import Any

from shared.stream_log import StreamLog

SseEventCallback = Callable[[str, str], None]


class SseStreamLog(StreamLog):
    """Emit stream events as JSON payloads for Server-Sent Events."""

    def __init__(
        self,
        on_event: SseEventCallback,
        *,
        max_output_chars: int = -1,
        debug: bool = False,
        debug_max_output_chars: int = -1,
    ) -> None:
        super().__init__(
            write=lambda _text: None,
            max_output_chars=max_output_chars,
            debug=debug,
            debug_max_output_chars=debug_max_output_chars,
        )
        self._on_event = on_event
        self._streaming_name: str | None = None
        self._streaming_buffer: list[str] = []

    def _emit(self, name: str, payload: str = "") -> None:
        self._on_event(name, payload)

    def event(self, name: str, payload: str = "", *, newline: bool = True) -> None:
        self._close_streaming()
        limited, _ = self._apply_limit(payload)
        self._emit(name, limited)

    def begin(self, name: str) -> None:
        self._close_streaming()
        self._streaming_name = name
        self._streaming_buffer = []

    def delta(self, text: str) -> None:
        if not text or self._streaming_name is None:
            return
        limited, _ = self._apply_limit(text)
        if limited:
            self._streaming_buffer.append(limited)
            self._emit(self._streaming_name, limited)

    def end(self) -> None:
        self._close_streaming()

    def _close_streaming(self) -> None:
        self._streaming_name = None
        self._streaming_buffer = []

    def chunk(self, name: str, text: str) -> None:
        if not text:
            return
        if name in {"stdout", "stderr"} and self._execute_output_open:
            self.write_execute_output(text, kind=name)
            return
        self._close_streaming()
        limited, _ = self._apply_limit(text)
        self._emit(name, limited)

    def debug_event(
        self,
        name: str,
        payload: str = "",
        *,
        max_output_chars: int | None = None,
        force: bool = False,
    ) -> None:
        if not self.debug and not force:
            return
        limit = self.debug_max_output_chars if max_output_chars is None else max_output_chars
        limited, _ = self._apply_limit(payload, max_output_chars=limit)
        self._emit(f"debug:{name}", limited)


def format_sse_data(event: str, payload: str = "", **extra: Any) -> str:
    """Format one SSE ``data:`` line."""
    body: dict[str, Any] = {"event": event, "payload": payload}
    body.update(extra)
    return f"data: {json.dumps(body, ensure_ascii=False)}\n\n"
