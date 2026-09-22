"""Normalize and accumulate LLM token usage metadata."""

from __future__ import annotations

from typing import Any

TOKEN_USAGE_FIELDS = (
    "input_tokens",
    "output_tokens",
    "total_tokens",
    "cache_hit_tokens",
    "cache_miss_tokens",
    "cache_write_tokens",
)


def empty_token_usage() -> dict[str, int]:
    """Return a zeroed token usage object."""
    return {field: 0 for field in TOKEN_USAGE_FIELDS}


def normalize_token_usage(raw: dict[str, Any] | None) -> dict[str, int]:
    """Return only known usage fields coerced to non-negative integers."""
    usage = empty_token_usage()
    if not isinstance(raw, dict):
        return usage
    for field in TOKEN_USAGE_FIELDS:
        usage[field] = _to_int(raw.get(field))
    if usage["total_tokens"] <= 0:
        usage["total_tokens"] = usage["input_tokens"] + usage["output_tokens"]
    _infer_cache_miss_tokens(usage)
    return usage


def add_token_usage(left: dict[str, Any] | None, right: dict[str, Any] | None) -> dict[str, int]:
    """Add two usage objects."""
    lhs = normalize_token_usage(left)
    rhs = normalize_token_usage(right)
    usage = {field: lhs[field] + rhs[field] for field in TOKEN_USAGE_FIELDS}
    # Re-derive miss from totals so multi-call rounds stay consistent:
    # calls without cache activity leave miss=0, which would otherwise make
    # hit+miss < input after aggregation.
    _infer_cache_miss_tokens(usage)
    return usage


def diff_token_usage(total: dict[str, Any] | None, previous: dict[str, Any] | None) -> dict[str, int]:
    """Return non-negative difference between two usage objects."""
    current = normalize_token_usage(total)
    before = normalize_token_usage(previous)
    return {field: max(0, current[field] - before[field]) for field in TOKEN_USAGE_FIELDS}


def has_token_usage(usage: dict[str, Any] | None) -> bool:
    """Return whether a usage object has any non-zero field."""
    normalized = normalize_token_usage(usage)
    return any(value > 0 for value in normalized.values())


def token_usage_message_key(message: Any) -> str:
    """Build a stable-ish key for an AI message's token usage accounting."""
    message_id = getattr(message, "id", None)
    if message_id:
        return str(message_id)
    response_metadata = getattr(message, "response_metadata", None) or {}
    if isinstance(response_metadata, dict):
        response_id = response_metadata.get("id") or response_metadata.get("response_id")
        if response_id:
            return str(response_id)
    return repr(
        (
            type(message).__name__,
            getattr(message, "content", None),
            getattr(message, "tool_calls", None),
            getattr(message, "usage_metadata", None),
            response_metadata,
        )
    )


def extract_token_usage(message: Any) -> dict[str, int]:
    """Extract normalized token usage from LangChain/OpenAI-compatible messages."""
    usage_metadata = getattr(message, "usage_metadata", None)
    response_metadata = getattr(message, "response_metadata", None) or {}
    additional_kwargs = getattr(message, "additional_kwargs", None) or {}

    candidates: list[dict[str, Any]] = []
    if isinstance(usage_metadata, dict):
        candidates.append(usage_metadata)
    if isinstance(response_metadata, dict):
        candidates.append(response_metadata)
        for key in ("token_usage", "usage"):
            nested = response_metadata.get(key)
            if isinstance(nested, dict):
                candidates.append(nested)
    if isinstance(additional_kwargs, dict):
        for key in ("token_usage", "usage"):
            nested = additional_kwargs.get(key)
            if isinstance(nested, dict):
                candidates.append(nested)

    usage = empty_token_usage()
    for candidate in candidates:
        usage["input_tokens"] = max(
            usage["input_tokens"],
            _first_int(candidate, ("input_tokens", "prompt_tokens")),
        )
        usage["output_tokens"] = max(
            usage["output_tokens"],
            _first_int(candidate, ("output_tokens", "completion_tokens")),
        )
        usage["total_tokens"] = max(
            usage["total_tokens"],
            _first_int(candidate, ("total_tokens",)),
        )
        usage["cache_hit_tokens"] = max(
            usage["cache_hit_tokens"],
            _first_int(
                candidate,
                (
                    "prompt_cache_hit_tokens",
                    "cache_hit_tokens",
                    "cached_tokens",
                    # LongCat may only populate this while top-level cached_tokens stays 0.
                    "effectiveCachedTokens",
                    "cache_read_tokens",
                ),
            ),
            _nested_first_int(
                candidate,
                (
                    ("input_token_details", "cache_read"),
                    ("input_token_details", "cache_hit"),
                    ("input_token_details", "cached_tokens"),
                    ("prompt_tokens_details", "cached_tokens"),
                ),
            ),
        )
        usage["cache_miss_tokens"] = max(
            usage["cache_miss_tokens"],
            _first_int(
                candidate,
                (
                    "prompt_cache_miss_tokens",
                    "cache_miss_tokens",
                    "uncached_tokens",
                ),
            ),
            _nested_first_int(
                candidate,
                (
                    ("input_token_details", "cache_miss"),
                    ("prompt_tokens_details", "uncached_tokens"),
                ),
            ),
        )
        usage["cache_write_tokens"] = max(
            usage["cache_write_tokens"],
            _first_int(
                candidate,
                (
                    "prompt_cache_write_tokens",
                    "cache_write_tokens",
                    "cache_creation_tokens",
                ),
            ),
            _nested_first_int(
                candidate,
                (
                    ("input_token_details", "cache_creation"),
                    ("input_token_details", "cache_write"),
                ),
            ),
        )

    if usage["total_tokens"] <= 0:
        usage["total_tokens"] = usage["input_tokens"] + usage["output_tokens"]
    _infer_cache_miss_tokens(usage)
    return usage


def _infer_cache_miss_tokens(usage: dict[str, int]) -> None:
    """Derive cache miss from the provider billing identity when cache is active.

    LongCat/OpenAI-style responses often omit miss (or leave it 0 on cold calls).
    Their billing docs treat input as ``hit + miss (+ write)``, so when any cache
    activity is present we set::

        miss = input - hit - write

    DeepSeek already reports both hit and miss with the same identity; re-deriving
    is then a no-op. Re-running after multi-call aggregation also folds cold calls
    (miss left at 0) into the billable miss total.
    """
    if usage["input_tokens"] <= 0:
        return
    if usage["cache_hit_tokens"] <= 0 and usage["cache_write_tokens"] <= 0:
        return
    usage["cache_miss_tokens"] = max(
        0,
        usage["input_tokens"]
        - usage["cache_hit_tokens"]
        - usage["cache_write_tokens"],
    )


def _to_int(value: Any) -> int:
    if isinstance(value, bool):
        return int(value)
    if isinstance(value, int):
        return max(0, value)
    if isinstance(value, float):
        return max(0, int(value))
    if isinstance(value, str):
        try:
            return max(0, int(value))
        except ValueError:
            return 0
    return 0


def _first_int(data: dict[str, Any], keys: tuple[str, ...]) -> int:
    for key in keys:
        value = _to_int(data.get(key))
        if value > 0:
            return value
    return 0


def _nested_first_int(data: dict[str, Any], paths: tuple[tuple[str, str], ...]) -> int:
    for outer, inner in paths:
        nested = data.get(outer)
        if not isinstance(nested, dict):
            continue
        value = _to_int(nested.get(inner))
        if value > 0:
            return value
    return 0
