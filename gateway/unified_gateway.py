"""Router for single_agent (HTTP) and direct_llm (in-process) backends."""

from __future__ import annotations

import asyncio
import json
import logging
import os
import re
from collections.abc import AsyncIterator
from typing import TYPE_CHECKING, Any

import httpx
from fastapi import HTTPException, Request
from starlette.responses import StreamingResponse

from shared.llm_util import LlmUtil
from gateway.skill_handle import SkillDescriptionService
from shared.pg_db_util import PgDbUtil

if TYPE_CHECKING:
    from workflow.direct_llm.entity.chat_request import ChatRequest

logger = logging.getLogger(__name__)

DEFAULT_ROUTE_THRESHOLD = 65
SINGLE_AGENT_CHAT_PATH = "/api/partner/chat"
DIRECTLLM_CHAT_PATH = "/fast_direct_llm"

_HOP_BY_HOP_REQUEST_HEADERS = frozenset({
    "host",
    "content-length",
    "transfer-encoding",
    "connection",
    "keep-alive",
    "proxy-authenticate",
    "proxy-authorization",
    "te",
    "trailer",
    "upgrade",
})

_HOP_BY_HOP_RESPONSE_HEADERS = frozenset({
    "transfer-encoding",
    "connection",
    "keep-alive",
    "proxy-authenticate",
    "proxy-authorization",
    "te",
    "trailer",
    "upgrade",
})


def _join_url(base: str, path: str) -> str:
    return f"{base.rstrip('/')}/{path.lstrip('/')}"


def _forward_request_headers(headers: httpx.Headers) -> dict[str, str]:
    return {
        key: value
        for key, value in headers.items()
        if key.lower() not in _HOP_BY_HOP_REQUEST_HEADERS
    }


def _ensure_request_headers(headers: dict[str, str], body: bytes) -> dict[str, str]:
    if body and not any(key.lower() == "content-type" for key in headers):
        headers = dict(headers)
        headers["Content-Type"] = "application/json"
    return headers


def _forward_response_headers(headers: httpx.Headers) -> dict[str, str]:
    return {
        key: value
        for key, value in headers.items()
        if key.lower() not in _HOP_BY_HOP_RESPONSE_HEADERS
    }


def _similarity(a: str, b: str) -> float:
    if not a or not b:
        return 0.0
    try:
        from rapidfuzz import fuzz

        return float(fuzz.WRatio(a, b))
    except Exception:  # noqa: BLE001 - keep routing available without RapidFuzz.
        from difflib import SequenceMatcher

        return SequenceMatcher(None, a.lower(), b.lower()).ratio() * 100.0


_TRIGGER_MARKER = re.compile(r"触发词[：:]\s*")


def _extract_triggers(skill_text: str) -> list[str]:
    for line in skill_text.replace("；", "\n").splitlines():
        if "触发词" not in line:
            continue
        cleaned = _TRIGGER_MARKER.sub("", line, count=1).strip()
        if cleaned:
            return [part.strip() for part in re.split(r"[、,，]", cleaned) if part.strip()]
    return []


def _skill_match_score(query: str, skill_text: str) -> float:
    """Score query against skill description, with extra weight on trigger words."""
    base_score = _similarity(query, skill_text)
    triggers = _extract_triggers(skill_text)
    if not triggers:
        return base_score

    trigger_scores = [_similarity(query, trigger) for trigger in triggers]
    best_trigger_score = max(trigger_scores)

    exact_hit = any(query == trigger for trigger in triggers)
    high_match_ratio = sum(score >= 90 for score in trigger_scores) / len(triggers)

    score = max(base_score, best_trigger_score)
    if exact_hit or high_match_ratio >= 2 / 3:
        score = max(score, DEFAULT_ROUTE_THRESHOLD)
    return score


class UnifiedGateway:
    """Route requests: single_agent over HTTP, direct_llm via in-process DirectLLM.

    Workflow routing uses a lightweight HTTP client to call DirectLLM's /fast_direct_llm
    endpoint via localhost (no network stack, same-process socket).
    This avoids the complexity of instantiating DirectLLM's full DI container.
    """

    def __init__(self) -> None:
        self.threshold = float(
            os.getenv("UNIFIED_SKILL_ROUTE_THRESHOLD", DEFAULT_ROUTE_THRESHOLD)
        )
        self.single_agent_url = os.getenv("SINGLE_AGENT_URL", "").strip()
        self.direct_llm_url = os.getenv("DIRECTLLM_URL", "").strip()
        self._client: httpx.AsyncClient | None = None

    async def startup(self) -> None:
        if self._client is not None:
            return
        self._client = httpx.AsyncClient(
            timeout=httpx.Timeout(600.0, connect=30.0),
            trust_env=False,
        )
        logger.info("SINGLE_AGENT_URL: %s", self.single_agent_url or "(not configured)")
        logger.info("DIRECTLLM_URL (workflow): %s", self.direct_llm_url or "(not configured)")

    async def shutdown(self) -> None:
        if self._client is not None:
            await self._client.aclose()
            self._client = None

    async def has_at_skill(self, payload: Any, version_type: int = 2) -> tuple[bool, str | None]:
        at_skill = self._field(payload, "at_general_skill_info")
        if not at_skill:
            return False, None
        name = self._field(at_skill, "name")
        skill_version = self._field(at_skill, "version_type", "versionType")
        if not name or skill_version is None:
            return False, None
        try:
            if int(skill_version) != version_type:
                return False, None
        except (TypeError, ValueError):
            return False, None
        return True, str(name)

    async def choose_route(self, payload: dict[str, Any]) -> tuple[str, dict[str, Any]]:
        query = self._query_text(payload)
        has_choose_skill, skill_name = await self.has_at_skill(payload)
        if has_choose_skill:
            return "single_agent", {
                "reason": "skill_match",
                "skill": skill_name,
                "score": 100.0,
                "threshold": self.threshold,
            }
        skill_name, score = await self._match_skill(query, payload)
        if skill_name and score >= self.threshold:
            return "single_agent", {
                "reason": "skill_match",
                "skill": skill_name,
                "score": round(score, 2),
                "threshold": self.threshold,
            }

        return "direct_llm", {
            "reason": "no_skill_match",
            "skill": skill_name,
            "score": round(score, 2),
            "threshold": self.threshold,
        }

    async def _match_skill(self, query: str, request: Any) -> tuple[str | None, float]:
        try:
            conversation_id = self._field(request, "conversation_id", "conversationId")
            env = self._field(request, "env")
            user_id = self._field(env, "user_id", "userId")
            group_id = self._field(env, "group_id", "groupId")
            is_farm = self._env_has_field(env, "pig_farm_id", "pigFarmId")
            enterprise_id = self._field(env, "enterprise_id", "enterpriseId")

            if user_id is None or group_id is None or enterprise_id is None:
                logger.warning(
                    "Skip skill matching: user_id, group_id or enterprise_id missing in request env"
                )
                return None, 0.0

            try:
                user_id_int = int(user_id)
                group_id_int = int(group_id)
                enterprise_id_int = int(enterprise_id)
            except (TypeError, ValueError):
                logger.warning(
                    "Skip skill matching: invalid user_id=%s, group_id=%s or enterprise_id=%s",
                    user_id,
                    group_id,
                    enterprise_id,
                )
                return None, 0.0

            skills = await asyncio.to_thread(
                SkillDescriptionService.query_user_skill_descriptions,
                user_id=user_id_int,
                group_id=group_id_int,
                enterprise_id=enterprise_id_int,
                is_farm=is_farm,
                conversation_id=str(conversation_id) if conversation_id is not None else None,
            )
            if not skills:
                return None, 0.0

            best_name: str | None = None
            best_score = 0.0
            # query跟用户可用技能相似度匹配得分较低，需要基于借助llm的语义理解做二次check
            base_line_score = 30
            need_check_skill_list = []

            for skill_name, description in skills.items():
                skill_text = self._skill_text(description)
                score = _skill_match_score(query, skill_text)
                if score > best_score:
                    best_name = str(skill_name)
                    best_score = score

                if score > base_line_score:
                    skill_item = {"skill_name": skill_name, "skill_desc": skill_text}
                    need_check_skill_list.append(skill_item)

            # 如果 最好得分超过阈值，命中技能，直接返回
            if best_score >= self.threshold:
                return best_name, best_score

            # 基于llm执行二次语义校验
            if need_check_skill_list:
                match_result = await LlmUtil.match_skill(query, need_check_skill_list)
                matched_skill = match_result.get("skill")
                if matched_skill and matched_skill != "none":
                    return str(matched_skill), self.threshold

            return best_name, best_score
        except Exception:
            logger.exception("Skill matching failed")
            return None, 0.0

    async def _proxy_post(self, url: str, request: Request, body: bytes) -> StreamingResponse:
        if self._client is None:
            await self.startup()
        assert self._client is not None

        headers = _ensure_request_headers(_forward_request_headers(request.headers), body)
        logger.info("Proxy POST %s body_bytes=%d", url, len(body))
        upstream_request = self._client.build_request(
            "POST",
            url,
            content=body,
            headers=headers,
        )
        try:
            upstream_response = await self._client.send(upstream_request, stream=True)
        except httpx.HTTPError as exc:
            logger.exception("Upstream request failed: %s", url)
            raise HTTPException(
                status_code=502,
                detail=f"Upstream request failed: {exc}",
            ) from exc

        if upstream_response.status_code >= 400:
            error_body = await upstream_response.aread()
            logger.warning(
                "Upstream returned %s for %s: %s",
                upstream_response.status_code,
                url,
                error_body[:2000].decode(errors="replace"),
            )

            async def error_body_iterator() -> AsyncIterator[bytes]:
                yield error_body

            return StreamingResponse(
                error_body_iterator(),
                status_code=upstream_response.status_code,
                headers=_forward_response_headers(upstream_response.headers),
            )

        logger.info(
            "Upstream accepted %s status=%s",
            url,
            upstream_response.status_code,
        )

        async def body_iterator() -> AsyncIterator[bytes]:
            try:
                async for chunk in upstream_response.aiter_bytes():
                    yield chunk
            finally:
                await upstream_response.aclose()

        return StreamingResponse(
            body_iterator(),
            status_code=upstream_response.status_code,
            headers=_forward_response_headers(upstream_response.headers),
        )

    async def chat(self, request: Request) -> StreamingResponse:
        body = await request.body()
        try:
            payload = json.loads(body)
        except json.JSONDecodeError as exc:
            raise HTTPException(status_code=400, detail="Request body must be valid JSON") from exc
        if not isinstance(payload, dict):
            raise HTTPException(status_code=400, detail="Request body must be a JSON object")

        conversation_id = self._field(payload, "conversation_id", "conversationId")

        # UNIFIED_FORCE_ROUTE 覆盖路由（single agent 主链路开关；绕过 pg 路由缓存）
        force_route = os.environ.get("UNIFIED_FORCE_ROUTE", "").strip().lower()
        if force_route in {"single_agent", "direct_llm"}:
            route = force_route
            metadata = {"reason": "env_force", "route_tag": force_route}
        else:
            route_record = await PgDbUtil.get_latest_route(str(conversation_id))
            if route_record:
                route = str(route_record["route_tag"])
                metadata = {
                    "reason": "pg_route_cache",
                    "route_tag": route,
                    "cached_add_datetime": route_record.get("add_datetime"),
                }
            else:
                route, metadata = await self.choose_route(payload)

        user_chats_contents = self._user_chats_contents(payload)
        logger.info(
            "unified chat",
            extra={
                "conversation_id": conversation_id,
                "user_chats_content": user_chats_contents,
                "route": route,
                "metadata": metadata,
                "payload": payload,
            },
        )

        if force_route not in {"single_agent", "direct_llm"}:
            await PgDbUtil.save_route(
                conversation_id=str(conversation_id),
                query=self._query_text(payload),
                route_tag=route,
                his_query_route_info={},
            )

        if route == "single_agent":
            if not self.single_agent_url:
                raise HTTPException(status_code=503, detail="SINGLE_AGENT_URL is not configured")
            url = _join_url(self.single_agent_url, SINGLE_AGENT_CHAT_PATH)
        else:
            if not self.direct_llm_url:
                raise HTTPException(status_code=503, detail="DIRECTLLM_URL is not configured")
            url = _join_url(self.direct_llm_url, DIRECTLLM_CHAT_PATH)

        return await self._proxy_post(url, request, body)

    @staticmethod
    def _user_chats_contents(payload: Any) -> list[str]:
        if isinstance(payload, dict):
            user_chats = payload.get("user_chats") or []
        else:
            user_chats = getattr(payload, "user_chats", None) or []
        contents: list[str] = []
        for chat in user_chats:
            if isinstance(chat, dict):
                content = chat.get("content", "")
            else:
                content = getattr(chat, "content", "")
            if content is not None:
                contents.append(str(content))
        return contents

    @staticmethod
    def _query_text(payload: Any) -> str:
        if isinstance(payload, dict):
            user_chats = payload.get("user_chats") or []
        else:
            user_chats = getattr(payload, "user_chats", None) or []
        for chat in reversed(user_chats):
            if isinstance(chat, dict):
                content = chat.get("content", "")
            else:
                content = getattr(chat, "content", "")
            if content:
                return str(content)
        return ""

    @staticmethod
    def _skill_text(skill: Any) -> str:
        if isinstance(skill, str):
            return skill
        return json.dumps(skill, ensure_ascii=False)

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

    @staticmethod
    def _env_has_field(env: Any, *names: str) -> bool:
        if env is None:
            return False
        if isinstance(env, dict):
            return any(name in env for name in names)

        fields_set = getattr(env, "model_fields_set", None)
        if fields_set is not None:
            return any(name in fields_set for name in names)
        return any(hasattr(env, name) for name in names)
