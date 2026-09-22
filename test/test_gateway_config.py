"""Tests for sandbox base URL resolution."""

from __future__ import annotations

import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from gateway_config import get_sandbox_base_url, sandbox_base_url_source


class TestSandboxBaseUrl(unittest.TestCase):
    def test_prefers_config_over_stale_localhost_env(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config_path = Path(tmp) / "demo_sandbox.json"
            config_path.write_text(
                json.dumps({"base_url": "http://10.100.22.23:44772"}),
                encoding="utf-8",
            )
            with (
                patch.dict(os.environ, {"SANDBOX_BASE_URL": "http://localhost:44772"}, clear=False),
                patch("gateway_config.DEFAULT_SANDBOX_CONFIG_PATH", config_path),
            ):
                self.assertEqual(get_sandbox_base_url(), "http://10.100.22.23:44772")
                self.assertIn("ignored stale env", sandbox_base_url_source())

    def test_env_overrides_when_not_stale_localhost(self) -> None:
        with patch.dict(
            os.environ,
            {"SANDBOX_BASE_URL": "http://sandbox.example.com:44772"},
            clear=False,
        ):
            self.assertEqual(get_sandbox_base_url(), "http://sandbox.example.com:44772")


if __name__ == "__main__":
    unittest.main()
