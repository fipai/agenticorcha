"""Dify workflow gateway: adapt Dify SSE to unified chat SSE format."""

from __future__ import annotations

import asyncio
import json
import logging
import os
import time
import uuid
from collections.abc import AsyncIterator
from typing import Any

from fastapi import HTTPException, Request
from starlette.responses import StreamingResponse
import httpx

from .dify_client import DifyApiError, DifyClient
from .dify_session_graph import (
    load_dify_conversation_id,
    save_dify_mapping,
    save_dify_session,
)
from langgraph.graph.state import CompiledStateGraph

logger = logging.getLogger(__name__)

# checkpoint 读写超时，避免 PG 卡住拖死整个 SSE
_CHECKPOINT_TIMEOUT_SEC = float(os.getenv("DIFY_CHECKPOINT_TIMEOUT_SEC", "5"))

_SSE_HEADERS = {
    "Cache-Control": "no-cache",
    "Connection": "keep-alive",
    "X-Accel-Buffering": "no",
    "Content-Type": "text/event-stream; charset=utf-8",
}


def _sse_frame(body: dict[str, Any]) -> str:
    """Match direct_llm SSE frame format (JSON + double newline)."""
    return json.dumps(body, ensure_ascii=False) + "\n\n"


def _question_id(feedback_id: str) -> str:
    return feedback_id.split("#")[-1] if feedback_id else ""


def _resolve_conversation_id(payload: dict[str, Any], feedback_id: str) -> str:
    """Resolve a stable conversation_id before streaming starts.

    Priority: request.conversation_id → feedback_id prefix (before '#') → new UUID.
    """
    for name in ("conversation_id", "conversationId"):
        value = payload.get(name)
        if value is not None and str(value).strip():
            return str(value).strip()

    if feedback_id and "#" in feedback_id:
        prefix = feedback_id.split("#", 1)[0].strip()
        if prefix:
            return prefix

    return str(uuid.uuid4())


class DifyGateway:
    """Bridge Dify chat/workflow APIs to the /api/v1/chat SSE message schema."""

    # 探测结果缓存（避免每个 chat 请求都重打一次 health）
    _PROBE_TTL_SEC = 60.0
    _PROBE_TIMEOUT_SEC = 2.0

    def __init__(self) -> None:
        self.base_url = os.getenv("DIFY_BASE_URL", "http://localhost:81/v1").strip()
        self.default_api_key = os.getenv("DIFY_API_KEY", "").strip()
        self._client = DifyClient(self.base_url, self.default_api_key)
        self._session_graph: CompiledStateGraph | None = None
        self._probe_ok: bool | None = None
        self._probe_at: float = 0.0

    def bind_session_graph(self, graph: CompiledStateGraph | None) -> None:
        """Attach LangGraph session graph (initialized in app lifespan)."""
        self._session_graph = graph

    async def is_reachable(self, *, force: bool = False) -> bool:
        """Quick reachability probe against DIFY_BASE_URL.

        默认 DIFY_BASE_URL=http://localhost:81/v1 在 dev 环境通常未运行。
        没有这个探测，/api/v1/dify/chat 会卡 30s (httpx connect timeout) 才返回错误 SSE。
        探测结果缓存 60s。
        """
        now = time.time()
        if not force and self._probe_ok is not None and (now - self._probe_at) < self._PROBE_TTL_SEC:
            return self._probe_ok

        # 探测 base_url 的根路径（无 auth；Dify 任何状态码都说明端口在听）
        probe_url = self.base_url.rsplit("/", 1)[0] + "/"  # e.g. http://localhost:81/
        try:
            async with httpx.AsyncClient(timeout=self._PROBE_TIMEOUT_SEC) as ac:
                await ac.get(probe_url)
                self._probe_ok = True
        except (httpx.RequestError, httpx.TimeoutException, OSError):
            self._probe_ok = False
        self._probe_at = now
        if not self._probe_ok:
            logger.warning("Dify base_url unreachable: %s", probe_url)
        return self._probe_ok

    async def chat(self, request: Request) -> StreamingResponse:
        body = await request.body()
        try:
            payload = json.loads(body)
        except json.JSONDecodeError as exc:
            raise HTTPException(status_code=400, detail="Request body must be valid JSON") from exc
        if not isinstance(payload, dict):
            raise HTTPException(status_code=400, detail="Request body must be a JSON object")

        # 快速探测 Dify 是否可达：默认 base_url=localhost:81 没起，chat 请求会卡 30s
        if not await self.is_reachable():
            raise HTTPException(
                status_code=503,
                detail=(
                    f"Dify 服务不可达（DIFY_BASE_URL={self.base_url}）。"
                    "请检查 .env.local 中 DIFY_BASE_URL 是否正确，或部署 Dify 后重试。"
                ),
            )

        query = self._query_text(payload)
        if not query:
            raise HTTPException(status_code=400, detail="user_chats must contain a non-empty query")

        feedback_id = str(self._field(payload, "feedback_id", "feedbackId") or "")
        conversation_id = _resolve_conversation_id(payload, feedback_id)
        if not feedback_id:
            feedback_id = conversation_id
        dify_config = self._dify_config(payload)
        api_key = dify_config.get("api_key") or self.default_api_key
        app_type = str(dify_config.get("app_type") or "chat").strip().lower()
        dify_conversation_id = str(dify_config.get("conversation_id") or "")

        # 先打日志再读 checkpoint，避免 PG 夯住时完全无输出
        logger.info(
            "dify chat start conversation_id=%s app_type=%s query=%s "
            "dify_conversation_id_in=%s",
            conversation_id,
            app_type,
            query[:200],
            dify_conversation_id or "(empty)",
        )

        if not dify_conversation_id and self._session_graph is not None:
            try:
                dify_conversation_id = await asyncio.wait_for(
                    load_dify_conversation_id(self._session_graph, conversation_id),
                    timeout=_CHECKPOINT_TIMEOUT_SEC,
                )
            except asyncio.TimeoutError:
                logger.error(
                    "load_dify_conversation_id timeout conversation_id=%s",
                    conversation_id,
                )
                dify_conversation_id = ""
            except Exception:
                logger.exception(
                    "load_dify_conversation_id failed conversation_id=%s",
                    conversation_id,
                )
                dify_conversation_id = ""

        raw_inputs = dify_config.get("inputs")
        inputs = raw_inputs if isinstance(raw_inputs, dict) else {}
        files = self._dify_files(payload, dify_config)

        user = self._dify_user(payload)

        logger.info(
            "dify chat ready conversation_id=%s dify_conversation_id=%s user=%s",
            conversation_id,
            dify_conversation_id or "(new)",
            user,
        )

        return StreamingResponse(
            self._stream_events(
                query=query,
                user=user,
                conversation_id=conversation_id,
                feedback_id=feedback_id,
                api_key=api_key,
                app_type=app_type,
                dify_conversation_id=dify_conversation_id,
                inputs=inputs,
                files=files,
                query_for_cache=query,
            ),
            media_type="text/event-stream",
            headers=_SSE_HEADERS,
        )

    async def _stream_events(
        self,
        *,
        query: str,
        user: str,
        conversation_id: str,
        feedback_id: str,
        api_key: str,
        app_type: str,
        dify_conversation_id: str,
        inputs: dict[str, Any],
        files: list[dict[str, Any]],
        query_for_cache: str,
    ) -> AsyncIterator[str]:
        start_time = time.time()
        token_total: dict[str, int] = {}
        dify_conv_id = dify_conversation_id
        answer_parts: list[str] = []
        stream_failed = False

        yield _sse_frame({
            "type": "start",
            "time": int(start_time),
            "feedback_id": feedback_id,
            "question_id": _question_id(feedback_id),
            "conversation_id": conversation_id,
        })

        try:
            if app_type == "workflow":
                stream = self._client.stream_workflow(
                    inputs={**inputs, "query": query} if "query" not in inputs else inputs,
                    user=user,
                    api_key=api_key,
                )
            else:
                stream = self._client.stream_chat(
                    query=query,
                    user=user,
                    conversation_id=dify_conversation_id,
                    inputs=inputs,
                    files=files or None,
                    api_key=api_key,
                )

            async for event in stream:
                event_type = str(event.get("event") or "")
                # 流式过程中只记录 id，不写 PG（避免单连接/慢库堵住 SSE）
                if event.get("conversation_id") and not dify_conv_id:
                    dify_conv_id = str(event["conversation_id"])
                if event_type in {"message", "agent_message"}:
                    answer = event.get("answer")
                    if answer:
                        answer_parts.append(str(answer))
                        yield _sse_frame({
                            "type": "generating",
                            "feedback_id": feedback_id,
                            "conversation_id": conversation_id,
                            "content": str(answer),
                            "content_type": "text",
                        })
                elif event_type == "text_chunk":
                    data = event.get("data") or {}
                    text = data.get("text") if isinstance(data, dict) else None
                    if text:
                        answer_parts.append(str(text))
                        yield _sse_frame({
                            "type": "generating",
                            "feedback_id": feedback_id,
                            "conversation_id": conversation_id,
                            "content": str(text),
                            "content_type": "text",
                        })
                elif event_type == "agent_thought":
                    thought = event.get("thought") or event.get("tool_input") or ""
                    if thought:
                        yield _sse_frame({
                            "type": "caption",
                            "feedback_id": feedback_id,
                            "conversation_id": conversation_id,
                            "content": str(thought),
                            "content_type": "text",
                        })
                elif event_type in {"message_end", "workflow_finished"}:
                    if event.get("conversation_id"):
                        dify_conv_id = str(event["conversation_id"])
                    usage = self._extract_usage(event)
                    if usage:
                        model_name = "dify"
                        token_total[model_name] = token_total.get(model_name, 0) + usage
                elif event_type == "error":
                    stream_failed = True
                    message = str(event.get("message") or event.get("code") or "Dify stream error")
                    yield _sse_frame({
                        "type": "generating",
                        "feedback_id": feedback_id,
                        "conversation_id": conversation_id,
                        "content": f"发生错误：{message}",
                        "content_type": "text",
                    })

        except DifyApiError as exc:
            stream_failed = True
            logger.exception("Dify API call failed")
            yield _sse_frame({
                "type": "generating",
                "feedback_id": feedback_id,
                "conversation_id": conversation_id,
                "content": f"发生错误：{exc.message}",
                "content_type": "text",
            })
        except Exception:
            stream_failed = True
            logger.exception("Dify stream failed")
            yield _sse_frame({
                "type": "generating",
                "feedback_id": feedback_id,
                "conversation_id": conversation_id,
                "content": "发生错误：Dify 工作流调用失败",
                "content_type": "text",
            })

        final_answer = "".join(answer_parts)
        history_thread_id = dify_conv_id or conversation_id
        if not stream_failed and final_answer and history_thread_id:
            await self._persist_turn(
                conversation_id=conversation_id,
                dify_conversation_id=history_thread_id,
                query=query_for_cache,
                answer=final_answer,
            )
        elif dify_conv_id:
            await self._persist_mapping(conversation_id, dify_conv_id, query_for_cache)

        end_body: dict[str, Any] = {
            "type": "end",
            "time": int(time.time()),
            "feedback_id": feedback_id,
            "question_id": _question_id(feedback_id),
            "conversation_id": conversation_id,
            "token_total": token_total,
        }
        if dify_conv_id or history_thread_id:
            end_id = dify_conv_id or history_thread_id
            end_body["dify_conversation_id"] = end_id
            end_body["messages_url"] = f"/api/v1/dify/conversations/{end_id}/messages"
            end_body["by_agenticorcha_url"] = f"/api/v1/dify/sessions/by-agenticorcha/{conversation_id}"
        yield _sse_frame(end_body)

    async def _persist_mapping(
        self,
        conversation_id: str,
        dify_conversation_id: str,
        query: str,
    ) -> None:
        if self._session_graph is None:
            return
        try:
            await asyncio.wait_for(
                save_dify_mapping(
                    self._session_graph,
                    conversation_id,
                    dify_conversation_id=dify_conversation_id,
                    query=query,
                ),
                timeout=_CHECKPOINT_TIMEOUT_SEC,
            )
        except asyncio.TimeoutError:
            logger.error(
                "save_dify_mapping timeout agenticorcha=%s dify=%s",
                conversation_id,
                dify_conversation_id,
            )
        except Exception:
            logger.exception(
                "save_dify_mapping failed agenticorcha=%s dify=%s",
                conversation_id,
                dify_conversation_id,
            )

    async def _persist_turn(
        self,
        *,
        conversation_id: str,
        dify_conversation_id: str,
        query: str,
        answer: str,
    ) -> None:
        if self._session_graph is None:
            return
        try:
            await asyncio.wait_for(
                save_dify_session(
                    self._session_graph,
                    conversation_id,
                    dify_conversation_id=dify_conversation_id,
                    query=query,
                    answer=answer,
                ),
                timeout=_CHECKPOINT_TIMEOUT_SEC,
            )
            logger.info(
                "dify history saved agenticorcha_conversation_id=%s dify_conversation_id=%s "
                "messages_url=/api/v1/dify/conversations/%s/messages "
                "by_agenticorcha=/api/v1/dify/sessions/by-agenticorcha/%s",
                conversation_id,
                dify_conversation_id,
                dify_conversation_id,
                conversation_id,
            )
        except asyncio.TimeoutError:
            logger.error(
                "save_dify_session timeout agenticorcha=%s dify=%s",
                conversation_id,
                dify_conversation_id,
            )
        except Exception:
            logger.exception(
                "save_dify_session failed agenticorcha=%s dify=%s",
                conversation_id,
                dify_conversation_id,
            )

    @staticmethod
    def _extract_usage(event: dict[str, Any]) -> int:
        metadata = event.get("metadata") or {}
        if isinstance(metadata, dict):
            usage = metadata.get("usage") or {}
            if isinstance(usage, dict):
                total = usage.get("total_tokens")
                if isinstance(total, (int, float)) and total > 0:
                    return int(total)
        data = event.get("data") or {}
        if isinstance(data, dict):
            total = data.get("total_tokens")
            if isinstance(total, (int, float)) and total > 0:
                return int(total)
        return 0

    @staticmethod
    def _dify_files(payload: dict[str, Any], dify_config: dict[str, Any]) -> list[dict[str, Any]]:
        """Build Dify files list from dify.files or user_chats file_url."""
        raw_files = dify_config.get("files")
        if isinstance(raw_files, list) and raw_files:
            return [item for item in raw_files if isinstance(item, dict)]

        files: list[dict[str, Any]] = []
        for chat in payload.get("user_chats") or []:
            if not isinstance(chat, dict):
                continue
            file_url = chat.get("file_url") or chat.get("fileUrl")
            if not file_url:
                continue
            file_type = str(chat.get("file_type") or chat.get("fileType") or "image").lower()
            files.append({
                "type": file_type,
                "transfer_method": "remote_url",
                "url": str(file_url),
            })
        return files

    @staticmethod
    def _non_empty_dict(value: Any) -> dict[str, Any] | None:
        if isinstance(value, dict) and value:
            return value
        return None

    @staticmethod
    def _dify_config(payload: dict[str, Any]) -> dict[str, Any]:
        """Extract Dify config from ext_config.dify; absent ext_config means no overrides."""
        ext_config = DifyGateway._non_empty_dict(payload.get("ext_config"))
        if ext_config is not None:
            dify = ext_config.get("dify")
            return dify if isinstance(dify, dict) else {}

        # Legacy top-level dify block (backward compatible)
        dify = payload.get("dify")
        if isinstance(dify, dict):
            return dify

        return {
            "api_key": payload.get("dify_api_key") or payload.get("api_key"),
            "app_type": payload.get("dify_app_type") or payload.get("app_type"),
            "conversation_id": payload.get("dify_conversation_id"),
            "inputs": payload.get("dify_inputs") or payload.get("inputs"),
        }

    @staticmethod
    def _dify_user(payload: dict[str, Any]) -> str:
        env = payload.get("env") or {}
        user_id = None
        if isinstance(env, dict):
            user_id = env.get("userId") or env.get("user_id")
        if user_id is not None:
            return str(user_id)
        conversation_id = payload.get("conversation_id") or payload.get("conversationId")
        if conversation_id:
            return str(conversation_id)
        return "agenticorcha-user"

    @staticmethod
    def _query_text(payload: dict[str, Any]) -> str:
        user_chats = payload.get("user_chats") or []
        for chat in reversed(user_chats):
            if isinstance(chat, dict):
                content = chat.get("content", "")
            else:
                content = getattr(chat, "content", "")
            if content:
                return str(content)
        return ""

    @staticmethod
    def _field(source: Any, *names: str) -> Any:
        if source is None:
            return None
        for name in names:
            if isinstance(source, dict) and name in source:
                return source[name]
            if hasattr(source, name):
                return getattr(source, name)
        return None
