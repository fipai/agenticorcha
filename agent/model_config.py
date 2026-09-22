"""Load and validate LLM definitions for the agent gateway."""

from __future__ import annotations

import json
import os
from dataclasses import dataclass
from pathlib import Path
from typing import Any

PROJECT_ROOT = Path(__file__).resolve().parent
DEFAULT_MODELS_PATH = PROJECT_ROOT / "config" / "models.json"


@dataclass(frozen=True)
class ModelConfig:
    """OpenAI-compatible chat model endpoint for one agent instance."""

    model_id: str
    display_name: str
    base_url: str
    model: str
    api_key: str
    channel: str = ""
    thinking: dict[str, Any] | None = None
    reasoning_effort: str = ""
    system_messages_at_start_only: bool = False
    context_window_tokens: int | None = None
    compression_threshold_ratio: float = 0.95
    compression_recent_turns: int = 5
    compression_summary_max_chars: int = 300
    max_consecutive_tool_failures: int = 10

    def request_extra_body(self) -> dict[str, Any]:
        """Optional ``extra_body`` fields for chat completions (e.g. DeepSeek thinking)."""
        if self.thinking is None:
            return {}
        return {"thinking": self.thinking}

    def chat_model_init_kwargs(self) -> dict[str, Any]:
        """Keyword args for :class:`ChatOpenAI` construction from this config."""
        kwargs: dict[str, Any] = {}
        if self.reasoning_effort:
            kwargs["reasoning_effort"] = self.reasoning_effort
        extra_body = self.request_extra_body()
        if extra_body:
            kwargs["extra_body"] = extra_body
        return kwargs


def _optional_thinking(entry: dict[str, object]) -> dict[str, Any] | None:
    if "thinking" not in entry or entry["thinking"] is None:
        return None
    value = entry["thinking"]
    if not isinstance(value, dict):
        msg = "thinking must be an object"
        raise ValueError(msg)
    return dict(value)


def _optional_string_field(entry: dict[str, object], field: str) -> str:
    if field not in entry or entry[field] in (None, ""):
        return ""
    return str(entry[field]).strip()


def _resolve_field(entry: dict[str, object], field: str) -> str:
    env_key = entry.get(f"{field}_env")
    if env_key is not None:
        if not isinstance(env_key, str) or not env_key.strip():
            msg = f"{field}_env must be a non-empty string"
            raise ValueError(msg)
        value = os.environ.get(env_key.strip(), "").strip()
        if not value:
            msg = f"environment variable {env_key.strip()!r} is not set"
            raise ValueError(msg)
        return value
    if field not in entry:
        msg = f"missing required field {field!r} (or {field}_env)"
        raise ValueError(msg)
    return str(entry[field]).strip()


def _positive_int(
    entry: dict[str, object],
    field: str,
    *,
    default: int,
) -> int:
    value = entry.get(field, default)
    try:
        parsed = int(value)  # type: ignore[arg-type]
    except (TypeError, ValueError) as exc:
        msg = f"{field} must be a positive integer"
        raise ValueError(msg) from exc
    if parsed <= 0:
        msg = f"{field} must be a positive integer"
        raise ValueError(msg)
    return parsed


def _optional_positive_int(entry: dict[str, object], field: str) -> int | None:
    if field not in entry or entry[field] in (None, ""):
        return None
    return _positive_int(entry, field, default=1)


def _optional_ratio(
    entry: dict[str, object],
    field: str,
    *,
    default: float,
) -> float:
    value = entry.get(field, default)
    try:
        parsed = float(value)  # type: ignore[arg-type]
    except (TypeError, ValueError) as exc:
        msg = f"{field} must be a number between 0 and 1"
        raise ValueError(msg) from exc
    if not 0 < parsed <= 1:
        msg = f"{field} must be a number between 0 and 1"
        raise ValueError(msg)
    return parsed


def _env_positive_int(name: str, *, default: int) -> int:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    try:
        parsed = int(raw)
    except ValueError as exc:
        msg = f"{name} must be a positive integer"
        raise ValueError(msg) from exc
    if parsed <= 0:
        msg = f"{name} must be a positive integer"
        raise ValueError(msg)
    return parsed


def _env_optional_positive_int(name: str) -> int | None:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return None
    return _env_positive_int(name, default=1)


def _env_optional_ratio(name: str, *, default: float) -> float:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    try:
        parsed = float(raw)
    except ValueError as exc:
        msg = f"{name} must be a number between 0 and 1"
        raise ValueError(msg) from exc
    if not 0 < parsed <= 1:
        msg = f"{name} must be a number between 0 and 1"
        raise ValueError(msg)
    return parsed


def load_models(
    path: Path | None = None,
    *,
    validate_non_empty: bool = True,
) -> dict[str, ModelConfig]:
    """Load model configs from JSON keyed by model_id."""
    config_path = path or DEFAULT_MODELS_PATH
    if not config_path.is_file():
        return _fallback_env_model()

    raw = json.loads(config_path.read_text(encoding="utf-8"))
    if not isinstance(raw, dict) or not raw:
        msg = "models.json must be a non-empty JSON object keyed by model_id"
        raise ValueError(msg)

    models: dict[str, ModelConfig] = {}
    for model_id, entry in raw.items():
        if model_id.startswith("_"):
            continue
        if not isinstance(entry, dict):
            msg = f"model {model_id!r} must be an object"
            raise ValueError(msg)
        display_name = str(entry.get("display_name", model_id))
        base_url = _resolve_field(entry, "base_url")
        model = _resolve_field(entry, "model")
        api_key = _resolve_field(entry, "api_key")
        channel = str(entry.get("channel", "")).strip()
        thinking = _optional_thinking(entry)
        reasoning_effort = _optional_string_field(entry, "reasoning_effort")
        system_messages_at_start_only = bool(
            entry.get("system_messages_at_start_only", False)
        )
        context_window_tokens = _optional_positive_int(entry, "context_window_tokens")
        compression_threshold_ratio = _optional_ratio(
            entry,
            "compression_threshold_ratio",
            default=0.95,
        )
        compression_recent_turns = _positive_int(
            entry,
            "compression_recent_turns",
            default=5,
        )
        compression_summary_max_chars = _positive_int(
            entry,
            "compression_summary_max_chars",
            default=300,
        )
        max_consecutive_tool_failures = _positive_int(
            entry,
            "max_consecutive_tool_failures",
            default=10,
        )
        if validate_non_empty and (not base_url or not model):
            msg = f"model {model_id!r} requires base_url and model"
            raise ValueError(msg)
        models[model_id] = ModelConfig(
            model_id=model_id,
            display_name=display_name,
            base_url=base_url,
            model=model,
            api_key=api_key,
            channel=channel,
            thinking=thinking,
            reasoning_effort=reasoning_effort,
            system_messages_at_start_only=system_messages_at_start_only,
            context_window_tokens=context_window_tokens,
            compression_threshold_ratio=compression_threshold_ratio,
            compression_recent_turns=compression_recent_turns,
            compression_summary_max_chars=compression_summary_max_chars,
            max_consecutive_tool_failures=max_consecutive_tool_failures,
        )

    if not models:
        msg = "models.json has no model entries"
        raise ValueError(msg)
    return models


def _fallback_env_model() -> dict[str, ModelConfig]:
    """Single model from LOCAL_MODEL_* when config file is absent."""
    return {
        "default": ModelConfig(
            model_id="default",
            display_name="Default (env)",
            base_url=os.environ.get("LOCAL_MODEL_BASE_URL", "http://localhost:8000/v1"),
            model=os.environ.get("LOCAL_MODEL_NAME", "your-model-name"),
            api_key=os.environ.get("LOCAL_MODEL_API_KEY", "not-needed"),
            system_messages_at_start_only=(
                os.environ.get("LOCAL_MODEL_SYSTEM_MESSAGES_AT_START_ONLY", "")
                .strip()
                .lower()
                in {"1", "true", "yes", "on"}
            ),
            context_window_tokens=_env_optional_positive_int("LOCAL_MODEL_CONTEXT_WINDOW_TOKENS"),
            compression_threshold_ratio=_env_optional_ratio(
                "LOCAL_MODEL_COMPRESSION_THRESHOLD_RATIO",
                default=0.95,
            ),
            compression_recent_turns=_env_positive_int(
                "LOCAL_MODEL_COMPRESSION_RECENT_TURNS",
                default=5,
            ),
            compression_summary_max_chars=_env_positive_int(
                "LOCAL_MODEL_COMPRESSION_SUMMARY_MAX_CHARS",
                default=300,
            ),
            max_consecutive_tool_failures=_env_positive_int(
                "LOCAL_MODEL_MAX_CONSECUTIVE_TOOL_FAILURES",
                default=10,
            ),
        )
    }


def default_model_id(models: dict[str, ModelConfig] | None = None) -> str:
    """Return the configured default model id."""
    explicit = os.environ.get("DEFAULT_MODEL_ID", "").strip()
    registry = models if models is not None else load_models()
    if explicit:
        if explicit not in registry:
            msg = f"unknown DEFAULT_MODEL_ID: {explicit!r}"
            raise ValueError(msg)
        return explicit
    if "default" in registry:
        return "default"
    return sorted(registry.keys())[0]


def get_model(model_id: str, models: dict[str, ModelConfig] | None = None) -> ModelConfig:
    """Return a model config or raise KeyError."""
    registry = models if models is not None else load_models()
    if model_id not in registry:
        msg = f"unknown model_id: {model_id!r}"
        raise KeyError(msg)
    return registry[model_id]
