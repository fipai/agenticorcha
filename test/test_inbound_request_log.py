"""Tests for inbound request debug logging."""

from __future__ import annotations

import base64
import json
import os
import tempfile
import unittest
from datetime import UTC, datetime
from unittest.mock import patch

from inbound_request_log import (
    REQUEST_LOG_DIR_ENV,
    REQUEST_LOG_ENV,
    compact_request_preview,
    write_inbound_request_debug_log,
)
from inbound_request_log import logger as inbound_logger


class TestInboundRequestLog(unittest.TestCase):
    def test_compact_preview_limits_input_param_enumeration(self) -> None:
        body = {
            "parameters": {
                "in_parameters": [
                    {
                        "name": "x",
                        "input_param_enumeration": {
                            "a": 1,
                            "b": 2,
                            "c": 3,
                        },
                    }
                ]
            }
        }

        preview = compact_request_preview(body)
        enum_preview = preview["parameters"]["in_parameters"][0][
            "input_param_enumeration"
        ]["preview_first_2_lines"]

        self.assertEqual(len(enum_preview.splitlines()), 2)
        self.assertIn('"a": 1', enum_preview)
        self.assertNotIn('"c": 3', enum_preview)

    def test_compact_preview_omits_tar_content(self) -> None:
        body = {
            "path": "/app/skills/sample-skill.tar",
            "content": base64.b64encode(b"tar-bytes").decode("ascii"),
        }

        preview = compact_request_preview(body)
        content_preview = preview["content"]

        self.assertTrue(content_preview["omitted"])
        self.assertEqual(content_preview["content_len"], len(body["content"]))

    def test_compact_preview_keeps_short_text_content(self) -> None:
        body = {
            "path": "/app/skills/sample/SKILL.md",
            "content": "---\nname: demo\n---\n",
        }

        preview = compact_request_preview(body)
        self.assertEqual(preview["content"], body["content"])

    def test_write_log_omits_full_enumeration_on_disk(self) -> None:
        body = {
            "input_param_enumeration": {
                "a": 1,
                "b": 2,
                "c": 3,
            }
        }
        with tempfile.TemporaryDirectory() as tmp:
            with patch.dict(
                os.environ,
                {
                    REQUEST_LOG_ENV: "1",
                    REQUEST_LOG_DIR_ENV: tmp,
                },
            ):
                path = write_inbound_request_debug_log(
                    endpoint="/api/partner/chat",
                    body=body,
                    metadata={"user_id": "u1"},
                )

            self.assertIsNotNone(path)
            data = json.loads(path.read_text(encoding="utf-8"))  # type: ignore[union-attr]
            self.assertEqual(path.parent.name, datetime.now(UTC).strftime("%Y%m%d"))
            enum_value = data["body"]["input_param_enumeration"]
            self.assertTrue(enum_value["omitted"])
            self.assertIn('"a": 1', enum_value["preview_first_2_lines"])
            self.assertNotIn('"c": 3', enum_value["preview_first_2_lines"])
            self.assertNotEqual(data["body"], body)
            self.assertEqual(data["metadata"], {"user_id": "u1"})

    def test_write_log_skips_preview_when_disabled(self) -> None:
        body = {"message": "hello"}
        with tempfile.TemporaryDirectory() as tmp:
            with patch.dict(
                os.environ,
                {
                    REQUEST_LOG_ENV: "1",
                    REQUEST_LOG_DIR_ENV: tmp,
                },
            ):
                with patch.object(inbound_logger, "info") as mock_info:
                    path = write_inbound_request_debug_log(
                        endpoint="/api/partner/chat",
                        body=body,
                        log_preview=False,
                    )

                self.assertIsNotNone(path)
                mock_info.assert_not_called()
                data = json.loads(path.read_text(encoding="utf-8"))  # type: ignore[union-attr]
                self.assertEqual(data["body"], body)


if __name__ == "__main__":
    unittest.main()
