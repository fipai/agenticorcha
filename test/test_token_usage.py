"""Tests for token_usage normalization and extraction."""

from __future__ import annotations

import unittest

from langchain_core.messages import AIMessage

from token_usage import add_token_usage, extract_token_usage, normalize_token_usage


class TestExtractTokenUsage(unittest.TestCase):
    def test_deepseek_explicit_cache_miss(self) -> None:
        message = AIMessage(
            content="ok",
            response_metadata={
                "token_usage": {
                    "prompt_tokens": 100,
                    "completion_tokens": 20,
                    "total_tokens": 120,
                    "prompt_cache_hit_tokens": 80,
                    "prompt_cache_miss_tokens": 20,
                }
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 80)
        self.assertEqual(usage["cache_miss_tokens"], 20)

    def test_openai_style_infers_cache_miss_from_cache_read(self) -> None:
        message = AIMessage(
            content="ok",
            usage_metadata={
                "input_tokens": 100,
                "output_tokens": 20,
                "total_tokens": 120,
                "input_token_details": {"cache_read": 80},
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 80)
        self.assertEqual(usage["cache_miss_tokens"], 20)

    def test_deepseek_hit_only_infers_cache_miss(self) -> None:
        message = AIMessage(
            content="ok",
            response_metadata={
                "token_usage": {
                    "prompt_tokens": 100,
                    "completion_tokens": 20,
                    "prompt_cache_hit_tokens": 80,
                }
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 80)
        self.assertEqual(usage["cache_miss_tokens"], 20)

    def test_partial_explicit_miss_is_rederived_from_input(self) -> None:
        message = AIMessage(
            content="ok",
            response_metadata={
                "token_usage": {
                    "prompt_tokens": 12007,
                    "completion_tokens": 526,
                    "total_tokens": 12533,
                    "prompt_cache_hit_tokens": 4224,
                    "prompt_cache_miss_tokens": 394,
                }
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 4224)
        self.assertEqual(usage["cache_miss_tokens"], 12007 - 4224)
        self.assertEqual(
            usage["cache_hit_tokens"] + usage["cache_miss_tokens"],
            usage["input_tokens"],
        )

    def test_no_cache_activity_leaves_cache_miss_zero(self) -> None:
        message = AIMessage(
            content="ok",
            usage_metadata={
                "input_tokens": 100,
                "output_tokens": 20,
                "total_tokens": 120,
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 0)
        self.assertEqual(usage["cache_miss_tokens"], 0)

    def test_add_token_usage_rederives_miss_across_calls(self) -> None:
        cached_call = {
            "input_tokens": 4618,
            "output_tokens": 200,
            "total_tokens": 4818,
            "cache_hit_tokens": 4224,
            "cache_miss_tokens": 394,
            "cache_write_tokens": 0,
        }
        uncached_call = {
            "input_tokens": 7389,
            "output_tokens": 326,
            "total_tokens": 7715,
            "cache_hit_tokens": 0,
            "cache_miss_tokens": 0,
            "cache_write_tokens": 0,
        }

        usage = add_token_usage(cached_call, uncached_call)

        self.assertEqual(usage["input_tokens"], 12007)
        self.assertEqual(usage["output_tokens"], 526)
        self.assertEqual(usage["total_tokens"], 12533)
        self.assertEqual(usage["cache_hit_tokens"], 4224)
        self.assertEqual(usage["cache_miss_tokens"], 12007 - 4224)
        self.assertEqual(
            usage["cache_hit_tokens"] + usage["cache_miss_tokens"],
            usage["input_tokens"],
        )

    def test_normalize_rederives_miss_for_stored_totals(self) -> None:
        usage = normalize_token_usage(
            {
                "input_tokens": 12007,
                "output_tokens": 526,
                "total_tokens": 12533,
                "cache_hit_tokens": 4224,
                "cache_miss_tokens": 394,
                "cache_write_tokens": 0,
            }
        )

        self.assertEqual(usage["cache_miss_tokens"], 12007 - 4224)

    def test_longcat_effective_cached_tokens(self) -> None:
        message = AIMessage(
            content="ok",
            response_metadata={
                "token_usage": {
                    "prompt_tokens": 12016,
                    "completion_tokens": 19,
                    "total_tokens": 12035,
                    "cached_tokens": 0,
                    "cache_read_tokens": 0,
                    "effectiveCachedTokens": 11904,
                    "prompt_tokens_details": {"cached_tokens": 11904},
                }
            },
        )

        usage = extract_token_usage(message)

        self.assertEqual(usage["cache_hit_tokens"], 11904)
        self.assertEqual(usage["cache_miss_tokens"], 12016 - 11904)


if __name__ == "__main__":
    unittest.main()
