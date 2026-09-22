"""Tests for demo model configuration loading."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from model_config import (
    ModelConfig,
    default_model_id,
    get_model,
    load_models,
)


class TestModelConfig(unittest.TestCase):
    def test_load_default_config_file(self) -> None:
        models = load_models()
        self.assertIn("default", models)
        self.assertIsInstance(models["default"], ModelConfig)

    def test_get_model_unknown_raises(self) -> None:
        models = load_models()
        with self.assertRaises(KeyError):
            get_model("no-such-model", models)

    def test_env_field_resolution(self) -> None:
        import os

        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "models.json"
            path.write_text(
                json.dumps(
                    {
                        "from_env": {
                            "display_name": "From env",
                            "base_url_env": "TEST_MODEL_BASE_URL",
                            "model_env": "TEST_MODEL_NAME",
                            "api_key_env": "TEST_MODEL_API_KEY",
                        }
                    }
                ),
                encoding="utf-8",
            )
            os.environ["TEST_MODEL_BASE_URL"] = "http://example/v1"
            os.environ["TEST_MODEL_NAME"] = "m1"
            os.environ["TEST_MODEL_API_KEY"] = "secret"
            try:
                models = load_models(path)
                cfg = models["from_env"]
                self.assertEqual(cfg.base_url, "http://example/v1")
                self.assertEqual(cfg.model, "m1")
                self.assertEqual(cfg.api_key, "secret")
            finally:
                for key in (
                    "TEST_MODEL_BASE_URL",
                    "TEST_MODEL_NAME",
                    "TEST_MODEL_API_KEY",
                ):
                    os.environ.pop(key, None)

    def test_system_messages_at_start_only_flag(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "models.json"
            path.write_text(
                json.dumps(
                    {
                        "vllm": {
                            "display_name": "vLLM",
                            "base_url": "http://localhost:8000/v1",
                            "model": "qwen",
                            "api_key": "k",
                            "system_messages_at_start_only": True,
                        }
                    }
                ),
                encoding="utf-8",
            )

            models = load_models(path)

        self.assertTrue(models["vllm"].system_messages_at_start_only)

    def test_compression_config_fields(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "models.json"
            path.write_text(
                json.dumps(
                    {
                        "m": {
                            "base_url": "http://localhost:8000/v1",
                            "model": "qwen",
                            "api_key": "k",
                            "context_window_tokens": 8192,
                            "compression_threshold_ratio": 0.9,
                            "compression_recent_turns": 3,
                            "compression_summary_max_chars": 120,
                            "max_consecutive_tool_failures": 2,
                        }
                    }
                ),
                encoding="utf-8",
            )

            models = load_models(path)

        cfg = models["m"]
        self.assertEqual(cfg.context_window_tokens, 8192)
        self.assertEqual(cfg.compression_threshold_ratio, 0.9)
        self.assertEqual(cfg.compression_recent_turns, 3)
        self.assertEqual(cfg.compression_summary_max_chars, 120)
        self.assertEqual(cfg.max_consecutive_tool_failures, 2)

    def test_channel_field(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "models.json"
            path.write_text(
                json.dumps(
                    {
                        "aicore": {
                            "display_name": "AICore",
                            "base_url": "https://aicore.t.nxin.com/v2",
                            "model": "deepseek-v4-flash",
                            "api_key": "placeholder",
                            "channel": "aicore",
                        }
                    }
                ),
                encoding="utf-8",
            )

            models = load_models(path)

        self.assertEqual(models["aicore"].channel, "aicore")

    def test_thinking_and_reasoning_effort_fields(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "models.json"
            path.write_text(
                json.dumps(
                    {
                        "ds": {
                            "base_url": "http://localhost:8000/v1",
                            "model": "deepseek-v4-pro",
                            "api_key": "k",
                            "thinking": {"type": "enabled"},
                            "reasoning_effort": "high",
                        }
                    }
                ),
                encoding="utf-8",
            )

            models = load_models(path)

        cfg = models["ds"]
        self.assertEqual(cfg.thinking, {"type": "enabled"})
        self.assertEqual(cfg.reasoning_effort, "high")
        self.assertEqual(cfg.request_extra_body(), {"thinking": {"type": "enabled"}})
        self.assertEqual(
            cfg.chat_model_init_kwargs(),
            {
                "reasoning_effort": "high",
                "extra_body": {"thinking": {"type": "enabled"}},
            },
        )

    def test_default_model_id_prefers_default_key(self) -> None:
        models = {
            "alt": ModelConfig("alt", "Alt", "http://x", "m", "k"),
            "default": ModelConfig("default", "D", "http://x", "m", "k"),
        }
        self.assertEqual(default_model_id(models), "default")


if __name__ == "__main__":
    unittest.main()
