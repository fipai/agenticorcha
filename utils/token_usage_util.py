"""Token 用量提取与累积工具。

参考 agenticorcha/token_usage.py，从 LangChain/OpenAI 兼容的
AIMessage 中提取 token 用量，支持多种 provider 格式（OpenAI、Anthropic 等），
包括 cache 相关字段。
"""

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


def normalize_token_usage(raw: dict[str, Any] | None) -> dict[str, int]:
    """Return only known usage fields coerced to non-negative integers."""
    usage = empty_token_usage()
    if not isinstance(raw, dict):
        return usage
    for field in TOKEN_USAGE_FIELDS:
        usage[field] = _to_int(raw.get(field))
    if usage["total_tokens"] <= 0:
        usage["total_tokens"] = usage["input_tokens"] + usage["output_tokens"]
    return usage


def add_token_usage(left: dict[str, Any] | None, right: dict[str, Any] | None) -> dict[str, int]:
    """Add two usage objects."""
    lhs = normalize_token_usage(left)
    rhs = normalize_token_usage(right)
    return {field: lhs[field] + rhs[field] for field in TOKEN_USAGE_FIELDS}


def extract_token_usage(message: Any) -> dict[str, int]:
    """从 LangChain/OpenAI 兼容的 AIMessage 中提取 token 用量。"""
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
                ("prompt_cache_hit_tokens", "cache_hit_tokens", "cached_tokens"),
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
                ("prompt_cache_miss_tokens", "cache_miss_tokens", "uncached_tokens"),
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
                ("prompt_cache_write_tokens", "cache_write_tokens", "cache_creation_tokens"),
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
    return usage


def has_token_usage(usage: dict[str, Any] | None) -> bool:
    """Return whether a usage object has any non-zero field."""
    normalized = normalize_token_usage(usage)
    return any(value > 0 for value in normalized.values())


def extract_model_name(message: Any) -> str:
    """从 AIMessage 中提取模型名称。"""
    # 优先从 response_metadata 中获取
    response_metadata = getattr(message, "response_metadata", None) or {}
    if isinstance(response_metadata, dict):
        model_name = response_metadata.get("model_name") or response_metadata.get("model")
        if isinstance(model_name, str) and model_name.strip():
            return model_name.strip()

    # 从 LangChain 的 llm_output 中获取
    llm_output = response_metadata.get("llm_output")
    if isinstance(llm_output, dict):
        model_name = llm_output.get("model_name")
        if isinstance(model_name, str) and model_name.strip():
            return model_name.strip()

    return "unknown"
