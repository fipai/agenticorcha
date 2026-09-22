from __future__ import annotations
from contextvars import ContextVar, Token
from dataclasses import dataclass, field
from typing import Any, TYPE_CHECKING

if TYPE_CHECKING:
    from entity.chat_request import ChatRequest


@dataclass
class LlmRequestContext:
    """一次 /channel 请求调用 AI 中台所需的上下文。"""

    bearer_token: str
    session_id: str
    trace_id: str
    system_id: str
    request_type: str = "0"
    llm_cache: dict[str, Any] = field(default_factory=dict, repr=False)


_current_llm_request_context: ContextVar[LlmRequestContext | None] = ContextVar(
    "current_llm_request_context",
    default=None,
)


def get_llm_request_context() -> LlmRequestContext | None:
    return _current_llm_request_context.get()


def set_llm_request_context(context: LlmRequestContext) -> Token:
    return _current_llm_request_context.set(context)


def reset_llm_request_context(token: Token) -> None:
    _current_llm_request_context.reset(token)


def build_llm_request_context(
        request: "ChatRequest",
) -> tuple[LlmRequestContext | None, list[str]]:
    """从已解析请求构造中台上下文，并返回缺失的必填字段。"""
    conversation_id = (request.conversation_id or "").strip()
    feedback_id = (request.feedback_id or "").strip()
    dataset_token = (
        (request.env.dataset_token or "").strip()
        if request.env is not None
        else ""
    )
    system_id = (
        request.ext_config.system_id
        if request.ext_config is not None
        else None
    )

    missing_fields = []
    if not dataset_token:
        missing_fields.append("env.datasetToken")
    if not conversation_id:
        missing_fields.append("conversation_id")
    if not feedback_id:
        missing_fields.append("feedback_id")
    if system_id is None:
        missing_fields.append("ext_config.system_id")

    if missing_fields:
        return None, missing_fields

    return LlmRequestContext(
        bearer_token=dataset_token,
        session_id=conversation_id,
        trace_id=feedback_id,
        system_id=str(system_id),
        request_type="0",
    ), []
