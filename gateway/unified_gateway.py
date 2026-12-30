"""Router for single_agent (HTTP) and direct_llm (in-process) backends."""

from __future__ import annotations

import asyncio
import json
import logging
import os
import re
from collections.abc import AsyncIterator
from dataclasses import dataclass, field
from typing import TYPE_CHECKING, Any

import httpx
from fastapi import HTTPException, Request
from starlette.responses import StreamingResponse

from shared.llm_util import LlmUtil
from gateway.skill_handle import SkillDescriptionService
from shared.pg_db_util import PgDbUtil
from shared import judgement as judgement_lib

if TYPE_CHECKING:
    from workflow.direct_llm.entity.chat_request import ChatRequest

logger = logging.getLogger(__name__)

DEFAULT_ROUTE_THRESHOLD = 65
SINGLE_AGENT_CHAT_PATH = "/api/partner/chat"
DIRECTLLM_CHAT_PATH = "/fast_direct_llm"

#: 候选池最多记多少条技能。超出的在 constraints 里写明总数 —— 截断了就得说截断了。
MAX_JUDGEMENT_CANDIDATES = 50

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


def _principal_tenant(request: Request) -> dict[str, Any]:
    """请求里的租户上下文。

    ``tenant_uuid`` 取自已验签 JWT 的 claim —— 跨产品汇总按这一列对齐。
    拿不到就留空，不猜：没有依据的键比空键更糟。
    """
    principal = getattr(request.state, "principal", None) or {}
    raw = principal.get("raw") or {}
    return {
        "tenant_id": principal.get("tenant_id"),
        "tenant_uuid": raw.get("tenant_uuid"),
    }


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


def _internal_token() -> str:
    """内部共享令牌（与 Console / direct_llm 共用同一把）。

    代理到 direct_llm 时由网关注入 —— 浏览器拿不到这把密钥，
    所以聊天入口不能直接对外暴露。
    """
    return (os.getenv("AGENTICORCHA_FIP_API_TOKEN") or "").strip()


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


#: 技能描述里能当「说明」用的字段名。生产返回的是结构化记录，字段名各版本不一。
_DESCRIPTION_KEYS = (
    "description",
    "desc",
    "description_cn",
    "name_cn",
    "summary",
    "描述",
    "技能描述",
)

#: 触发词字段名 —— 只认结构化字段。
_TRIGGER_KEYS = ("triggers", "trigger_words", "triggerWords", "触发词")


def _candidate_attributes(description: Any, skill_text: str) -> dict[str, Any]:
    """候选的说明属性 —— 如实说这个候选是什么。

    触发词只从**结构化字段**取。技能描述在生产里是结构化记录，
    拿整条记录序列化后的 JSON 当「触发词」记进留痕，事后看是一坨噪音 ——
    更糟的是它看着像依据，其实不是。
    """
    excerpt = ""
    triggers: list[str] = []

    if isinstance(description, dict):
        for key in _DESCRIPTION_KEYS:
            value = description.get(key)
            if isinstance(value, str) and value.strip():
                excerpt = value.strip()
                break
        for key in _TRIGGER_KEYS:
            value = description.get(key)
            if isinstance(value, list):
                triggers = [str(v).strip() for v in value if str(v).strip()]
                break
            if isinstance(value, str) and value.strip():
                triggers = [p.strip() for p in re.split(r"[、,，]", value) if p.strip()]
                break
    elif isinstance(description, str):
        excerpt = description.strip()

    if not excerpt:
        excerpt = skill_text

    attrs: dict[str, Any] = {"description_excerpt": excerpt[:200]}
    if triggers:
        attrs["triggers"] = triggers[:20]
    return attrs


@dataclass
class _SkillMatch:
    """一次技能匹配判定的结果与依据。

    判据本身是规则（相似度 + 触发词加权 + 阈值）；规则分不够时用 LLM 做
    二次语义消歧 —— 那一步是模型判定。两段谁定下的答案，``method`` 就写谁。
    """

    skill_name: str | None = None
    score: float = 0.0
    candidates: list[dict[str, Any]] = field(default_factory=list)
    method: str = "rule"
    rationale: str | None = None
    llm_checked: bool = False
    llm_candidates: list[str] = field(default_factory=list)
    error: str | None = None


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

    async def choose_route(
        self,
        payload: dict[str, Any],
        tenant: dict[str, Any] | None = None,
    ) -> tuple[str, dict[str, Any]]:
        query = self._query_text(payload)
        has_choose_skill, skill_name = await self.has_at_skill(payload)
        if has_choose_skill:
            # 客户端点名了技能 —— 那是透传，不是判定，不落判断留痕。
            return "single_agent", {
                "reason": "skill_match",
                "skill": skill_name,
                "score": 100.0,
                "threshold": self.threshold,
            }
        match = await self._match_skill(query, payload)
        self._record_route_judgement(query, payload, match, tenant)
        if match.skill_name and match.score >= self.threshold:
            return "single_agent", {
                "reason": "skill_match",
                "skill": match.skill_name,
                "score": round(match.score, 2),
                "threshold": self.threshold,
            }

        return "direct_llm", {
            "reason": "no_skill_match",
            "skill": match.skill_name,
            "score": round(match.score, 2),
            "threshold": self.threshold,
        }

    def _route_rule_ref(self) -> str:
        """路由判据的内容指纹 —— 阈值变了、算法变了，指纹就变。

        指纹证明「这次是按哪套判据判的」，不证明「这套判据是对的」。
        """
        return judgement_lib.fingerprint_of({
            "algorithm": "similarity_with_trigger_weight",
            "threshold": self.threshold,
            "trigger_exact_hit_floor": DEFAULT_ROUTE_THRESHOLD,
            "llm_disambiguation": {"enabled": True, "baseline": 30},
        })

    def _record_route_judgement(
        self,
        query: str,
        payload: dict[str, Any],
        match: _SkillMatch,
        tenant: dict[str, Any] | None,
    ) -> None:
        """把这次技能路由判定落成判断留痕。

        这是本产品**唯一**真做了方案选择的地方：用户可用技能进候选池，
        规则分（相似度 + 触发词加权）先筛，规则分不够时交 LLM 语义消歧，
        选出一个技能送 single_agent。
        """
        try:
            conversation_id = self._field(payload, "conversation_id", "conversationId")
            env = self._field(payload, "env")
            # 租户取自已验签身份，请求体里的 enterprise_id 只是业务参数 ——
            # 拿它当租户键，等于让调用方自己声明自己属于哪个租户。
            verified_tenant_id = (tenant or {}).get("tenant_id")
            tenant_id = str(verified_tenant_id) if verified_tenant_id is not None else None
            tenant_uuid = (tenant or {}).get("tenant_uuid")
            body_enterprise_id = self._field(env, "enterprise_id", "enterpriseId")
            if (
                tenant_id is not None
                and body_enterprise_id is not None
                and str(body_enterprise_id) != tenant_id
            ):
                logger.warning(
                    "route judgement: body enterprise_id=%s 与已验签 tenant_id=%s 不一致，"
                    "留痕按已验签租户记",
                    body_enterprise_id,
                    tenant_id,
                )

            is_mock = bool(
                getattr(SkillDescriptionService, "_use_mock", False)
            )

            constraints = [
                f"路由判据：相似度 + 触发词加权，阈值 {self.threshold}"
                f"（触发词完全命中时保底 {DEFAULT_ROUTE_THRESHOLD}）",
                f"候选池：{len(match.candidates)} 个用户可用技能",
            ]
            if match.llm_checked:
                constraints.append(
                    f"规则分不足，{len(match.llm_candidates)} 个候选进入 LLM 语义消歧"
                )
            if match.error:
                constraints.append(f"未完成判定：{match.error}")

            tradeoffs: list[dict[str, Any]] = []
            selected_id = judgement_lib.selected_candidate_id(match.candidates)
            if len(match.candidates) > 1:
                rejected = [
                    c["candidate_id"]
                    for c in match.candidates
                    if not c.get("selected")
                ]
                tradeoffs.append(judgement_lib.tradeoff(
                    "skill_route",
                    f"选中「{selected_id}」" if selected_id else "没有技能入选，转 direct_llm",
                    rejected,
                    match.rationale or "没有给出理由",
                ))

            doc = judgement_lib.build_judgement(
                judgement_id=judgement_lib.new_judgement_id(),
                produced_at=judgement_lib.utc_now(),
                method=match.method,
                rule_ref=self._route_rule_ref() if match.method == "rule" else None,
                input_refs=[
                    judgement_lib.resource_ref(
                        "conversation",
                        str(conversation_id) if conversation_id is not None else "unknown",
                        judgement_lib.utc_now().isoformat(),
                    )
                ],
                constraints=constraints,
                candidates=match.candidates,
                tradeoffs=tradeoffs,
                summary=(
                    f"技能路由：{'命中「%s」' % selected_id if selected_id else '没有技能命中，转 direct_llm'}"
                    f"，最高规则分 {round(match.score, 2)}，阈值 {self.threshold}"
                    f"（{match.method}）"
                ),
                action_type="skill_route_selected",
                rejected_reason=(
                    None if selected_id else (match.rationale or match.error or "没有技能命中")
                ),
                is_mock=is_mock,
                mock_reason=(
                    "技能候选来自 USE_MOCK_SKILLS 的模拟数据，判定建立在假候选上"
                    if is_mock
                    else "候选来自真实的用户可用技能列表，规则分与语义消歧都是真实计算"
                ),
                principal_type="service",
                principal_id="agenticorcha.gateway",
                display_name="网关技能路由",
            )
            judgement_lib.record_judgement(
                doc,
                tenant_id=tenant_id,
                tenant_uuid=tenant_uuid,
                subject_type="skill_route",
                subject_id=str(conversation_id) if conversation_id is not None else "unknown",
            )
        except Exception as exc:  # 留痕写失败不能影响路由
            logger.warning("route judgement write failed (ignored): %s", exc)

    async def _match_skill(self, query: str, request: Any) -> _SkillMatch:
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
                return _SkillMatch(
                    error="请求 env 缺 user_id/group_id/enterprise_id，跳过技能匹配"
                )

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
                return _SkillMatch(error="请求 env 的 id 不是整数，跳过技能匹配")

            skills = await asyncio.to_thread(
                SkillDescriptionService.query_user_skill_descriptions,
                user_id=user_id_int,
                group_id=group_id_int,
                enterprise_id=enterprise_id_int,
                is_farm=is_farm,
                conversation_id=str(conversation_id) if conversation_id is not None else None,
            )
            if not skills:
                return _SkillMatch(error="用户可用技能列表为空，没有候选可比")

            best_name: str | None = None
            best_score = 0.0
            # query跟用户可用技能相似度匹配得分较低，需要基于借助llm的语义理解做二次check
            base_line_score = 30
            need_check_skill_list = []
            scored: list[tuple[str, float, Any]] = []

            for skill_name, description in skills.items():
                skill_text = self._skill_text(description)
                score = _skill_match_score(query, skill_text)
                scored.append((str(skill_name), score, description))
                if score > best_score:
                    best_name = str(skill_name)
                    best_score = score

                if score > base_line_score:
                    skill_item = {"skill_name": skill_name, "skill_desc": skill_text}
                    need_check_skill_list.append(skill_item)

            # 如果 最好得分超过阈值，命中技能，直接返回
            if best_score >= self.threshold:
                return _SkillMatch(
                    skill_name=best_name,
                    score=best_score,
                    candidates=self._candidate_pool(scored, best_name),
                    method="rule",
                    rationale=(
                        f"规则分 {round(best_score, 2)} ≥ 阈值 {self.threshold}，"
                        f"技能「{best_name}」命中"
                    ),
                )

            # 基于llm执行二次语义校验
            if need_check_skill_list:
                match_result = await LlmUtil.match_skill(query, need_check_skill_list)
                matched_skill = match_result.get("skill")
                # LLM 给的消歧理由以前在这里被丢掉 —— 「为什么选它不选别的」就此查不到。
                reason = match_result.get("reason")
                llm_candidates = [str(item["skill_name"]) for item in need_check_skill_list]
                if matched_skill and matched_skill != "none":
                    return _SkillMatch(
                        skill_name=str(matched_skill),
                        score=self.threshold,
                        candidates=self._candidate_pool(scored, str(matched_skill)),
                        method="model",
                        rationale=reason,
                        llm_checked=True,
                        llm_candidates=llm_candidates,
                    )
                return _SkillMatch(
                    skill_name=best_name,
                    score=best_score,
                    candidates=self._candidate_pool(scored, None),
                    method="rule",
                    rationale=(
                        f"最高规则分 {round(best_score, 2)} 低于阈值 {self.threshold}，"
                        f"语义校验也未命中"
                    ),
                    llm_checked=True,
                    llm_candidates=llm_candidates,
                )

            return _SkillMatch(
                skill_name=best_name,
                score=best_score,
                candidates=self._candidate_pool(scored, None),
                method="rule",
                rationale=(
                    f"最高规则分 {round(best_score, 2)} 低于阈值 {self.threshold}，"
                    f"且没有候选达到语义校验的入选线 {base_line_score}"
                ),
            )
        except Exception as exc:
            logger.exception("Skill matching failed")
            return _SkillMatch(error=f"{type(exc).__name__}: {exc}"[:200])

    def _candidate_pool(
        self,
        scored: list[tuple[str, float, Any]],
        selected: str | None,
    ) -> list[dict[str, Any]]:
        """候选池：每个被考虑过的技能，带分数与是否被选中。

        没拿到候选的技能也要在 attributes 里说清为什么没拿到 —— 只留赢家，
        事后就分不清「没比过」和「比过了但输了」。
        """
        pool: list[dict[str, Any]] = []
        for name, score, description in scored:
            if len(pool) >= MAX_JUDGEMENT_CANDIDATES:
                break
            is_selected = selected is not None and name == selected
            attributes = _candidate_attributes(description, self._skill_text(description))
            if not is_selected:
                if selected is None:
                    attributes["rejected_reason"] = "没有技能入选，转 direct_llm"
                elif score < self.threshold:
                    attributes["rejected_reason"] = (
                        f"规则分 {round(score, 2)} 未达阈值 {self.threshold}"
                    )
                else:
                    attributes["rejected_reason"] = "有更高分或语义校验选中的技能"
            pool.append(
                judgement_lib.candidate(name, name, round(score, 2), is_selected, attributes)
            )
        return pool

    async def _proxy_post(
        self,
        url: str,
        request: Request,
        body: bytes,
        internal_token: str = "",
    ) -> StreamingResponse:
        if self._client is None:
            await self.startup()
        assert self._client is not None

        headers = _ensure_request_headers(_forward_request_headers(request.headers), body)
        if internal_token:
            # direct_llm 要求 X-Internal-Token。客户端带来的同名头一律丢掉 ——
            # 网关注入的这一把才是服务端配置的那一把，不能让外部覆盖。
            headers = {
                k: v for k, v in headers.items() if k.lower() != "x-internal-token"
            }
            headers["X-Internal-Token"] = internal_token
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
                route, metadata = await self.choose_route(payload, _principal_tenant(request))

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

        internal_token = ""
        if route == "single_agent":
            if not self.single_agent_url:
                raise HTTPException(status_code=503, detail="SINGLE_AGENT_URL is not configured")
            url = _join_url(self.single_agent_url, SINGLE_AGENT_CHAT_PATH)
        else:
            if not self.direct_llm_url:
                raise HTTPException(status_code=503, detail="DIRECTLLM_URL is not configured")
            url = _join_url(self.direct_llm_url, DIRECTLLM_CHAT_PATH)
            # direct_llm 现在要求内部令牌 —— 浏览器拿不到这把共享密钥，
            # 由网关注入（服务端到服务端，密钥不落到客户端手里）。
            internal_token = _internal_token()

        return await self._proxy_post(url, request, body, internal_token=internal_token)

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
