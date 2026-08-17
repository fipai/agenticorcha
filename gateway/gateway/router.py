from __future__ import annotations
"""Gateway Router - unified entry layer.

Architecture:
- direct_llm: handled in gateway
- single_agent / multi_agent: handled by runtime service
"""
import logging
import random
from dataclasses import replace
from typing import AsyncIterator

import httpx

from gateway.channels.channel_base import ChannelResponse, ChatContext
from gateway.channels.direct_llm import DirectLLMChannel
from gateway.logging_config import get_logger
from gateway.settings import settings
from gateway.config_client import get_config_client

logger = get_logger(__name__)

# 简单消息阈值 - 从本地配置中心获取
SIMPLE_EXCLUDE_KEYWORDS = [
    "工作流", "技能", "调用", "tool", "workflow", "agent",
    "分析", "规划", "拆解", "为什么", "讨论",
    "搜索并", "查询并", "计算并", "帮我",
    "多个", "协作", "一起", "分别",
]

MULTI_AGENT_HINT_KEYWORDS = [
    "多智能体", "multi_agent", "协作", "并行", "分工", "planner", "reviewer", "worker",
    "多个角色", "多角色", "拆解并执行", "协同",
]


def is_simple_message(message: str) -> bool:
    """判断是否是简单消息，走通道一（动态获取阈值）"""
    config_client = get_config_client()
    max_len = config_client.get_channel1_max_length()
    if len(message) > max_len:
        return False
    if any(kw in message for kw in SIMPLE_EXCLUDE_KEYWORDS):
        return False
    return True


class GatewayRouter:
    """
    Gateway 路由层：
    - 简单消息 → 本地 DirectLLMChannel
    - 复杂消息 → 代理到 RuntimeEngine
    """

    # Runtime proxy timeout (60s as per Sprint 2 spec)
    RUNTIME_TIMEOUT_SECONDS = 60.0

    def __init__(self):
        self._direct_llm = DirectLLMChannel()
        self._runtime_url = settings.runtime_base_url.rstrip("/")
        self._client: httpx.AsyncClient | None = None

    @property
    def client(self) -> httpx.AsyncClient:
        if self._client is None:
            # 配置连接池限制，避免耗尽文件描述符
            limits = httpx.Limits(
                max_keepalive_connections=20,
                max_connections=100,
                keepalive_expiry=30.0,
            )
            self._client = httpx.AsyncClient(
                timeout=httpx.Timeout(120.0),
                limits=limits,
            )
        return self._client

    def _runtime_client(self) -> httpx.AsyncClient:
        """Dedicated HTTP client for runtime calls with 60s timeout."""
        limits = httpx.Limits(
            max_keepalive_connections=10,
            max_connections=50,
            keepalive_expiry=30.0,
        )
        return httpx.AsyncClient(
            timeout=httpx.Timeout(self.RUNTIME_TIMEOUT_SECONDS),
            limits=limits,
        )

    async def _refresh_runtime_config(self) -> None:
        """Refresh runtime proxy target from local config center."""
        cfg_client = get_config_client()
        runtime_url = cfg_client.get_config("gateway", "runtime_base_url")
        if not isinstance(runtime_url, str) or not runtime_url.strip():
            runtime_url = self._runtime_url

        new_runtime = runtime_url.strip().rstrip("/")
        if new_runtime == self._runtime_url:
            return

        self._runtime_url = new_runtime
        if self._client is not None:
            await self._client.aclose()
            self._client = None

    def _routing_policy(self) -> dict:
        """
        Resolve channel routing policy from config center.
        Returns normalized enabled channels and weights.
        """
        cfg_client = get_config_client()
        cfg = cfg_client.get_channel_config()
        enabled = cfg.get("enabled_channels")
        weights = cfg.get("channel_weights")

        enabled_channels = enabled if isinstance(enabled, list) and enabled else [
            "direct_llm", "single_agent", "multi_agent"
        ]
        if not isinstance(weights, dict):
            weights = {}

        # Normalize to non-negative numeric weights.
        normalized_weights = {}
        for name in ("direct_llm", "single_agent", "multi_agent"):
            val = weights.get(name, 0)
            if isinstance(val, (int, float)) and val > 0:
                normalized_weights[name] = float(val)
            else:
                normalized_weights[name] = 0.0

        routing_rules = cfg.get("routing_rules")
        if not isinstance(routing_rules, dict):
            routing_rules = {}

        return {
            "enabled_channels": [ch for ch in enabled_channels if ch in ("direct_llm", "single_agent", "multi_agent")],
            "channel_weights": normalized_weights,
            "routing_rules": routing_rules,
        }

    @staticmethod
    def _normalize_channel(value: str | None) -> str | None:
        if value in ("direct_llm", "single_agent", "multi_agent"):
            return value
        return None

    def _resolve_scenario(self, message: str, context: ChatContext) -> str | None:
        extra = context.extra if isinstance(context.extra, dict) else {}
        scenario = extra.get("scenario")
        if isinstance(scenario, str) and scenario.strip():
            return scenario.strip().lower()

        lowered = message.lower()
        if any(kw in lowered for kw in ("plan", "planner", "roadmap")) or "规划" in message or "拆解" in message:
            return "planning"
        if any(kw in lowered for kw in ("research", "search", "compare")) or "搜索" in message or "调研" in message:
            return "research"
        return None

    def _choose_complex_channel(self, message: str, context: ChatContext) -> tuple[str, str]:
        """Choose single_agent or multi_agent for non-simple requests."""
        policy = self._routing_policy()
        enabled = set(policy["enabled_channels"])

        candidates = [ch for ch in ("single_agent", "multi_agent") if ch in enabled]
        if not candidates:
            return "single_agent", "fallback_no_complex_candidate"
        if len(candidates) == 1:
            return candidates[0], "single_candidate_enabled"

        rules = policy["routing_rules"] if isinstance(policy.get("routing_rules"), dict) else {}
        tenant_rules = rules.get("tenants", {}) if isinstance(rules.get("tenants"), dict) else {}
        scenario_rules = rules.get("scenarios", {}) if isinstance(rules.get("scenarios"), dict) else {}
        tenant_id = context.tenant_id or "default"
        tenant_rule = tenant_rules.get(tenant_id) if isinstance(tenant_rules.get(tenant_id), dict) else {}
        scenario = self._resolve_scenario(message, context)
        scenario_rule = scenario_rules.get(scenario) if scenario and isinstance(scenario_rules.get(scenario), dict) else {}

        preferred = self._normalize_channel(scenario_rule.get("preferred_channel"))
        if preferred in candidates:
            return preferred, "scenario_rule"

        tenant_default = self._normalize_channel(tenant_rule.get("default_complex_channel"))
        if tenant_default in candidates:
            return tenant_default, "tenant_rule"

        # Strong hint: explicit multi-agent intent.
        if any(kw in message for kw in MULTI_AGENT_HINT_KEYWORDS):
            return "multi_agent", "message_hint"

        weights = policy["channel_weights"]
        weighted_candidates = [ch for ch in candidates if weights.get(ch, 0) > 0]
        if weighted_candidates:
            weighted_values = [weights[ch] for ch in weighted_candidates]
            return random.choices(weighted_candidates, weights=weighted_values, k=1)[0], "weighted_policy"

        # Fallback deterministic tie-breaker when all weights are zero.
        return "single_agent", "fallback_default"

    def _is_direct_llm_enabled(self, context: ChatContext) -> bool:
        policy = self._routing_policy()
        enabled = "direct_llm" in set(policy["enabled_channels"])
        if not enabled:
            return False

        rules = policy["routing_rules"] if isinstance(policy.get("routing_rules"), dict) else {}
        tenant_rules = rules.get("tenants", {}) if isinstance(rules.get("tenants"), dict) else {}
        tenant_id = context.tenant_id or "default"
        tenant_rule = tenant_rules.get(tenant_id) if isinstance(tenant_rules.get(tenant_id), dict) else {}
        if bool(tenant_rule.get("disable_direct_llm")):
            return False
        return True

    async def route(self, message: str, context: ChatContext) -> ChannelResponse:
        """路由决策"""
        await self._refresh_runtime_config()

        # 强制指定通道
        if context.force_channel:
            if context.force_channel not in set(self._routing_policy()["enabled_channels"]):
                logger.warning(
                    "Forced channel is disabled/unknown, fallback to auto route",
                    extra={"force_channel": context.force_channel},
                )
                context = replace(context, force_channel=None)
            if context.force_channel == "direct_llm":
                logger.info(f"Route: channel=direct_llm (forced)", extra={"msg_len": len(message)})
                return await self._direct_llm.invoke(message, context)
            elif context.force_channel in ("single_agent", "multi_agent"):
                logger.info(f"Route: channel={context.force_channel} (forced)", extra={"msg_len": len(message)})
                return await self._proxy_to_runtime(message, context)

        # 简单消息，本地处理
        if is_simple_message(message) and self._is_direct_llm_enabled(context):
            logger.info(f"Route: channel=direct_llm (local)", extra={"msg_len": len(message)})
            return await self._direct_llm.invoke(message, context)

        # 复杂消息，代理到 RuntimeEngine
        try:
            selected_channel, reason = self._choose_complex_channel(message, context)
            next_context = replace(context, force_channel=selected_channel)
            logger.info(
                f"Route: channel={selected_channel} (policy:{reason})",
                extra={"msg_len": len(message), "routing_reason": reason},
            )
            return await self._proxy_to_runtime(message, next_context)
        except Exception as e:
            logger.exception("Runtime proxy failed")
            return ChannelResponse(
                content="",
                channel="error",
                error=f"上游服务错误: {str(e)}",
            )

    async def route_stream(self, message: str, context: ChatContext) -> AsyncIterator[str]:
        """流式路由"""
        await self._refresh_runtime_config()
        if context.force_channel:
            if context.force_channel not in set(self._routing_policy()["enabled_channels"]):
                logger.warning(
                    "Forced stream channel is disabled/unknown, fallback to auto route",
                    extra={"force_channel": context.force_channel},
                )
                context = replace(context, force_channel=None)
            if context.force_channel == "direct_llm":
                logger.info("Stream route: channel=direct_llm (forced)")
                async for chunk in self._direct_llm.stream(message, context):
                    yield chunk
                return
            if context.force_channel in ("single_agent", "multi_agent"):
                logger.info(f"Stream route: channel={context.force_channel} (forced)")
                async for chunk in self._proxy_stream_to_runtime(message, context):
                    yield chunk
                return

        # 简单消息，本地 SSE
        if is_simple_message(message) and self._is_direct_llm_enabled(context):
            logger.info(f"Stream route: channel=direct_llm (local)")
            async for chunk in self._direct_llm.stream(message, context):
                yield chunk
            return

        # 复杂消息，代理到 RuntimeEngine SSE
        selected_channel, reason = self._choose_complex_channel(message, context)
        next_context = replace(context, force_channel=selected_channel)
        logger.info(f"Stream route: channel={selected_channel} (policy:{reason})")
        async for chunk in self._proxy_stream_to_runtime(message, next_context):
            yield chunk

    async def _proxy_to_runtime(self, message: str, context: ChatContext) -> ChannelResponse:
        """Proxy complex channels to runtime service with 60s timeout."""
        payload = {
            "message": message,
            "session_id": context.session_id,
            "user_id": context.user_id,
            "tenant_id": context.tenant_id or "1",
            "stream": context.stream,
            "channel_hint": context.force_channel,
            "context": context.extra,
        }

        runtime_client = self._runtime_client()
        try:
            response = await runtime_client.post(
                f"{self._runtime_url}/runtime/execute",
                json={
                    "tenant_id": payload["tenant_id"],
                    "user_id": payload["user_id"],
                    "session_id": payload["session_id"],
                    "message": payload["message"],
                    "channel_hint": payload["channel_hint"] or "auto",
                    "context": payload["context"] or {},
                },
            )
            response.raise_for_status()
            result = response.json()

            return ChannelResponse(
                content=result.get("content", ""),
                channel=result.get("channel", "runtime"),
                metadata=(result.get("metadata", {}) or {}),
                error=result.get("error"),
            )
        except httpx.TimeoutException:
            logger.warning("Runtime proxy timeout", extra={"timeout": self.RUNTIME_TIMEOUT_SECONDS})
            return ChannelResponse(
                content="",
                channel="error",
                error=f"运行时服务响应超时（{int(self.RUNTIME_TIMEOUT_SECONDS)}秒），请稍后重试",
            )
        except httpx.HTTPStatusError as e:
            logger.warning("Runtime proxy HTTP error", extra={"status": e.response.status_code})
            return ChannelResponse(
                content="",
                channel="error",
                error=f"运行时服务错误: {e.response.status_code}",
            )
        except Exception as e:
            logger.exception("Runtime proxy failed")
            return ChannelResponse(
                content="",
                channel="error",
                error=f"运行时服务不可用: {str(e)}",
            )
        finally:
            await runtime_client.aclose()

    async def _proxy_stream_to_runtime(self, message: str, context: ChatContext) -> AsyncIterator[str]:
        """Proxy stream to runtime with 60s timeout; degrade to one-shot SSE on failure."""
        result = await self._proxy_to_runtime(message, context)
        if result.error:
            yield f"event: error\ndata: {result.error}\n\n"
        elif result.content:
            yield f"data: {result.content}\n\n"
        yield "event: done\ndata: \n\n"

    def explain_route(self, message: str, context: ChatContext) -> dict:
        """解释路由决策"""
        policy = self._routing_policy()
        enabled = set(policy["enabled_channels"])
        if context.force_channel:
            return {
                "decision": context.force_channel,
                "reason": "forced_channel" if context.force_channel in enabled else "forced_channel_disabled",
                "message_length": len(message),
                "enabled_channels": list(enabled),
            }
        if is_simple_message(message) and self._is_direct_llm_enabled(context):
            return {
                "decision": "direct_llm",
                "reason": "simple_message",
                "message_length": len(message),
                "enabled_channels": list(enabled),
            }
        decision, reason = self._choose_complex_channel(message, context)
        return {
            "decision": decision,
            "reason": reason,
            "message_length": len(message),
            "enabled_channels": list(enabled),
            "channel_weights": policy["channel_weights"],
        }

    async def health_check(self) -> dict:
        """健康检查 - 检查所有下游服务，返回详细状态和响应时间"""
        import time as time_module

        await self._refresh_runtime_config()

        async def _check_service(name: str, url: str, timeout: float = 5.0) -> tuple[bool, int | None, str | None]:
            """检查服务健康状态，返回 (ok, response_time_ms, error)"""
            start = time_module.time()
            try:
                resp = await self.client.get(url, timeout=timeout)
                response_time_ms = int((time_module.time() - start) * 1000)
                if resp.status_code == 200:
                    return True, response_time_ms, None
                return False, response_time_ms, f"HTTP {resp.status_code}"
            except Exception as e:
                response_time_ms = int((time_module.time() - start) * 1000)
                return False, response_time_ms, str(e)

        # Check all services concurrently
        runtime_ok, runtime_ms, runtime_err = await _check_service(
            "runtime", f"{self._runtime_url}/runtime/health"
        )
        control_ok, control_ms, control_err = await _check_service(
            "control", f"{settings.control_base_url.rstrip('/')}/health"
        )
        agentbuilder_ok, agentbuilder_ms, agentbuilder_err = await _check_service(
            "agentbuilder", f"{settings.agentbuilder_base_url.rstrip('/')}/health"
        )
        infra_ok, infra_ms, infra_err = await _check_service(
            "infrastructure", f"{settings.infra_base_url.rstrip('/')}/health"
        )

        # Determine overall status
        unhealthy_count = sum(1 for ok, _, _ in [
            (runtime_ok, runtime_ms, runtime_err),
            (control_ok, control_ms, control_err),
            (agentbuilder_ok, agentbuilder_ms, agentbuilder_err),
            (infra_ok, infra_ms, infra_err),
        ] if not ok)

        if unhealthy_count == 0:
            overall_status = "healthy"
        elif unhealthy_count <= 2:
            overall_status = "degraded"
        else:
            overall_status = "unhealthy"

        return {
            # Backward compatible keys
            "gateway": "ok",
            "platform_runtime": "ok" if runtime_ok else "degraded",
            "platform_control": "ok" if control_ok else "degraded",
            "agentbuilder": "ok" if agentbuilder_ok else "degraded",
            "infrastructure": "ok" if infra_ok else "degraded",
            "direct_llm": "ok",
            "adapter": "disabled",
            # New detailed format
            "status": overall_status,
            "services": {
                "platform_runtime": {
                    "status": "ok" if runtime_ok else "degraded",
                    "response_time_ms": runtime_ms,
                    "error": runtime_err,
                },
                "platform_control": {
                    "status": "ok" if control_ok else "degraded",
                    "response_time_ms": control_ms,
                    "error": control_err,
                },
                "agentbuilder": {
                    "status": "ok" if agentbuilder_ok else "degraded",
                    "response_time_ms": agentbuilder_ms,
                    "error": agentbuilder_err,
                },
                "infrastructure": {
                    "status": "ok" if infra_ok else "degraded",
                    "response_time_ms": infra_ms,
                    "error": infra_err,
                },
                "direct_llm": {
                    "status": "ok",
                    "response_time_ms": None,
                    "error": None,
                },
            },
        }


# 全局单例 - 线程安全
import threading

_router_lock = threading.Lock()
_router: GatewayRouter | None = None


def get_router() -> GatewayRouter:
    global _router
    if _router is None:
        with _router_lock:
            # 双重检查锁定
            if _router is None:
                _router = GatewayRouter()
    return _router
