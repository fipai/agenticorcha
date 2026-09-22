"""Tests for raw API request body logging."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

import httpx

from api_request_log import (
    api_request_log_context,
    format_api_request_record,
    reset_api_request_counter,
)
from shared.stream_log import StreamLog


class TestApiRequestLog(unittest.TestCase):
    def test_format_api_request_record_parses_json_body(self) -> None:
        body = {"model": "m", "messages": [{"role": "user", "content": "hi"}]}
        request = httpx.Request(
            "POST",
            "https://api.example.com/v1/chat/completions",
            headers={"Authorization": "Bearer secret", "Content-Type": "application/json"},
            content=json.dumps(body).encode("utf-8"),
        )
        record = format_api_request_record(request)
        self.assertEqual(record["method"], "POST")
        auth = record["headers"].get("Authorization") or record["headers"].get(
            "authorization"
        )
        self.assertEqual(auth, "<redacted>")
        self.assertEqual(record["body"], body)

    def test_context_writes_jsonl(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "requests.jsonl"
            log = StreamLog(debug=True)
            reset_api_request_counter()
            with api_request_log_context(log, file_path=path, enabled=True):
                request = httpx.Request(
                    "POST",
                    "https://api.example.com/v1/chat/completions",
                    content=b'{"model":"x","messages":[]}',
                )
                response = httpx.Response(200, request=request)
                from api_request_log import _log_httpx_response

                _log_httpx_response(response)

            lines = path.read_text(encoding="utf-8").strip().splitlines()
            self.assertEqual(len(lines), 1)
            row = json.loads(lines[0])
            self.assertEqual(row["index"], 1)
            self.assertEqual(row["body"]["model"], "x")


if __name__ == "__main__":
    unittest.main()
