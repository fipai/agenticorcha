"""Tests for StreamLog streaming behavior with debug output."""

from __future__ import annotations

import io

from shared.stream_log import StreamLog


def test_debug_during_assistant_stream_does_not_interrupt_stdout() -> None:
    stdout = io.StringIO()
    stderr = io.StringIO()
    log = StreamLog(write=stdout.write, debug=True)

    import stream_log as stream_log_module

    original_stderr_write = stream_log_module._stderr_write
    stream_log_module._stderr_write = stderr.write
    try:
        log.begin("assistant")
        log.delta("Hello")
        log.debug_event("note", "side channel")
        log.delta(" world")
        log.end()
    finally:
        stream_log_module._stderr_write = original_stderr_write

    assert stdout.getvalue() == "[assistant] Hello world\n"
    assert "[debug:note] side channel\n" in stderr.getvalue()


def main() -> int:
    test_debug_during_assistant_stream_does_not_interrupt_stdout()
    print("[ok] stream_log tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
