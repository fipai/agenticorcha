"""Tests for merging sandbox stdout into tool_result:execute stream."""

from __future__ import annotations

import io
import unittest

from shared.stream_log import StreamLog


class TestExecuteOutputStream(unittest.TestCase):
    def test_stdout_goes_to_tool_result_execute_stream(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        log.begin_execute_output()
        log.write_execute_output("line1\n", kind="stdout")
        log.write_execute_output("warn\n", kind="stderr")
        log.end_execute_output()

        output = buffer.getvalue()
        self.assertIn("[tool_result:execute] line1", output)
        self.assertIn("[stderr] warn", output)
        self.assertNotIn("[stdout]", output)
        self.assertTrue(log.execute_output_was_streamed())

    def test_chunk_stdout_routes_when_execute_open(self) -> None:
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        log.begin_execute_output()
        log.chunk("stdout", "hello")
        log.end_execute_output()

        self.assertIn("[tool_result:execute] hello\n", buffer.getvalue())
        self.assertNotIn("[stdout]", buffer.getvalue())

    def test_stdout_line_events_get_newlines(self) -> None:
        """Match _format_output: execd line chunks have no trailing newline."""
        buffer = io.StringIO()
        log = StreamLog(write=buffer.write)
        log.begin_execute_output()
        log.write_execute_output("total 20", kind="stdout")
        log.write_execute_output("drwxr-xr-x .", kind="stdout")
        log.end_execute_output()

        output = buffer.getvalue()
        self.assertIn("[tool_result:execute] total 20\ndrwxr-xr-x .\n", output)


if __name__ == "__main__":
    unittest.main()
