"""Agent gateway: multi-user skills, multi-model agents, multi-turn chat, SSE."""

from __future__ import annotations

import asyncio
import logging
import os
import secrets
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager, nullcontext
from datetime import datetime, timezone
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.responses import StreamingResponse
from fastapi.staticfiles import StaticFiles
from langgraph.checkpoint.base import BaseCheckpointSaver
from urllib.parse import urlparse

import httpx

from pydantic import BaseModel, ConfigDict, Field, model_validator

from agent.aicore_channel import aicore_request_scope, partner_aicore_model_id
from agent.agent_factory import (
    create_sandbox_backend,
    create_shared_sandbox_agent,
    create_skills_deploy_sandbox_backend,
)
from agent.agent_stream import stream_agent
from agent.model_config import ModelConfig, default_model_id, get_model, load_models
from agent.skill_selection import list_skill_catalog, resolve_skill_selection
from agent.skill_catalog import SandboxSkillCatalogError, list_available_skill_names
from agent.file_deploy import SandboxFileDeployError, deploy_file, is_skills_deploy_path
from agent.user_registry import GatewayUser, get_user, resolve_user_registry, try_load_users
from gateway.gateway_logging import (
    configure_gateway_logging,
    format_exception_for_client,
    log_agent_run_error,
    log_models_config,
    log_llm_env_config,
)
from gateway.graceful_shutdown import DrainManager, DrainRejectedError, DrainTicket
from shared.checkpoint_pg_logging import configure_checkpoint_pg_logging
from gateway.inbound_request_log import write_inbound_request_debug_log
from agent.local_command_sandbox import LocalCommandSandbox
from agent.session_checkpointer import (
    PostgresCheckpointPool,
    checkpoint_backend_from_env,
    format_chat_thread_id,
    mask_checkpoint_postgres_url,
    open_checkpointer,
    postgres_uses_connection_pool,
    resolve_checkpoint_db_path,
    resolve_postgres_pool_max_size,
    resolve_postgres_pool_min_size,
)
from agent.session_history import (
    ForkCheckpointWriteError,
    ForkTargetExistsError,
    InvalidBranchIndexError,
    fork_session_for_debug,
    list_user_session_summaries,
    load_session_state,
    load_session_state_from_checkpointer,
    parse_chat_thread_id,
    session_detail_payload,
)
from agent.partner_request import (
    PartnerChatRequest,
    build_skill_display_name_map,
    map_partner_chat,
    partner_question_id,
)
from agent.partner_sandbox import PartnerSandboxError, write_partner_req_json_from_body
from agent.partner_sse import make_partner_on_event
from gateway.sse_stream_log import SseStreamLog, format_sse_data
from agent.skill_access import agent_request_scope

configure_gateway_logging()
configure_checkpoint_pg_logging()
logger = logging.getLogger("agent_gateway")

WEB_DIR = Path(__file__).resolve().parent / "web"
API_TOKEN_ENV = "AGENTICORCHA_API_TOKEN"
INTERNAL_ADMIN_TOKEN_ENV = "AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
WEB_USERNAME_ENV = "AGENTICORCHA_WEB_USERNAME"
WEB_PASSWORD_ENV = "AGENTICORCHA_WEB_PASSWORD"
API_TOKEN_PREFIXES = ("/api/",)
API_TOKEN_PATHS = frozenset(("/files",))
INTERNAL_ADMIN_PATHS = frozenset(
    (
        "/api/admin/drain/start",
        "/api/admin/drain/stop",
        "/api/admin/drain/status",
    )
)
API_TOKEN_PUBLIC_PATHS = frozenset(("/api/auth/status", "/api/auth/login")) | INTERNAL_ADMIN_PATHS
BUSINESS_DRAIN_PATHS = frozenset(("/api/chat", "/api/partner/chat", "/files"))


def chat_thread_id(
    user_id: str,
    session_id: str,
    model_id: str | None = None,
    *,
    checkpointer: BaseCheckpointSaver | None = None,
) -> str:
    """Return checkpoint thread id shared across models for one chat session."""
    del model_id
    return format_chat_thread_id(user_id, session_id, checkpointer=checkpointer)


def _is_mock_chat_enabled() -> bool:
    """M6.6+ Mock 旁路开关 — 给 LOCAL_MODEL_API_KEY 缺失场景用.

    启用条件 (任一):
      - 环境变量 ``MOCK_CHAT`` ∈ ``{'1', 'true', 'yes', 'on'}``
      - ``MOCK_CHAT_ALLOW_EMPTY=1`` 且 ``LOCAL_MODEL_API_KEY`` 为空
        (audit agent 清空 keys 后, ECS 默认行为)
    """
    flag = (os.environ.get("MOCK_CHAT") or "").strip().lower()
    if flag in {"1", "true", "yes", "on"}:
        return True
    if (os.environ.get("MOCK_CHAT_ALLOW_EMPTY") or "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }:
        if not (os.environ.get("LOCAL_MODEL_API_KEY") or "").strip():
            return True
    return False


async def _mock_chat_sse(user_message: str) -> AsyncIterator[str]:
    """M6.6+ Mock SSE 帧序列, 不调 LLM. 让前端看到 chat 流程跑通.

    帧协议跟真实 chat 一致:
      data: {"event": "start", ...}
      data: {"event": "text", "payload": "...", ...}
      data: {"event": "done", "exit_code": 0, ...}
    """
    reply = (
        "⚠️ **MOCK MODE** — 当前没有配置 LLM API key.\n\n"
        f"你说: 「{user_message[:200]}」\n\n"
        "要让 chat 真调用 LLM, 请:\n"
        "1. 用 sops 加密 LOCAL_MODEL_API_KEY (deploy/secrets/README.md)\n"
        "2. 推到 ECS /opt/orcha/deploy/secrets/secrets.enc.env\n"
        "3. 把 /etc/orcha/age.key 放好 (mode 600 root)\n"
        "4. `systemctl restart orcha-gateway.service orcha-direct-llm.service`\n\n"
        "短期应急: `export MOCK_CHAT=0` (留空也行) 让启动日志提示切回 real LLM。"
    )
    yield format_sse_data("start", "", session_id="mock-session")
    # 拆成多 token 模拟流式 (前端 onMessage 期望增量)
    for chunk in _split_text_for_stream(reply, chunk_size=12):
        yield format_sse_data("text", chunk)
        await asyncio.sleep(0.04)
    yield format_sse_data("done", "", exit_code=0, mock=True)


def _split_text_for_stream(text: str, *, chunk_size: int = 12) -> list[str]:
    """按字符拆分, 优先在标点 / 换行处分块, 避免把词拆碎."""
    chunks: list[str] = []
    buf = ""
    for ch in text:
        buf += ch
        if len(buf) >= chunk_size and ch in "。.!?,;\n ":
            chunks.append(buf)
            buf = ""
    if buf:
        chunks.append(buf)
    return chunks


def _configured_api_token() -> str:
    """Return the optional shared API token for gateway endpoints."""
    return os.environ.get(API_TOKEN_ENV, "").strip()


def _configured_internal_admin_token() -> str:
    """Return the internal token used by the front gateway/controller."""
    return os.environ.get(INTERNAL_ADMIN_TOKEN_ENV, "").strip()


def _path_requires_api_token(path: str) -> bool:
    if path in API_TOKEN_PUBLIC_PATHS:
        return False
    if path in API_TOKEN_PATHS:
        return True
    return any(path.startswith(prefix) for prefix in API_TOKEN_PREFIXES)


def _request_api_token(request: Request) -> str:
    authorization = request.headers.get("authorization", "").strip()
    scheme, _, value = authorization.partition(" ")
    if scheme.lower() == "bearer" and value:
        return value.strip()
    return ""


def _request_has_valid_api_token(request: Request) -> bool:
    expected = _configured_api_token()
    if not expected:
        return True
    received = _request_api_token(request)
    return bool(received) and secrets.compare_digest(received, expected)


def _request_has_valid_internal_admin_token(request: Request) -> bool:
    expected = _configured_internal_admin_token()
    if not expected:
        return False
    received = _request_api_token(request)
    return bool(received) and secrets.compare_digest(received, expected)


def _path_is_business_request(path: str) -> bool:
    return path in BUSINESS_DRAIN_PATHS


def _configured_web_credentials() -> tuple[str, str]:
    return (
        os.environ.get(WEB_USERNAME_ENV, "").strip(),
        os.environ.get(WEB_PASSWORD_ENV, ""),
    )


def _web_login_enabled() -> bool:
    username, password = _configured_web_credentials()
    return bool(username and password)


def _valid_web_login(username: str, password: str) -> bool:
    expected_username, expected_password = _configured_web_credentials()
    if not expected_username or not expected_password:
        return False
    return secrets.compare_digest(username, expected_username) and secrets.compare_digest(
        password,
        expected_password,
    )


MAX_CHAT_IMAGE_URLS = 4
MAX_CHAT_IMAGE_URL_LENGTH = 2048


class ChatRequest(BaseModel):
    user_id: str
    session_id: str = Field(min_length=1)
    message: str = ""
    model_id: str = Field(min_length=1)
    owned_skills: list[str] = Field(min_length=1)
    selected_skills: list[str] = Field(default_factory=list)
    debug: bool = False
    truncate_to_debug_fork_branch: bool = False
    image_urls: list[str] = Field(default_factory=list, max_length=MAX_CHAT_IMAGE_URLS)

    @model_validator(mode="after")
    def validate_message_or_images(self) -> ChatRequest:
        text = self.message.strip()
        normalized_urls: list[str] = []
        seen: set[str] = set()
        for raw in self.image_urls:
            url = raw.strip()
            if not url:
                continue
            if len(url) > MAX_CHAT_IMAGE_URL_LENGTH:
                msg = f"image URL exceeds {MAX_CHAT_IMAGE_URL_LENGTH} characters"
                raise ValueError(msg)
            parsed = urlparse(url)
            if parsed.scheme not in ("http", "https") or not parsed.netloc:
                msg = "image_urls entries must be http or https URLs"
                raise ValueError(msg)
            if url not in seen:
                seen.add(url)
                normalized_urls.append(url)
        if len(normalized_urls) > MAX_CHAT_IMAGE_URLS:
            msg = f"image_urls supports at most {MAX_CHAT_IMAGE_URLS} entries"
            raise ValueError(msg)
        if not text and not normalized_urls:
            msg = "message and image_urls cannot both be empty"
            raise ValueError(msg)
        self.message = text
        self.image_urls = normalized_urls
        return self


class ForkDebugSessionRequest(BaseModel):
    user_id: str
    source_session_id: str = Field(min_length=1)
    branch_at_message_index: int = Field(ge=0)


class LoginRequest(BaseModel):
    username: str = Field(min_length=1)
    password: str = Field(min_length=1)


class FileDeployRequest(BaseModel):
    """Push a file into the exec sandbox (``userId`` reserved, ignored).

    For any absolute ``*.tar`` path, ``content`` is base64-encoded tar bytes and the
    archive is extracted to ``<parent>/<name>/``; otherwise ``content`` is plain text
    for ``.md`` / ``.json`` files. Optional ``md5`` verifies file bytes after upload
    (tar: decoded tar file MD5, not base64 MD5); omitted ``md5`` skips verification.
    """

    model_config = ConfigDict(populate_by_name=True)

    user_id: str | None = Field(default=None, alias="userId")
    path: str = Field(min_length=1)
    content: str
    md5: str | None = None


class FileDeployResponse(BaseModel):
    ok: bool = True
    path: str


class AgentPool:
    """Cached compiled agents per ``model_id`` (not per user or skill set)."""

    def __init__(
        self,
        models: dict[str, ModelConfig],
        *,
        checkpointer: BaseCheckpointSaver,
        users: dict[str, GatewayUser] | None = None,
    ) -> None:
        self._users = users
        self._models = models
        self._checkpointer = checkpointer
        self._entries: dict[str, tuple[object, LocalCommandSandbox]] = {}

    @property
    def stateless_users(self) -> bool:
        return self._users is None

    @property
    def checkpointer(self) -> BaseCheckpointSaver:
        return self._checkpointer

    def set_users(self, users: dict[str, GatewayUser] | None) -> None:
        """Replace the user registry (``None`` disables registry lookups)."""
        self._users = users

    def reload_agents(self, model_id: str | None = None) -> int:
        """Drop cached agents so the next request rebuilds them. Returns count cleared."""
        if model_id is None:
            count = len(self._entries)
            self._entries.clear()
            return count
        if model_id in self._entries:
            del self._entries[model_id]
            return 1
        return 0

    def get(
        self,
        user_id: str,
        model_id: str,
        *,
        require_registered_user: bool = True,
    ) -> tuple[object, LocalCommandSandbox]:
        if require_registered_user and self._users is not None:
            get_user(user_id, self._users)
        _ = user_id
        model = get_model(model_id, self._models)
        if model_id not in self._entries:
            agent, sandbox = create_shared_sandbox_agent(
                stream_output=True,
                checkpointer=self._checkpointer,
                sandbox_envs=_default_sandbox_envs(),
                model_config=model,
            )
            self._entries[model_id] = (agent, sandbox)
            logger.info(
                "Created shared agent model_id=%s display_name=%s endpoint=%s",
                model_id,
                model.display_name,
                model.base_url,
            )
        return self._entries[model_id]


def _partner_model_id(request: Request, *, is_aicore: bool) -> str:
    if is_aicore:
        return partner_aicore_model_id()
    return _partner_default_model_id(request)


def _partner_default_model_id(request: Request) -> str:
    override = os.environ.get("PARTNER_DEFAULT_MODEL_ID", "").strip()
    if override:
        return override
    default = getattr(request.app.state, "default_model_id", None)
    if default:
        return str(default)
    return default_model_id(load_models())


async def _report_token_usage(
    *,
    conversation_id: str | None,
    user_id: str | int | None,
    tenant_id: str | None,
    agent_name: str | None,
    provider: str | None,
    model: str | None,
    usage: dict | None,
) -> None:
    """P2-1: chat 流结束时上报 token_usage 到 unified gateway。

    失败只 log,不影响主链路。
    """
    if not usage:
        return
    total = int(usage.get("total_tokens") or 0)
    if total <= 0:
        return
    base = (os.environ.get("UNIFIED_GATEWAY_URL") or "").strip().rstrip("/")
    if not base:
        logger.debug("token_usage skip: UNIFIED_GATEWAY_URL not configured")
        return
    token = _configured_internal_admin_token() or _configured_api_token()
    if not token:
        logger.debug("token_usage skip: no internal/admin token configured")
        return
    payload = {
        "conversation_id": conversation_id,
        "user_id": int(user_id) if user_id is not None and str(user_id).isdigit() else None,
        "tenant_id": tenant_id,
        "agent_name": agent_name,
        "provider": provider or "",
        "model": model or "",
        "prompt_tokens": int(usage.get("input_tokens") or 0),
        "completion_tokens": int(usage.get("output_tokens") or 0),
        "total_tokens": total,
        "cache_hit_tokens": int(usage.get("cache_hit_tokens") or 0),
        "cache_miss_tokens": int(usage.get("cache_miss_tokens") or 0),
        "at": datetime.now(timezone.utc).isoformat(),
    }
    try:
        async with httpx.AsyncClient(timeout=5.0) as c:
            await c.post(
                f"{base}/api/v1/internal/token_usage",
                json=payload,
                headers={"X-Internal-Token": token},
            )
    except Exception as exc:
        logger.warning("token_usage report failed (ignored): %s", exc)


def _default_sandbox_envs() -> dict[str, str]:
    return {
        "https_proxy": "",
        "http_proxy": "",
        "HTTPS_PROXY": "",
        "HTTP_PROXY": "",
    }


def _create_user_file_deploy_sandbox() -> LocalCommandSandbox:
    """Sandbox for user-volume ``POST /files`` (main execd, no proot)."""
    return create_sandbox_backend(
        stream_output=False,
        sandbox_envs=_default_sandbox_envs(),
        enable_proot=False,
    )


def _create_skills_deploy_sandbox() -> LocalCommandSandbox:
    """Sandbox for platform ``/app/skills`` deploy (dedicated execd, no proot)."""
    return create_skills_deploy_sandbox_backend(
        stream_output=False,
        sandbox_envs=_default_sandbox_envs(),
    )


def _skills_deploy_sandbox(request: Request) -> LocalCommandSandbox:
    sandbox = getattr(request.app.state, "skills_deploy_sandbox", None)
    if sandbox is None:
        raise HTTPException(status_code=503, detail="Skills deploy sandbox not initialized")
    return sandbox


def _user_file_deploy_sandbox(request: Request) -> LocalCommandSandbox:
    sandbox = getattr(request.app.state, "user_file_deploy_sandbox", None)
    if sandbox is None:
        raise HTTPException(status_code=503, detail="User file deploy sandbox not initialized")
    return sandbox


def _resolve_file_deploy_sandbox(request: Request, path: str) -> LocalCommandSandbox:
    """Route deploy writes: configured prefixes -> skills deploy execd, else main execd."""
    if is_skills_deploy_path(path):
        return _skills_deploy_sandbox(request)
    return _user_file_deploy_sandbox(request)


def _skill_catalog(request: Request) -> list[str]:
    """Skill store names from main execd ``ls /app/skills`` (read-only mount).

    Dev fallback: when ``SANDBOX_MODE`` is local/host/mock, list the host
    ``agent/skills/`` directory instead of probing the execd sandbox.
    """
    if os.environ.get("SANDBOX_MODE", "").strip().lower() in {"local", "host", "mock"}:
        return list_available_skill_names()
    try:
        return list_skill_catalog(_user_file_deploy_sandbox(request))
    except SandboxSkillCatalogError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc


def _agent_pool(request: Request) -> AgentPool:
    pool = getattr(request.app.state, "agent_pool", None)
    if pool is None:
        raise HTTPException(status_code=503, detail="Agent pool not initialized")
    return pool


def _drain_manager(request: Request) -> DrainManager:
    manager = getattr(request.app.state, "drain_manager", None)
    if manager is None:
        raise HTTPException(status_code=503, detail="Drain manager not initialized")
    return manager


# How long to wait for a cancelled chat task before releasing the drain ticket anyway.
# A hung cancel must not leave inflight_count stuck and block agent restart.
_CHAT_TASK_CANCEL_TIMEOUT_SECONDS = float(
    os.environ.get("AGENTICORCHA_CHAT_TASK_CANCEL_TIMEOUT_SECONDS", "5")
)


async def _release_drain_ticket(drain_ticket: DrainTicket) -> None:
    """Release a drain ticket even when the caller is being cancelled.

    ASGI/Starlette disconnect cancels the streaming response task. An unshielded
    ``await drain_ticket.release()`` in that task's ``finally`` can itself be
    cancelled, leaking inflight_count and blocking agent drain/restart.
    ``asyncio.shield`` lets the release finish independently.
    """
    try:
        await asyncio.shield(drain_ticket.release())
    except asyncio.CancelledError:
        # The shielded release continues; re-raise so callers stay cancelled.
        raise


async def _finalize_chat_stream(
    task: asyncio.Task[None],
    drain_ticket: DrainTicket,
    *,
    cancel_timeout: float | None = None,
) -> None:
    """Cancel the chat worker if needed, always release the drain ticket.

    ``await`` on a cancelled worker can hang when it ignores cancellation
    (blocked sync I/O, etc.). Use ``asyncio.wait`` (not ``wait_for``) so a
    timeout does not itself block on the hung task. Drain release must not
    wait forever, and must survive ASGI cancellation via ``shield``.
    """
    timeout = (
        _CHAT_TASK_CANCEL_TIMEOUT_SECONDS
        if cancel_timeout is None
        else cancel_timeout
    )
    try:
        if not task.done():
            task.cancel()
            try:
                _done, pending = await asyncio.wait({task}, timeout=timeout)
                if pending:
                    logger.warning(
                        "chat task did not stop after cancel within %.1fs; "
                        "releasing drain ticket anyway",
                        timeout,
                    )
            except asyncio.CancelledError:
                logger.warning(
                    "chat finalize interrupted while waiting for task cancel; "
                    "releasing drain ticket anyway"
                )
                raise
    finally:
        await _release_drain_ticket(drain_ticket)


def _user_registry(request: Request) -> dict[str, GatewayUser]:
    registry = getattr(request.app.state, "user_registry", None)
    if registry is None:
        if getattr(request.app.state, "stateless_users", False):
            raise HTTPException(
                status_code=404,
                detail="user registry disabled (AGENTICORCHA_STATELESS_USERS); "
                "pass user_id and owned_skills on POST /api/chat",
            )
        raise HTTPException(status_code=503, detail="User registry not initialized")
    return registry


def create_app(
    *,
    users: dict[str, GatewayUser] | None = None,
    models: dict[str, ModelConfig] | None = None,
    checkpointer: BaseCheckpointSaver | None = None,
    stateless_users: bool | None = None,
) -> FastAPI:
    registry, stateless = resolve_user_registry(
        users=users,
        stateless_users=stateless_users,
    )
    model_registry = models or load_models()
    default_id = default_model_id(model_registry)

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        app.state.stateless_users = stateless
        app.state.user_registry = registry
        if checkpointer is not None:
            app.state.postgres_checkpoint_pool = None
            app.state.checkpointer = checkpointer
            app.state.agent_pool = AgentPool(
                model_registry,
                checkpointer=checkpointer,
                users=registry,
            )
            app.state.default_model_id = default_id
            app.state.skills_deploy_sandbox = _create_skills_deploy_sandbox()
            app.state.user_file_deploy_sandbox = _create_user_file_deploy_sandbox()
            logger.info("Session checkpointer: in-memory (injected)")
            if stateless:
                logger.info(
                    "Stateless users: pass user_id + owned_skills + selected_skills per request"
                )
            else:
                logger.info("Users loaded: count=%s", len(registry or {}))
            yield
            return

        backend = checkpoint_backend_from_env()
        if backend == "postgres" and postgres_uses_connection_pool():
            async with PostgresCheckpointPool.open() as pg_pool:
                app.state.postgres_checkpoint_pool = pg_pool
                app.state.checkpointer = pg_pool.checkpointer
                app.state.agent_pool = AgentPool(
                    model_registry,
                    checkpointer=pg_pool.checkpointer,
                    users=registry,
                )
                app.state.default_model_id = default_id
                app.state.skills_deploy_sandbox = _create_skills_deploy_sandbox()
                app.state.user_file_deploy_sandbox = _create_user_file_deploy_sandbox()
                logger.info(
                    "Session checkpointer: postgres pool url=%s min_size=%s max_size=%s",
                    mask_checkpoint_postgres_url(
                        os.environ.get("AGENT_CHECKPOINT_POSTGRES_URL", "")
                    ),
                    resolve_postgres_pool_min_size(),
                    resolve_postgres_pool_max_size(),
                )
                log_models_config(model_registry, default_id=default_id)
                log_llm_env_config()
                if stateless:
                    logger.info(
                        "Stateless users: pass user_id + owned_skills + "
                        "selected_skills per request"
                    )
                else:
                    logger.info("Users loaded: count=%s", len(registry or {}))
                logger.info(
                    "Agent gateway ready. Set GATEWAY_LOG_LEVEL=DEBUG for verbose logs."
                )
                yield
            return

        async with open_checkpointer() as cp:
            app.state.postgres_checkpoint_pool = None
            app.state.checkpointer = cp
            app.state.agent_pool = AgentPool(
                model_registry,
                checkpointer=cp,
                users=registry,
            )
            app.state.default_model_id = default_id
            app.state.skills_deploy_sandbox = _create_skills_deploy_sandbox()
            app.state.user_file_deploy_sandbox = _create_user_file_deploy_sandbox()
            backend = checkpoint_backend_from_env()
            if backend == "sqlite":
                logger.info(
                    "Session checkpointer: sqlite path=%s",
                    resolve_checkpoint_db_path(),
                )
            elif backend == "postgres":
                logger.info(
                    "Session checkpointer: postgres url=%s",
                    mask_checkpoint_postgres_url(
                        os.environ.get("AGENT_CHECKPOINT_POSTGRES_URL", "")
                    ),
                )
            else:
                logger.info("Session checkpointer: memory")
            log_models_config(model_registry, default_id=default_id)
            log_llm_env_config()
            if stateless:
                logger.info(
                    "Stateless users: pass user_id + owned_skills + selected_skills per request"
                )
            else:
                logger.info("Users loaded: count=%s", len(registry or {}))
            logger.info(
                "Agent gateway ready. Set GATEWAY_LOG_LEVEL=DEBUG for verbose logs."
            )
            yield

    app = FastAPI(title="Exec Orchestrator Agent Gateway", lifespan=lifespan)
    app.state.stateless_users = stateless
    app.state.user_registry = registry
    app.state.default_model_id = default_id
    app.state.drain_manager = DrainManager()

    @app.middleware("http")
    async def require_api_token(request: Request, call_next):  # type: ignore[no-untyped-def]
        """Protect API endpoints from unauthenticated sandbox-originated calls."""
        if _path_requires_api_token(request.url.path) and not _request_has_valid_api_token(
            request
        ):
            return JSONResponse(
                status_code=401,
                content={"detail": "missing or invalid API token"},
                headers={"WWW-Authenticate": "Bearer"},
            )
        if _path_is_business_request(request.url.path):
            status = await _drain_manager(request).status()
            if status.draining:
                return JSONResponse(
                    status_code=503,
                    content={"detail": "service is draining"},
                    headers={"Connection": "close", "Retry-After": "5"},
                )
        return await call_next(request)

    # CORS 加到 token 中间件之后（最外层），让浏览器对 /healthz 等端点的
    # 预检 OPTIONS 先通过，避免 ServiceStatus 把 Agent 误判为 down。
    from utils.cors_config import install_cors  # noqa: E402

    install_cors(app, allow_credentials=False)

    @app.get("/healthz")
    async def healthz() -> dict[str, bool]:
        return {"ok": True}

    @app.get("/readyz")
    async def readyz(request: Request) -> dict[str, bool | int]:
        status = await _drain_manager(request).status()
        if status.draining:
            raise HTTPException(status_code=503, detail=status.as_dict())
        return status.as_dict()

    @app.get("/api/auth/status")
    def auth_status() -> dict[str, bool]:
        token = _configured_api_token()
        return {
            "auth_required": bool(token),
            "login_enabled": bool(token) and _web_login_enabled(),
        }

    @app.post("/api/auth/login")
    def login(body: LoginRequest) -> dict[str, object]:
        token = _configured_api_token()
        if not token:
            return {"auth_required": False, "token": ""}
        if not _web_login_enabled():
            raise HTTPException(
                status_code=503,
                detail=(
                    f"login credentials not configured; set {WEB_USERNAME_ENV} "
                    f"and {WEB_PASSWORD_ENV}"
                ),
            )
        if not _valid_web_login(body.username, body.password):
            raise HTTPException(status_code=401, detail="invalid username or password")
        return {"auth_required": True, "token": token}

    @app.get("/api/skills")
    def list_skills(request: Request) -> dict[str, list[str]]:
        """Skill store catalog (sandbox ``/app/skills`` via execd ``POST /command``)."""
        return {"skills": _skill_catalog(request)}

    @app.get("/api/users")
    def list_users(request: Request) -> dict[str, list[dict[str, object]]]:
        users_map = _user_registry(request)
        items = [
            {
                "user_id": user.user_id,
                "display_name": user.display_name,
                "default_owned_skills": list(user.owned_skills),
            }
            for user in users_map.values()
        ]
        return {"users": items}

    @app.get("/api/models")
    def list_models(request: Request) -> dict[str, object]:
        default = getattr(request.app.state, "default_model_id", default_id)
        items = [
            {
                "model_id": model.model_id,
                "display_name": model.display_name,
                "model": model.model,
                "base_url": model.base_url,
            }
            for model in model_registry.values()
        ]
        return {"models": items, "default_model_id": default}

    def _require_internal_admin(request: Request) -> None:
        if not _request_has_valid_internal_admin_token(request):
            raise HTTPException(
                status_code=401,
                detail="missing or invalid internal admin token",
                headers={"WWW-Authenticate": "Bearer"},
            )

    @app.post("/api/admin/drain/start")
    async def start_drain(request: Request) -> dict[str, bool | int]:
        _require_internal_admin(request)
        status = await _drain_manager(request).start_draining()
        logger.info(
            "agent drain start inflight_count=%s",
            status.inflight_count,
        )
        return status.as_dict()

    @app.post("/api/admin/drain/stop")
    async def stop_drain(request: Request) -> dict[str, bool | int]:
        _require_internal_admin(request)
        status = await _drain_manager(request).stop_draining()
        logger.info(
            "agent drain stop inflight_count=%s",
            status.inflight_count,
        )
        return status.as_dict()

    @app.get("/api/admin/drain/status")
    async def drain_status(request: Request) -> dict[str, bool | int]:
        _require_internal_admin(request)
        status = await _drain_manager(request).status()
        return status.as_dict()

    @app.post("/api/admin/reload-config")
    def reload_config(request: Request) -> dict[str, object]:
        """Reload ``users.json`` when present; always refresh skill catalog and agents.

        Audit 2026-09-23 P4: this endpoint had no auth check at all.
        Added the same _require_internal_admin guard that the /drain/*
        endpoints use — Bearer token from INTERNAL_ADMIN_TOKEN_ENV.
        """
        _require_internal_admin(request)
        pool = _agent_pool(request)
        cleared = pool.reload_agents()
        skills = _skill_catalog(request)
        if getattr(request.app.state, "stateless_users", False):
            fresh_users = try_load_users()
            if fresh_users is None:
                logger.info(
                    "Reload (stateless): skills=%s agents_cleared=%s",
                    len(skills),
                    cleared,
                )
                return {
                    "stateless_users": True,
                    "skills": skills,
                    "agents_cleared": cleared,
                }
            request.app.state.user_registry = fresh_users
            request.app.state.stateless_users = False
            pool.set_users(fresh_users)
            logger.info(
                "Reload: users.json appeared; users=%s skills=%s agents_cleared=%s",
                len(fresh_users),
                len(skills),
                cleared,
            )
            return {
                "stateless_users": False,
                "users": len(fresh_users),
                "skills": skills,
                "agents_cleared": cleared,
            }

        fresh_users = try_load_users()
        if fresh_users is None:
            existing = request.app.state.user_registry
            logger.warning(
                "users.json not found; keeping existing user registry (%s users)",
                len(existing or {}),
            )
            fresh_users = existing

        if fresh_users is not None:
            request.app.state.user_registry = fresh_users
            pool.set_users(fresh_users)
        logger.info(
            "Reloaded config: users=%s skills=%s agents_cleared=%s",
            len(fresh_users or {}),
            len(skills),
            cleared,
        )
        return {
            "stateless_users": False,
            "users": len(fresh_users or {}),
            "skills": skills,
            "agents_cleared": cleared,
        }

    def _default_model_id_for_request(request: Request) -> str:
        default = getattr(request.app.state, "default_model_id", default_id)
        return str(default)

    async def _session_history_agent(request: Request, user_id: str) -> tuple[object, str]:
        del user_id
        pool = _agent_pool(request)
        model_id = _default_model_id_for_request(request)
        agent, _sandbox = pool.get(
            "history",
            model_id,
            require_registered_user=False,
        )
        return agent, model_id

    @app.get("/api/sessions")
    async def list_sessions(
        request: Request,
        user_id: str,
        limit: int = 50,
    ) -> dict[str, list[dict[str, object]]]:
        """List persisted chat sessions for one user."""
        user_id = user_id.strip()
        if not user_id:
            raise HTTPException(status_code=400, detail="user_id is required")
        if limit < 1 or limit > 100:
            raise HTTPException(status_code=400, detail="limit must be between 1 and 100")

        pool = _agent_pool(request)
        sessions = await list_user_session_summaries(
            pool.checkpointer,
            user_id,
            limit=limit,
        )
        return {"sessions": sessions}

    @app.get("/api/sessions/detail")
    async def session_detail(
        request: Request,
        user_id: str,
        session_id: str,
    ) -> dict[str, object]:
        """Return one session for history replay / debug."""
        user_id = user_id.strip()
        session_id = session_id.strip()
        if not user_id:
            raise HTTPException(status_code=400, detail="user_id is required")
        if not session_id:
            raise HTTPException(status_code=400, detail="session_id is required")

        pool = _agent_pool(request)
        thread_id = chat_thread_id(user_id, session_id, checkpointer=pool.checkpointer)
        try:
            state = await load_session_state_from_checkpointer(
                pool.checkpointer,
                thread_id,
            )
        except Exception as exc:
            logger.debug("Session detail failed thread_id=%s: %s", thread_id, exc)
            raise HTTPException(status_code=404, detail="session not found") from exc
        if state["message_count"] == 0:
            raise HTTPException(status_code=404, detail="session not found or empty")

        return session_detail_payload(
            session_id=session_id,
            thread_id=thread_id,
            state=state,
        )

    @app.post("/api/sessions/fork-debug")
    async def fork_debug_session(
        request: Request,
        body: ForkDebugSessionRequest,
    ) -> dict[str, object]:
        """Fork one session at a user-message node into a new debug session."""
        user_id = body.user_id.strip()
        source_session_id = body.source_session_id.strip()
        if not user_id:
            raise HTTPException(status_code=400, detail="user_id is required")
        if not source_session_id:
            raise HTTPException(status_code=400, detail="source_session_id is required")

        pool = _agent_pool(request)
        agent, _model_id = await _session_history_agent(request, user_id)
        try:
            return await fork_session_for_debug(
                agent,
                pool.checkpointer,
                user_id=user_id,
                source_session_id=source_session_id,
                branch_at_message_index=body.branch_at_message_index,
                chat_thread_id_fn=lambda uid, sid, model_id=None, cp=pool.checkpointer: chat_thread_id(
                    uid,
                    sid,
                    model_id,
                    checkpointer=cp,
                ),
            )
        except InvalidBranchIndexError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        except ForkTargetExistsError as exc:
            raise HTTPException(status_code=409, detail=str(exc)) from exc
        except ForkCheckpointWriteError as exc:
            raise HTTPException(status_code=500, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=404, detail=str(exc)) from exc

    @app.get("/api/session-info")
    def session_info() -> dict[str, str]:
        """Report how multi-turn sessions are persisted."""
        backend = checkpoint_backend_from_env()
        if checkpointer is not None:
            backend = "memory"
        info: dict[str, str] = {
            "backend": backend,
            "thread_id_format": "{user_id}:{session_id}",
            "skills": "per-request owned_skills + selected_skills (not compiled into agent)",
            "user_registry": "none" if stateless else "users.json",
            "stateless_users": "true" if stateless else "false",
        }
        if backend == "sqlite":
            info["sqlite_path"] = str(resolve_checkpoint_db_path())
        if backend == "postgres":
            info["postgres_pool"] = (
                "per_operation"
                if postgres_uses_connection_pool()
                else "disabled"
            )
            if postgres_uses_connection_pool():
                info["postgres_pool_min"] = str(resolve_postgres_pool_min_size())
                info["postgres_pool_max"] = str(resolve_postgres_pool_max_size())
        return info

    @app.post("/files", response_model=FileDeployResponse)
    async def deploy_file_to_sandbox(
        request: Request,
        body: FileDeployRequest,
    ) -> FileDeployResponse:
        """Write a file or skill tar package into the exec sandbox (``userId`` ignored)."""
        try:
            async with _drain_manager(request).track():
                write_inbound_request_debug_log(
                    endpoint="/files",
                    body=body.model_dump(by_alias=True),
                    metadata={
                        "path": body.path,
                        "content_len": len(body.content),
                        "user_id": body.user_id,
                        "md5": body.md5,
                    },
                    log_preview=False,
                )
                sandbox = _resolve_file_deploy_sandbox(request, body.path)
                try:
                    written_path = deploy_file(sandbox, body.path, body.content, md5=body.md5)
                except ValueError as exc:
                    raise HTTPException(status_code=400, detail=str(exc)) from exc
                except SandboxFileDeployError as exc:
                    raise HTTPException(status_code=502, detail=str(exc)) from exc

                logger.info("file deploy path=%s content_len=%s", written_path, len(body.content))
                return FileDeployResponse(path=written_path)
        except DrainRejectedError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc

    @app.post("/api/chat")
    async def chat(request: Request, body: ChatRequest) -> StreamingResponse:
        # M6.6+ Mock 旁路: 审计 agent 清空 API_KEY 后, ECS 上 LOCAL_MODEL_API_KEY
        # 为空, LLM 调用 401, 整个 chat 链路挂掉. 启用 MOCK_CHAT=1 (或 LOCAL_MODEL_API_KEY
        # 为空且 MOCK_CHAT_ALLOW_EMPTY=1) 时, 跳过 stream_agent, 直接 SSE 流一段固定
        # 提示, 让用户至少能看见 chat 路由活、对话流跑通, 不是无声失败.
        # 注意: 这不是 "production ok", 只是 dev / 应急 — 真要 LLM 调用就把 MOCK_CHAT 翻 false
        # 并 sops 加密塞回 LOCAL_MODEL_API_KEY (见 deploy/secrets/README.md).
        if _is_mock_chat_enabled():
            return StreamingResponse(
                _mock_chat_sse(body.message),
                media_type="text/event-stream",
                headers={
                    "Cache-Control": "no-cache",
                    "Connection": "keep-alive",
                    "X-Accel-Buffering": "no",
                },
            )

        try:
            raw_body = await request.json()
        except Exception:
            raw_body = body.model_dump()
        write_inbound_request_debug_log(
            endpoint="/api/chat",
            body=raw_body,
            metadata={
                "user_id": body.user_id,
                "session_id": body.session_id,
                "model_id": body.model_id,
                "debug": body.debug,
            },
        )
        try:
            get_model(body.model_id, model_registry)
        except KeyError as exc:
            raise HTTPException(status_code=404, detail=str(exc)) from exc

        catalog = _skill_catalog(request)
        try:
            owned_skills, selected_skills = resolve_skill_selection(
                catalog=catalog,
                owned=body.owned_skills,
                selected=body.selected_skills,
            )
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

        agent_pool = _agent_pool(request)
        thread_id = chat_thread_id(
            body.user_id,
            body.session_id,
            body.model_id,
            checkpointer=agent_pool.checkpointer,
        )
        queue: asyncio.Queue[str | None] = asyncio.Queue()

        def on_event(name: str, payload: str = "") -> None:
            queue.put_nowait(format_sse_data(name, payload))

        sse_log = SseStreamLog(on_event, debug=body.debug)

        async def run_agent() -> None:
            try:
                logger.info(
                    "chat start user_id=%s model_id=%s session_id=%s "
                    "thread_id=%s owned_skills=%s selected_skills=%s debug=%s",
                    body.user_id,
                    body.model_id,
                    body.session_id,
                    thread_id,
                    owned_skills,
                    selected_skills,
                    body.debug,
                )
                model = get_model(body.model_id, model_registry)
                agent, sandbox = agent_pool.get(
                    body.user_id,
                    body.model_id,
                    require_registered_user=False,
                )
                exit_code, token_usage = await stream_agent(
                    agent,
                    body.message,
                    image_urls=body.image_urls,
                    log=sse_log,
                    sandbox=sandbox,
                    debug=body.debug,
                    thread_id=thread_id,
                    user_id=body.user_id,
                    owned_skills=owned_skills,
                    selected_skills=selected_skills,
                    truncate_to_debug_fork_branch=body.truncate_to_debug_fork_branch,
                    selected_skill_context_role=(
                        "ai" if model.system_messages_at_start_only else "system"
                    ),
                    compression_context_window_tokens=model.context_window_tokens,
                    compression_threshold_ratio=model.compression_threshold_ratio,
                    compression_recent_turns=model.compression_recent_turns,
                    compression_summary_max_chars=model.compression_summary_max_chars,
                    max_consecutive_tool_failures=model.max_consecutive_tool_failures,
                    model=model.model,
                )
                logger.info(
                    "chat done user_id=%s model_id=%s session_id=%s exit_code=%s",
                    body.user_id,
                    body.model_id,
                    body.session_id,
                    exit_code,
                )
                queue.put_nowait(
                    format_sse_data("done", "", exit_code=exit_code)
                )
                # P2-1: 上报 token 用量到 unified gateway
                await _report_token_usage(
                    conversation_id=body.session_id,
                    user_id=body.user_id,
                    tenant_id=getattr(body, "tenant_id", None),
                    agent_name=body.model_id,
                    provider=getattr(partner_model, "provider", "") if 'partner_model' in locals() else "",
                    model=getattr(partner_model, "model_name", "") if 'partner_model' in locals() else body.model_id,
                    usage=token_usage,
                )
            except asyncio.CancelledError:
                logger.info(
                    "chat cancelled user_id=%s model_id=%s session_id=%s",
                    body.user_id,
                    body.model_id,
                    body.session_id,
                )
                raise
            except Exception as exc:
                log_agent_run_error(
                    exc,
                    user_id=body.user_id,
                    session_id=body.session_id,
                    thread_id=thread_id,
                )
                queue.put_nowait(
                    format_sse_data("error", format_exception_for_client(exc))
                )
            finally:
                queue.put_nowait(None)
                # Release in the worker task (outside the ASGI cancel scope) so a
                # client disconnect cannot cancel the drain ticket cleanup.
                await _release_drain_ticket(drain_ticket)

        try:
            drain_ticket = await _drain_manager(request).reserve()
        except DrainRejectedError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc

        async def event_generator() -> AsyncIterator[str]:
            task = asyncio.create_task(run_agent())
            try:
                while True:
                    item = await queue.get()
                    if item is None:
                        break
                    yield item
            finally:
                # Backup release (idempotent) if the worker is hung past cancel.
                await _finalize_chat_stream(task, drain_ticket)

        return StreamingResponse(
            event_generator(),
            media_type="text/event-stream",
            headers={
                "Cache-Control": "no-cache",
                "Connection": "keep-alive",
                "X-Accel-Buffering": "no",
            },
        )

    @app.post("/api/partner/chat")
    async def partner_chat(request: Request, body: PartnerChatRequest) -> StreamingResponse:
        try:
            raw_body = await request.json()
        except Exception:
            raw_body = body.model_dump(by_alias=True)
        write_inbound_request_debug_log(
            endpoint="/api/partner/chat",
            body=raw_body,
            metadata={
                "user_id": body.env.user_id,
                "conversation_id": body.conversation_id,
                "feedback_id": body.feedback_id,
                "debug": body.debug,
            },
            log_preview=False,
        )
        try:
            mapped = map_partner_chat(body)
            model_id = _partner_model_id(request, is_aicore=mapped.is_aicore)
            partner_model = get_model(model_id, model_registry)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        except KeyError as exc:
            raise HTTPException(status_code=404, detail=str(exc)) from exc

        catalog = _skill_catalog(request)
        try:
            owned_skills, selected_skills = resolve_skill_selection(
                catalog=catalog,
                owned=mapped.owned_skills,
                selected=mapped.selected_skills,
            )
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

        agent_pool = _agent_pool(request)
        _, sandbox = agent_pool.get(
            mapped.user_id,
            model_id,
            require_registered_user=False,
        )
        try:
            write_partner_req_json_from_body(
                sandbox,
                user_id=mapped.user_id,
                owned_skills=owned_skills,
                selected_skills=selected_skills,
                private_skill_owners=mapped.private_skill_owners,
                body=body,
            )
        except PartnerSandboxError as exc:
            raise HTTPException(status_code=502, detail=str(exc)) from exc

        thread_id = chat_thread_id(
            mapped.user_id,
            mapped.session_id,
            model_id,
            checkpointer=agent_pool.checkpointer,
        )
        queue: asyncio.Queue[str | None] = asyncio.Queue()
        partner_sse_model_name = (
            mapped.aicore_model_name if mapped.is_aicore else partner_model.model
        )
        partner_adapter, on_internal_event = make_partner_on_event(
            queue.put_nowait,
            feedback_id=body.feedback_id,
            conversation_id=body.conversation_id,
            question_id=partner_question_id(body.feedback_id),
            model_name=partner_sse_model_name,
            skill_display_names=build_skill_display_name_map(body.general_skills_info),
        )
        sse_log = SseStreamLog(on_internal_event, debug=mapped.debug)

        async def run_agent() -> None:
            try:
                logger.info(
                    "partner chat start user_id=%s model_id=%s session_id=%s "
                    "thread_id=%s owned_skills=%s selected_skills=%s",
                    mapped.user_id,
                    model_id,
                    mapped.session_id,
                    thread_id,
                    owned_skills,
                    selected_skills,
                )
                model = get_model(model_id, model_registry)
                agent, sandbox_agent = agent_pool.get(
                    mapped.user_id,
                    model_id,
                    require_registered_user=False,
                )
                with agent_request_scope(
                    user_id=mapped.user_id,
                    owned_skills=owned_skills,
                    selected_skills=selected_skills,
                    private_skill_owners=mapped.private_skill_owners,
                    stream_log=sse_log,
                ):
                    stream_model_name = (
                        mapped.aicore_model_name
                        if mapped.is_aicore
                        else model.model
                    )
                    aicore_scope = (
                        aicore_request_scope(
                            api_key=mapped.aicore_dataset_token,
                            model=mapped.aicore_model_name,
                            system_id=mapped.aicore_system_id,
                            session_id=mapped.aicore_session_id,
                            trace_id=mapped.aicore_trace_id,
                        )
                        if mapped.is_aicore
                        else nullcontext()
                    )
                    with aicore_scope:
                        exit_code, token_usage = await stream_agent(
                            agent,
                            mapped.message,
                            image_urls=mapped.image_urls,
                            log=sse_log,
                            sandbox=sandbox_agent,
                            debug=mapped.debug,
                            thread_id=thread_id,
                            user_id=mapped.user_id,
                            owned_skills=owned_skills,
                            selected_skills=selected_skills,
                            private_skill_owners=mapped.private_skill_owners,
                            agent_role_settings=mapped.role_settings or None,
                            selected_skill_context_role=(
                                "ai" if model.system_messages_at_start_only else "system"
                            ),
                            compression_context_window_tokens=model.context_window_tokens,
                            compression_threshold_ratio=model.compression_threshold_ratio,
                            compression_recent_turns=model.compression_recent_turns,
                            compression_summary_max_chars=model.compression_summary_max_chars,
                            max_consecutive_tool_failures=model.max_consecutive_tool_failures,
                            model=stream_model_name,
                        )
                logger.info(
                    "partner chat done user_id=%s model_id=%s session_id=%s exit_code=%s",
                    mapped.user_id,
                    model_id,
                    mapped.session_id,
                    exit_code,
                )
                del exit_code
            except asyncio.CancelledError:
                logger.info(
                    "partner chat cancelled user_id=%s model_id=%s session_id=%s",
                    mapped.user_id,
                    model_id,
                    mapped.session_id,
                )
                raise
            except Exception as exc:
                log_agent_run_error(
                    exc,
                    user_id=mapped.user_id,
                    session_id=mapped.session_id,
                    thread_id=thread_id,
                )
                on_internal_event(
                    "error",
                    format_exception_for_client(exc),
                )
            finally:
                partner_adapter.finish()
                queue.put_nowait(None)
                # Same as /api/chat: release outside the ASGI cancel scope.
                await _release_drain_ticket(drain_ticket)

        try:
            drain_ticket = await _drain_manager(request).reserve()
        except DrainRejectedError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc

        async def event_generator() -> AsyncIterator[str]:
            task = asyncio.create_task(run_agent())
            try:
                while True:
                    item = await queue.get()
                    if item is None:
                        break
                    yield item
            finally:
                await _finalize_chat_stream(task, drain_ticket)

        return StreamingResponse(
            event_generator(),
            media_type="text/event-stream",
            headers={
                "Cache-Control": "no-cache",
                "Connection": "keep-alive",
                "X-Accel-Buffering": "no",
            },
        )

    if WEB_DIR.is_dir():
        app.mount("/", StaticFiles(directory=str(WEB_DIR), html=True), name="web")

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn

    host = os.environ.get("GATEWAY_HOST", "0.0.0.0")
    port = int(os.environ.get("GATEWAY_PORT", "8080"))
    log_level = os.environ.get("GATEWAY_LOG_LEVEL", "info").lower()
    uvicorn.run(
        "agent_gateway:app",
        host=host,
        port=port,
        reload=False,
        log_level=log_level,
    )
