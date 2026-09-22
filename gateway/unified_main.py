"""Unified FastAPI entrypoint for skill and workflow runtime backends."""

from __future__ import annotations

import json
import logging
import logging.config
import os
import sys
import time
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from logging import Logger, getLogger
from pathlib import Path
from typing import Any

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, HTTPException, Query, Request
from fastapi.middleware.cors import CORSMiddleware
import httpx
from pydantic import BaseModel
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse, Response, StreamingResponse
from yaml import safe_load

from shared.llm_util import LlmUtil
from gateway.skill_handle import SkillDescriptionService
from gateway.unified_gateway import UnifiedGateway
from shared.pg_db_util import PgDbUtil

# ── dev 数据层（SQLite via db/）────────────────────────────────────────
from db import init_db as _init_dev_db
from db.database import session_scope as _dev_session
from db.models import (
    Agent as _Agent,
    Artifact as _Artifact,
    LlmConfig as _LlmConfig,
    Message as _Message,
    Notification as _Notification,
    Resource as _Resource,
    Session as _SessionRow,
    Skill as _Skill,
    SkillBinding as _SkillBinding,
    Task as _Task,
    Trigger as _Trigger,
)

BASE_DIR = Path(__file__).resolve().parent.parent

_APP_LOGGERS = (
    "main",
    "unified_gateway",
    "gateway.unified_main",
    "skill_handle",
    "skill_handle.skill_description_service",
    "shared.llm_util",
    "shared.pg_db_util",
    "dify",
    "dify.dify_gateway",
    "dify.dify_session_graph",
    "httpx",
    "httpcore",
    "uvicorn",
    "uvicorn.error",
    "uvicorn.access",
)


class JsonLogFormatter(logging.Formatter):
    """Emit one JSON object per log line with a safely encoded message field."""

    _RESERVED_RECORD_ATTRS = frozenset(logging.makeLogRecord({}).__dict__) | {
        "message",
        "asctime",
    }

    def format(self, record: logging.LogRecord) -> str:
        log_record: dict[str, Any] = {
            "time": self.formatTime(record, self.datefmt),
            "level": record.levelname,
            "logger": record.name,
            "file": record.filename,
            "func": record.funcName,
            "line": record.lineno,
            "message": record.getMessage(),
        }
        for key, value in record.__dict__.items():
            if key not in self._RESERVED_RECORD_ATTRS:
                log_record[key] = value
        if record.exc_info:
            log_record["exception"] = self.formatException(record.exc_info)
        return json.dumps(log_record, ensure_ascii=False, default=str)


def _build_logging_config() -> dict[str, Any]:
    with open(BASE_DIR / "logger.yaml", encoding="utf-8") as f:
        config = safe_load(f.read())
    config["formatters"]["json"] = {"()": JsonLogFormatter}
    config["handlers"]["file"]["filename"] = str(BASE_DIR / "unified_runtime.log")
    config.setdefault("loggers", {})
    for name in _APP_LOGGERS:
        config["loggers"][name] = {
            "level": "INFO",
            "handlers": ["file", "console"],
            "propagate": False,
        }
    return config


def _setup_logging() -> Logger:
    """Load YAML logging config: JSON to unified_runtime.log (daily rotation) + console."""
    logging.config.dictConfig(_build_logging_config())
    return getLogger(__name__)


logger = _setup_logging()


# ── 启动自检：暴露当前鉴权配置，便于 ops / docker logs 排查 ────────────────────
# 写接口 + admin 代理始终由 _require_internal 强制 X-Internal-Token
# AUTH_REQUIRED 仅控制读接口是否匿名通过；生产部署应翻 true
def _log_auth_state() -> None:
    auth_required = os.getenv("AUTH_REQUIRED", "false").lower() == "true"
    fip_token = (os.getenv("AGENTICORCHA_FIP_API_TOKEN") or "").strip()
    admin_token = (os.getenv("AGENTICORCHA_INTERNAL_ADMIN_TOKEN") or "").strip()
    logger.warning(
        "[startup] unified_gateway auth state: AUTH_REQUIRED=%s | "
        "fip_api_token=%s | internal_admin_token=%s",
        auth_required,
        "set" if fip_token else "EMPTY (write/admin will 503)",
        "set" if admin_token else "EMPTY (admin proxy will fail)",
    )


_log_auth_state()


def _resolve_runtime_env(argv: list[str]) -> str:
    if len(argv) > 1 and argv[1] in {"prod", "dev"}:
        return argv[1]
    if len(argv) > 1:
        logger.warning("Unsupported runtime environment %s, fallback to dev", argv[1])
    return "dev"


def _load_runtime_env() -> str:
    runtime_env = _resolve_runtime_env(sys.argv)
    env_file_name = ".env" if runtime_env == "prod" else ".env.dev"
    env_file_path = BASE_DIR / env_file_name
    local_env_path = BASE_DIR / ".env.local"

    if not env_file_path.exists():
        logger.warning("Runtime env file not found: %s", env_file_path)
    load_dotenv(env_file_path, override=True)

    if local_env_path.exists():
        load_dotenv(local_env_path, override=True)
        logger.info("Loaded local secrets: %s", local_env_path)

    chatapi_base_url = os.getenv("CHATAPI_BASE_URL", "")
    api_key = os.getenv("CHATAPI_API_KEY", "")
    logger.info("Runtime environment: %s", runtime_env)
    logger.info("Runtime env file: %s", env_file_path)
    logger.info("CHATAPI_BASE_URL: %s", chatapi_base_url)
    logger.info("CHATAPI_API_KEY configured: %s", bool(api_key and api_key.lower() != "null"))
    return runtime_env


_load_runtime_env()
SkillDescriptionService.initialize()
LlmUtil.initialize()
PgDbUtil.initialize()

gateway = UnifiedGateway()


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    logger.info("Unified gateway starting")
    await PgDbUtil.ensure_pool()
    # dev 数据层：建表（首次启动）+ seed（如空）
    try:
        _init_dev_db()
        with _dev_session() as s:
            n_agents = s.query(_Agent).count()
            n_skills = s.query(_Skill).count()
        if n_agents == 0 or n_skills == 0:
            logger.info("dev DB is empty, seeding…")
            from db.seed import seed_all
            seed_all(force=False)
        logger.info("dev DB ready: %d agents, %d skills", n_agents, n_skills)
    except Exception as exc:
        logger.warning("dev DB init failed (will fall back to empty): %s", exc)

    # Dify session graph: 持久化到 SQLite（dev 默认），失败则降级到 InMemorySaver
    await _init_dify_state_in_lifespan(app)

    await gateway.startup()
    yield
    logger.info("Unified gateway shutting down")
    await gateway.shutdown()
    conn = getattr(app.state, "dify_sqlite_conn", None)
    if conn is not None:
        try:
            await conn.close()
            logger.info("Dify sqlite checkpoint conn closed")
        except Exception as exc:  # noqa: BLE001
            logger.warning("Dify sqlite checkpoint conn close failed: %s", exc)
    await PgDbUtil.close()


app = FastAPI(
    title="AgenticOrcha Unified API",
    description=(
        "Multi-agent orchestration platform — unified gateway. "
        "Front door for AgenticOrchaConsole and the FIP platform. "
        "OpenAPI at /openapi.json, interactive docs at /docs."
    ),
    version="1.0.0",
    docs_url="/docs",
    redoc_url="/redoc",
    openapi_url="/openapi.json",
    lifespan=lifespan,
)


# ── 鉴权中间件：JWT 优先 → dev 静态 token fallback → 401 ──────────────
# 跳过列表：健康检查 / OpenAPI 文档 / metrics（监控不应被鉴权阻塞）。
_AUTH_BYPASS_PATHS = frozenset(
    {
        "/health",
        "/docs",
        "/redoc",
        "/openapi.json",
        "/docs/oauth2-redirect",
    }
)


def _expected_internal_token() -> str:
    """Dev/internal fallback token. 优先 env `AGENTICORCHA_FIP_API_TOKEN`,
    兼容老的 `ORCHESTRATOR_INTERNAL_ADMIN_TOKEN`（向后兼容）。"""
    return (
        os.getenv("AGENTICORCHA_FIP_API_TOKEN")
        or os.getenv("ORCHESTRATOR_INTERNAL_ADMIN_TOKEN")
        or ""
    )


async def _verify_jwt_token(token: str) -> dict[str, Any] | None:
    """校验 JWT（HS256/RS256）。RS256 用 `OAUTH2_JWKS_URI` 拉公钥；
    HS256 用 `OAUTH2_HS_SECRET`。校验失败返回 None。"""
    if not token:
        return None
    try:
        import jwt as _jwt  # PyJWT
    except ImportError:
        logger.warning("PyJWT 未安装，跳过 JWT 校验")
        return None
    # Default to Account production contract: RS256 + JWKS.
    algorithm = (
        os.getenv("OAUTH2_ALGORITHM")
        or os.getenv("FIP_JWT_ALGORITHM")
        or "RS256"
    ).strip()
    secret_or_jwks: str | None = None
    key: Any = None
    if algorithm.startswith("HS"):
        secret_or_jwks = os.getenv("OAUTH2_HS_SECRET") or os.getenv("OAUTH2_JWT_SECRET")
        if not secret_or_jwks:
            return None
        key = secret_or_jwks
    else:
        jwks_uri = (
            os.getenv("OAUTH2_JWKS_URI")
            or os.getenv("FIP_JWT_JWKS")
            or "https://account.fipai.cn/.well-known/jwks.json"
        ).strip() or None
        if not jwks_uri:
            return None
        try:
            async with httpx.AsyncClient(timeout=3.0) as client:
                resp = await client.get(jwks_uri)
                resp.raise_for_status()
            from jwt import PyJWKClient

            jwk_client = PyJWKClient(jwks_uri)
            signing_key = jwk_client.get_signing_key_from_jwt(token)
            key = signing_key.key
        except Exception as exc:
            logger.warning("JWKS 拉取/解析失败：%s", exc)
            return None

    # Enforce Account issuer/audience by default; dev can override explicitly.
    audience = (
        os.getenv("OAUTH2_AUDIENCE")
        or os.getenv("FIP_JWT_AUDIENCE")
        or "fip-api"
    ).strip() or None
    issuer = (
        os.getenv("OAUTH2_ISSUER")
        or os.getenv("FIP_JWT_ISSUER")
        or "https://account.fipai.cn"
    ).strip() or None
    options = {"verify_aud": bool(audience)}
    try:
        decode_kwargs: dict[str, Any] = {
            "algorithms": [algorithm],
            "options": options,
        }
        if audience:
            decode_kwargs["audience"] = audience
        if issuer:
            decode_kwargs["issuer"] = issuer
        payload = _jwt.decode(token, key, **decode_kwargs)
        return payload
    except Exception as exc:
        logger.info("JWT 校验失败：%s", exc)
        return None


class _AuthMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        if request.url.path in _AUTH_BYPASS_PATHS:
            return await call_next(request)

        # Phase 5 (Plan B): 跨子域 cookie SSO. 07Account 已在 Set-Cookie 里下发
        # fip_access_token=...; Domain=.fipai.cn, 浏览器自动带, 但 Starlette
        # request.headers 是按 ASGI scope 快照的; 改成: header 缺失时把 cookie
        # 里的 token 注入到 scope["headers"], 后续 request.headers.get 就能读到。
        # 不动 Authorization header 优先级 — header 优先于 cookie。
        auth_header = request.headers.get("Authorization", "")
        if not auth_header:
            cookie_token = request.cookies.get("fip_access_token")
            if cookie_token:
                scope_headers = list(request.scope.get("headers") or [])
                scope_headers = [(k, v) for k, v in scope_headers if k != b"authorization"]
                scope_headers.append((b"authorization", b"Bearer " + cookie_token.encode("utf-8")))
                request.scope["headers"] = scope_headers
                auth_header = request.headers.get("Authorization", "")

        if auth_header.lower().startswith("bearer "):
            token = auth_header.split(" ", 1)[1].strip()
            payload = await _verify_jwt_token(token)
            if payload:
                # Account-specific authorization contract.
                token_type = payload.get("token_type")
                tenant_id = payload.get("tenant_id") or payload.get("tid")
                product_scopes = payload.get("product_scopes") if isinstance(payload.get("product_scopes"), list) else []
                roles = payload.get("roles") if isinstance(payload.get("roles"), list) else []
                platform_roles = payload.get("platform_roles") if isinstance(payload.get("platform_roles"), list) else []

                if token_type != "access":
                    return JSONResponse(
                        {"error": "unauthorized", "detail": "token_type must be access"},
                        status_code=401,
                    )
                if tenant_id is None:
                    return JSONResponse(
                        {"error": "unauthorized", "detail": "tenant_id is required"},
                        status_code=401,
                    )
                if "agenticorcha" not in product_scopes and os.getenv("AUTH_REQUIRED", "false").lower() == "true":
                    return JSONResponse(
                        {"error": "forbidden", "detail": "No access to AgenticOrcha"},
                        status_code=403,
                    )

                request.state.principal = {
                    "auth_mode": "jwt",
                    "subject": payload.get("user_id") or payload.get("sub"),
                    "tenant_id": tenant_id,
                    "roles": roles,
                    "platform_roles": platform_roles,
                    "product_scopes": product_scopes,
                    "raw": payload,
                }
                return await call_next(request)

        expected = _expected_internal_token()
        provided = request.headers.get("X-Internal-Token", "")
        if expected and provided and secrets.compare_digest(provided, expected):
            request.state.principal = {
                "auth_mode": "internal_token",
                "subject": "internal",
                "tenant_id": request.headers.get("X-Tenant-Id"),
                "scopes": [],
            }
            return await call_next(request)

        if os.getenv("AUTH_REQUIRED", "false").lower() == "true":
            return JSONResponse(
                {
                    "error": "unauthorized",
                    "detail": (
                        "Provide `Authorization: Bearer <jwt>` (validated via OAUTH2_JWKS_URI/FIP_JWT_JWKS) "
                        "or `X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>` for dev."
                    ),
                },
                status_code=401,
            )

        request.state.principal = {"auth_mode": "anonymous", "subject": None}
        return await call_next(request)


import secrets  # noqa: E402  放在 _AuthMiddleware 后以满足 M-W 顺序

app.add_middleware(_AuthMiddleware)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


# ── 写接口鉴权：X-Internal-Token（AgenticOrchaConsole 调用入口）─────────
# 读接口保持匿名（前端 SPA 直接用），仅写接口和 admin 代理强制要求
# X-Internal-Token 一致。Console 端见 FipInternalTokenProvider。
def _fip_api_token() -> str:
    return (os.getenv("AGENTICORCHA_FIP_API_TOKEN") or "").strip()


def _require_internal(request: Request) -> None:
    """FastAPI 依赖：校验 X-Internal-Token，用于所有写接口和 admin 代理。"""
    expected = _fip_api_token()
    if not expected:
        raise HTTPException(
            status_code=503,
            detail="AGENTICORCHA_FIP_API_TOKEN not configured on unified",
        )
    provided = request.headers.get("X-Internal-Token", "")
    if not provided or not secrets.compare_digest(provided, expected):
        raise HTTPException(
            status_code=401,
            detail="missing or invalid X-Internal-Token",
            headers={"WWW-Authenticate": "Internal"},
        )


def _agent_admin_url() -> str:
    """Agent gateway 基础 URL（admin/drain/* 与 reload-config 的下游）。"""
    return os.getenv(
        "AGENTICORCHA_AGENT_BASE_URL",
        os.getenv("SINGLE_AGENT_URL", "http://localhost:8081"),
    ).rstrip("/")


def _agent_admin_headers() -> dict[str, str]:
    """agent_gateway 的 /api/admin/* 用 AGENTICORCHA_INTERNAL_ADMIN_TOKEN (Bearer)。"""
    return {
        "Authorization": f"Bearer {os.getenv('AGENTICORCHA_INTERNAL_ADMIN_TOKEN', '')}",
    }


async def _agent_admin_proxy(
    method: str, path: str, body: bytes | None = None
) -> Response:
    """通用 admin 代理：转给 :8081 /api/admin/*，透传状态码与 body。"""
    target = f"{_agent_admin_url()}{path}"
    async with httpx.AsyncClient(timeout=10.0) as cli:
        kwargs: dict[str, Any] = {"headers": _agent_admin_headers()}
        if body is not None:
            kwargs["content"] = body
        r = await cli.request(method.upper(), target, **kwargs)
    return Response(
        content=r.content,
        status_code=r.status_code,
        media_type=r.headers.get("content-type", "application/json"),
    )


# 默认 sentinel：路由发现 state 仍为 None 时直接 503 + 明确报错（而不是试图懒构造）
app.state.dify_session_graph = None
app.state.dify_gateway = None


async def _init_dify_state_in_lifespan(app: FastAPI) -> None:
    """Install Dify session graph + gateway inside lifespan so checkpointer can be async-entered.

    Priority: AsyncSqliteSaver（durable, dev 默认）→ InMemorySaver（fallback）。
    SqliteSaver 需要 aiosqlite 连接全生命周期保持打开，所以 conn 绑到 app.state，
    lifespan 结束时统一关。
    """
    try:
        from dify.dify_session_graph import build_dify_session_graph
        from dify.dify_gateway import DifyGateway

        sqlite_path = BASE_DIR / "agent" / "data" / "dify_checkpoints.db"
        sqlite_path.parent.mkdir(parents=True, exist_ok=True)

        checkpointer = None
        conn_for_cleanup = None
        try:
            import aiosqlite
            from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

            conn = await aiosqlite.connect(str(sqlite_path))
            conn_for_cleanup = conn
            checkpointer = AsyncSqliteSaver(conn)
            logger.info("Dify checkpointer: AsyncSqliteSaver at %s", sqlite_path)
        except ImportError:
            from langgraph.checkpoint.memory import InMemorySaver

            checkpointer = InMemorySaver()
            logger.warning("AsyncSqliteSaver unavailable, Dify checkpointer: in-memory (non-durable)")

        app.state.dify_session_graph = build_dify_session_graph(checkpointer)
        app.state.dify_gateway = DifyGateway()
        app.state.dify_gateway.bind_session_graph(app.state.dify_session_graph)
        app.state.dify_sqlite_conn = conn_for_cleanup
        logger.info("Dify router ready (session graph + gateway bound)")
    except Exception as exc:
        logger.warning("Dify init failed (router will return 503): %s", exc)
        app.state.dify_session_graph = None
        app.state.dify_gateway = None
        app.state.dify_sqlite_conn = None


def _mount_dify_routers() -> None:
    """Mount the Dify conversation + chat routers (fail-soft if imports broken)."""
    try:
        from dify.api.dify_conversation import dify_conversation_router
        app.include_router(dify_conversation_router)
        logger.info("Mounted dify_conversation_router")
    except Exception as exc:
        logger.warning("dify_conversation_router not mounted: %s", exc)

    try:
        from fastapi import Request, HTTPException
        from fastapi.responses import StreamingResponse

        @app.post("/api/v1/dify/chat", response_model=None)
        async def dify_chat_endpoint(request: Request) -> StreamingResponse:
            from dify.dify_gateway import DifyGateway

            gw: DifyGateway | None = getattr(request.app.state, "dify_gateway", None)
            if gw is None:
                raise HTTPException(status_code=503, detail="Dify gateway is not ready")
            return await gw.chat(request)

        logger.info("Mounted /api/v1/dify/chat")
    except Exception as exc:
        logger.warning("dify /api/v1/dify/chat not mounted: %s", exc)


_mount_dify_routers()


@app.get("/health")
async def health_check() -> dict[str, Any]:
    return {
        "status": "ok",
        "service": "agenticorcha-unified-gateway",
        "timestamp": int(time.time()),
    }


# ── 当前用户身份 (Phase: FIP Account Identity Unification) ────────────────
# 前端 AvatarMenu 调这个端点取代 apiService.js 里的硬编码 mock。
# 已登录 principal 在 _AuthMiddleware 里注入到 request.state.principal。
@app.get("/api/v1/me")
async def api_me(request: Request) -> dict[str, Any]:
    p = getattr(request.state, "principal", None) or {}
    auth_mode = p.get("auth_mode", "anonymous")
    raw = p.get("raw", {}) if isinstance(p.get("raw"), dict) else {}
    name = raw.get("name") or raw.get("username") or p.get("subject") or "未知用户"
    return {
        "id": p.get("subject") or raw.get("user_id"),
        "name": name,
        "email": raw.get("email", "") or "",
        "username": raw.get("username", "") or "",
        "display_name": raw.get("display_name", "") or "",
        "avatar_url": raw.get("avatar_url", "") or "",
        "tenant_id": p.get("tenant_id"),
        "auth_mode": auth_mode,
        "roles": p.get("roles", []) or [],
        "platform_roles": p.get("platform_roles", []) or [],
        "product_scopes": p.get("product_scopes", []) or [],
    }


# ==================== Request Models ====================

class SkillsRequest(BaseModel):
    group_id: int = 456
    user_id: int = 123
    enterprise_id: int = 789
    is_farm: bool = False
    conversation_id: str = ""


# ==================== API Routes ====================


# ── DB → JSON 序列化器（前端期望字段名不总是等同 DB 列名）────────────
def _fmt_dt(dt: object) -> str:
    return dt.strftime("%Y-%m-%d %H:%M") if getattr(dt, "strftime", None) else ""


def _fmt_iso(dt: object) -> str:
    """ISO-8601 UTC string（Console DTO 用 Instant.parse 解析）。"""
    if not getattr(dt, "isoformat", None):
        return ""
    try:
        return dt.isoformat() + ("Z" if dt.tzinfo is None else "")
    except Exception:
        return ""


def _serialize_skill(s: _Skill, *, agent_id: str | int | None = None) -> dict[str, Any]:
    """Serialize Skill。返回双套字段名：
    - 前端用：id/name/name_cn/description/type/category/icon/bg/color/usage/status
    - Console SkillService.toSkillDto 用：skill_id/type/display_name/description/
      version/author/binding_count/created_at/updated_at
    - agent_id 字段：Console AgentService.filterSkillsForAgent 据此过滤。
      默认 None → 空串（无绑定）；调用方传入具体 agent_id 时此 skill
      视为已绑定该 agent。

    Console 读 skill_id 优先、id 兜底；type 已在两边同名（用 category 映射）。
    """
    aid_str = str(agent_id) if agent_id is not None else ""
    return {
        # ── 前端期望 ──
        "id": s.id,
        "name": s.name,
        "name_cn": s.name_cn,
        "description": s.description,
        "type": s.category,  # alias for Console
        "category": s.category,
        "icon": s.icon,
        "bg": s.bg,
        "color": s.color,
        "usage": s.usage_count,
        "status": s.status,
        # ── Console FipSkillClient 期望（PHASE3-PLAN §3.1）──
        "skill_id": str(s.id),
        "display_name": s.name_cn,
        "version": "",  # 占位：版本管理后台接入后填
        "author": "system",  # 占位：内置技能均为 system
        "binding_count": s.usage_count,  # alias（binding_count == usage_count 含义）
        "created_at": _fmt_iso(s.created_at),
        "updated_at": _fmt_iso(s.created_at),  # 占位：fallback to created_at
        # ── Console AgentService.filterSkillsForAgent 用 ──
        "agent_id": aid_str,
    }


def _serialize_agent(a: _Agent) -> dict[str, Any]:
    """Serialize Agent。返回双套字段名：
    - 前端用：id/name/desc/icon/bg/color/status/category
    - Console AgentService.toAgentDto 用：agent_id/description/owner_type/owner_id/
      version_type/AGENT_IDENTITY_NAME/paused/disabled/updated_at
    Console 侧缺字段时容错 null，本字段集是当前 ORM 的保守映射（owner_*
    version_type / identity / paused / disabled 暂用占位常量，AGENTICORCHA
    真正管理后台接入后再用真实字段替换）。
    """
    is_paused = a.status == "paused"
    is_disabled = a.status in ("inactive", "disabled")
    return {
        # ── 前端期望 ──
        "id": a.id,
        "name": a.name,
        "desc": a.description,
        "icon": a.icon,
        "bg": a.bg,
        "color": a.color,
        "status": a.status,
        "category": a.category,
        # ── Console FipAgentClient 期望（PHASE3-PLAN §3.1）──
        "agent_id": str(a.id),
        "description": a.description,
        "owner_type": 2,  # PLATFORM（占位：所有 dev seed 都是平台智能体）
        "owner_id": "0",  # 占位：平台属主 id = 0
        "version_type": 2,  # 占位：默认版本类型
        "AGENT_IDENTITY_NAME": "AgenticOrcha",  # 占位：身份标识
        "paused": is_paused,
        "disabled": is_disabled,
        "updated_at": _fmt_iso(a.created_at),  # 占位：fallback to created_at
    }


def _serialize_session(row: _SessionRow) -> dict[str, Any]:
    return {
        "id": row.id,
        "title": row.title,
        "time": _fmt_dt(row.last_message_at),
        "agent": row.agent_name,
        "status": row.status,
    }


def _serialize_session_detail(row: _SessionRow) -> dict[str, Any]:
    """会话详情：基础字段 + 消息列表。"""
    base = _serialize_session(row)
    base["created_at"] = _fmt_dt(row.created_at)
    base["messages"] = [_serialize_message(m) for m in row.messages]
    return base


def _serialize_message(m: _Message) -> dict[str, Any]:
    return {
        "id": m.id,
        "role": m.role,
        "content": m.content,
        "content_type": m.content_type,
        "created_at": _fmt_dt(m.created_at),
    }


def _serialize_task(t: _Task) -> dict[str, Any]:
    return {
        "id": t.id,
        "type": t.type,
        "name": t.name,
        "desc": t.description,
        "status": t.status,
        "time": t.schedule,
    }


def _serialize_notification(n: _Notification) -> dict[str, Any]:
    return {
        "id": n.id,
        "title": n.title,
        "desc": n.description,
        "time": n.time_label,
        "read": n.read,
        "icon": n.icon,
        "color": n.color,
    }


def _serialize_artifact(a: _Artifact) -> dict[str, Any]:
    return {
        "id": a.id,
        "title": a.title,
        "type": a.type,
        "time": a.time_label or _fmt_dt(a.created_at),
        "icon": a.icon,
        "color": a.color,
    }


# ── List 端点规约（2026-08-30 重构）─────────────────────────────────────
# 全部 list 端点默认返回裸 JSON 数组 `List[...]`，与 Console Fip* 客户端
# (`rest.getForObject(url, List.class)`) 和 AgenticOrcha 前端 (`data?.filter()`)
# 的预期一致。如需分页信息，可用 `?paginated=true` opt-in，返回
# `{items, total, page, page_size}` 包装。
_PAGE_SIZE_DEFAULT = 50
_PAGE_SIZE_MAX = 200


def _normalize_pagination(page: int, page_size: int) -> tuple[int, int]:
    page = max(1, int(page or 1))
    page_size = max(1, min(_PAGE_SIZE_MAX, int(page_size or _PAGE_SIZE_DEFAULT)))
    return page, page_size


def _paginated_payload(
    items: list[Any],
    total: int,
    page: int,
    page_size: int,
) -> dict[str, Any]:
    return {
        "items": items,
        "total": int(total),
        "page": page,
        "page_size": page_size,
    }


def _maybe_paginate(
    items: list[Any],
    total: int,
    page: int,
    page_size: int,
    paginated: bool,
) -> list[Any] | dict[str, Any]:
    """Opt-in 分页包装：默认裸数组，`?paginated=true` 才包成 dict。"""
    if paginated:
        return _paginated_payload(items, total, page, page_size)
    return items


# ── 兼容老通道：若 dev DB 拿不到数据，回退到 SkillDescriptionService ──
def _fallback_skills(req: SkillsRequest) -> list[dict[str, Any]]:
    try:
        data = SkillDescriptionService.query_user_skill_descriptions(
            group_id=req.group_id,
            user_id=req.user_id,
            enterprise_id=req.enterprise_id,
            is_farm=req.is_farm,
            conversation_id=req.conversation_id,
        )
        return list(data) if data else []
    except Exception as exc:  # noqa: BLE001
        logger.warning("SkillDescriptionService fallback failed: %s", exc)
        return []


# 注：原 POST /api/v1/skills (list_skills) 已删除，由同路径的 create_skill 替代。
# 前端 SPA 改用 GET /api/v1/skills?group_id=...&user_id=...&enterprise_id=...&is_farm=...（见 list_skills_get）


@app.get("/api/v1/skills")
async def list_skills_get(
    group_id: int = 456,
    user_id: int = 123,
    enterprise_id: int = 789,
    is_farm: bool = False,
    conversation_id: str = "",
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False, description="默认裸数组；设 true 返回 {items,total,page,page_size}"),
    agent_id: int | None = Query(None, description="按绑定过滤：仅返回该 agent 已绑定的 skill"),
) -> list[Any] | dict[str, Any]:
    """GET 版本 `/api/v1/skills` — 兼容 Console FipSkillClient（裸数组）。

    与 POST 端点行为一致（DB 优先，DB 空时回退到 SkillDescriptionService）。

    ?agent_id=N：仅返回绑定到该 agent 的 skill，每条 record 的
    agent_id 字段填充为该值，便于 Console `filterSkillsForAgent` 直接匹配。
    """
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Skill).filter_by(status="active")
        if agent_id is not None:
            bound_ids = [
                row.skill_id for row in
                s.query(_SkillBinding.skill_id).filter_by(agent_id=agent_id).all()
            ]
            if not bound_ids:
                return _maybe_paginate([], 0, page, page_size, paginated)
            query = query.filter(_Skill.id.in_(bound_ids))
        query = query.order_by(_Skill.id.asc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()

        # 拉所有相关 binding（解决 Console filterSkillsForAgent 路径）
        # - 显式 ?agent_id=N：只返该 agent 的 skills，每条 agent_id 都填 N
        # - 未传 agent_id：每条 skill 取第一个 binding 的 agent_id 填入；
        #   多 agent 共享同一 skill 时只有第一个命中（dev 可接受，prod 应走 ?agent_id 路径）
        if agent_id is not None:
            skills = [_serialize_skill(sk, agent_id=agent_id) for sk in rows]
        else:
            skill_ids = [sk.id for sk in rows]
            bindings = (
                s.query(_SkillBinding)
                .filter(_SkillBinding.skill_id.in_(skill_ids))
                .order_by(_SkillBinding.skill_id.asc(), _SkillBinding.id.asc())
                .all()
            )
            binding_map: dict[int, int] = {}
            for b in bindings:
                if b.skill_id not in binding_map:
                    binding_map[b.skill_id] = b.agent_id
            skills = [
                _serialize_skill(sk, agent_id=binding_map.get(sk.id))
                for sk in rows
            ]
    src = "DB"
    if total == 0 and agent_id is None:
        req = SkillsRequest(
            group_id=group_id, user_id=user_id, enterprise_id=enterprise_id,
            is_farm=is_farm, conversation_id=conversation_id,
        )
        all_skills = _fallback_skills(req)
        if all_skills:
            total = len(all_skills)
            start = (page - 1) * page_size
            end = start + page_size
            skills = all_skills[start:end]
            src = "fallback(SkillDescriptionService)"
    logger.info(
        "Returning %d/%d skills (page=%d size=%d, agent_id=%s, %s, paginated=%s)",
        len(skills), total, page, page_size, agent_id, src, paginated,
    )
    return _maybe_paginate(skills, total, page, page_size, paginated)


@app.get("/api/v1/skills/{skill_id}")
async def get_skill(skill_id: int) -> dict[str, Any]:
    """Get skill detail by id."""
    with _dev_session() as s:
        sk = s.query(_Skill).filter_by(id=skill_id).first()
        if sk is None:
            raise HTTPException(status_code=404, detail=f"skill {skill_id} not found")
        return _serialize_skill(sk)


@app.get("/api/v1/agents")
async def list_agents(
    group_id: int = 456,
    user_id: int = 123,
    enterprise_id: int = 789,
    page: int = Query(1, ge=1, description="1-based page index"),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False, description="默认裸数组；设 true 返回 {items,total,page,page_size}"),
) -> list[Any] | dict[str, Any]:
    """List active agents — DB-backed. 默认裸数组；`?paginated=true` 拿包装。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = (
            s.query(_Agent)
            .filter_by(status="active")
            .order_by(_Agent.sort_order.asc(), _Agent.id.asc())
        )
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        agents = [_serialize_agent(a) for a in rows]
    logger.info(
        "Returning %d/%d agents (page=%d size=%d, DB, paginated=%s)",
        len(agents), total, page, page_size, paginated,
    )
    return _maybe_paginate(agents, total, page, page_size, paginated)


@app.get("/api/v1/agents/{agent_id}")
async def get_agent(agent_id: int) -> dict[str, Any]:
    """Get agent detail by id."""
    with _dev_session() as s:
        a = s.query(_Agent).filter_by(id=agent_id).first()
        if a is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        return _serialize_agent(a)


@app.get("/api/agents", include_in_schema=False)
async def list_agents_legacy_alias(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """`/api/agents` legacy alias — Console FipAgentClient 调 `/api/agents`（不带 v1）。

    与 `/api/v1/agents` 行为完全一致。
    """
    return await list_agents(
        page=page, page_size=page_size, paginated=paginated
    )


@app.get("/api/agents/{agent_id}", include_in_schema=False)
async def get_agent_legacy_alias(agent_id: int) -> dict[str, Any]:
    """`/api/agents/{agent_id}` legacy alias — Console FipAgentClient.getAgent 调用。"""
    return await get_agent(agent_id)


@app.get("/api/v1/agents/{agent_id}/skills")
async def list_agent_skills(agent_id: int) -> list[Any]:
    """列出该 agent 已绑定的 skills（裸数组）。

    Console AgentService.getAgentDetail 通过 /api/v1/skills?agent_id=N
    拿带 agent_id 字段的列表（filter 路径）；本接口保留为更直观的快捷方式。
    """
    with _dev_session() as s:
        if s.query(_Agent).filter_by(id=agent_id).first() is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        rows = (
            s.query(_Skill)
            .join(_SkillBinding, _SkillBinding.skill_id == _Skill.id)
            .filter(_SkillBinding.agent_id == agent_id, _Skill.status == "active")
            .order_by(_Skill.id.asc())
            .all()
        )
        skills = [_serialize_skill(sk, agent_id=agent_id) for sk in rows]
    logger.info("agent %d: %d skills bound", agent_id, len(skills))
    return skills


@app.post("/api/v1/agents/{agent_id}/skills")
async def bind_skill(agent_id: int, body: dict[str, Any]) -> dict[str, Any]:
    """绑定 skill 到 agent。body: {"skill_id": <int>}

    已存在绑定视为幂等（返回 200 + 现有 record）。
    """
    skill_id = body.get("skill_id")
    if skill_id is None:
        raise HTTPException(status_code=400, detail="skill_id is required")
    with _dev_session() as s:
        if s.query(_Agent).filter_by(id=agent_id).first() is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        if s.query(_Skill).filter_by(id=skill_id).first() is None:
            raise HTTPException(status_code=404, detail=f"skill {skill_id} not found")
        existing = (
            s.query(_SkillBinding)
            .filter_by(agent_id=agent_id, skill_id=skill_id)
            .first()
        )
        if existing is not None:
            logger.info("agent %d already bound to skill %d (idempotent)", agent_id, skill_id)
            return {"agent_id": agent_id, "skill_id": skill_id, "id": existing.id, "created": False}
        binding = _SkillBinding(agent_id=agent_id, skill_id=skill_id)
        s.add(binding)
        s.flush()
        result = {"agent_id": agent_id, "skill_id": skill_id, "id": binding.id, "created": True}
    logger.info("Bound skill %d → agent %d", skill_id, agent_id)
    return result


@app.delete("/api/v1/agents/{agent_id}/skills/{skill_id}")
async def unbind_skill(agent_id: int, skill_id: int) -> dict[str, Any]:
    """解绑 agent 的 skill。"""
    with _dev_session() as s:
        binding = (
            s.query(_SkillBinding)
            .filter_by(agent_id=agent_id, skill_id=skill_id)
            .first()
        )
        if binding is None:
            raise HTTPException(
                status_code=404,
                detail=f"no binding agent={agent_id} skill={skill_id}",
            )
        s.delete(binding)
    logger.info("Unbound skill %d ← agent %d", skill_id, agent_id)
    return {"deleted": True, "agent_id": agent_id, "skill_id": skill_id}


@app.get("/api/v1/resources")
async def list_resources(
    type: str = "kb",  # kb, ds, metric
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """Get resources — DB-backed (type ∈ kb/ds/metric). 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Resource).filter_by(type=type).order_by(_Resource.id.asc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        resources = [_serialize_resource(r) for r in rows]
    logger.info(
        "Returning %d/%d resources type=%s (page=%d size=%d, DB, paginated=%s)",
        len(resources), total, type, page, page_size, paginated,
    )
    return _maybe_paginate(resources, total, page, page_size, paginated)


def _serialize_resource(r: _Resource) -> dict[str, Any]:
    """Serialize Resource。返回双套字段名：
    - 前端用：id/title/meta/type（无 created_at 消费）
    - Console FipDatasetClient/FipKnowledgeClient 用：
        DatasetDto：id, dataset_id, name, format, version, size_bytes, status, created_at, updated_at
        KnowledgeDto：id, knowledge_id, name, description, dataset_ids[], index_config{}, retrieval{},
                     created_at, updated_at
    """
    base: dict[str, Any] = {
        # ── 前端期望 ──
        "id": r.id,
        "title": r.title,
        "meta": r.meta,
        "type": r.type,
        # ── Console 通用字段（ISO 8601 给 Instant.parse）──
        "name": r.title,
        "created_at": _fmt_iso(r.created_at),
        "updated_at": _fmt_iso(r.created_at),  # 占位：fallback to created_at
    }
    if r.type == "ds":
        base.update({
            "dataset_id": str(r.id),
            "format": "jsonl",  # 占位
            "version": "",      # 占位
            "size_bytes": 0,    # 占位
            "status": "ready",  # 占位
        })
    elif r.type == "kb":
        # Reconstruct index_config from a [index]{json} marker line in meta,
        # if present. Fall back to default config when the marker is absent.
        index_config: dict[str, Any] = {
            "type": "dense",
            "chunk_size": 512,
            "overlap": 50,
            "embedding_model": None,
        }
        if r.meta:
            for ln in r.meta.splitlines():
                if ln.startswith("[index]"):
                    try:
                        import json as _json
                        index_config = _json.loads(ln[len("[index]"):])
                    except Exception:
                        pass
                    break
        base.update({
            "knowledge_id": str(r.id),
            "description": "",   # 占位
            "dataset_ids": [],   # 占位：等关联表接入后填
            "index_config": index_config,
            "retrieval": {       # 占位：默认配置
                "strategy": "vector",
                "top_k": 5,
                "min_score": 0.7,
            },
        })
    return base


@app.get("/api/v1/datasets")
async def list_datasets(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """List datasets — alias for `/api/v1/resources?type=ds` (Console FipDatasetClient). 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Resource).filter_by(type="ds").order_by(_Resource.id.asc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        datasets = [_serialize_resource(r) for r in rows]
    logger.info(
        "Returning %d/%d datasets (page=%d size=%d, DB, paginated=%s)",
        len(datasets), total, page, page_size, paginated,
    )
    return _maybe_paginate(datasets, total, page, page_size, paginated)


@app.get("/api/v1/datasets/{ds_id}")
async def get_dataset(ds_id: int) -> dict[str, Any]:
    """Get dataset detail by id."""
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=ds_id, type="ds").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"dataset {ds_id} not found")
        return _serialize_resource(r)


@app.get("/api/v1/knowledge")
async def list_knowledge(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """List knowledge bases — alias for `/api/v1/resources?type=kb` (Console FipKnowledgeClient). 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Resource).filter_by(type="kb").order_by(_Resource.id.asc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        kbs = [_serialize_resource(r) for r in rows]
    logger.info(
        "Returning %d/%d knowledge (page=%d size=%d, DB, paginated=%s)",
        len(kbs), total, page, page_size, paginated,
    )
    return _maybe_paginate(kbs, total, page, page_size, paginated)


@app.get("/api/v1/knowledge/{kb_id}")
async def get_knowledge(kb_id: int) -> dict[str, Any]:
    """Get knowledge base detail by id."""
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=kb_id, type="kb").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"knowledge {kb_id} not found")
        return _serialize_resource(r)


def _serialize_trigger(t: _Trigger) -> dict[str, Any]:
    """触发器：来自 triggers 表（2026-09-01 接入真表，替代 Notification 临时方案）。

    返回双套字段名：
    - 前端用：id/name/type/schedule/enabled/time/created_at/updated_at
    - Console TriggerService.toTriggerDto 用：id, trigger_id, name, type, schedule,
      agent_id, enabled, created_at, updated_at
    """
    return {
        # ── 共同字段 ──
        "id": t.id,
        "name": t.name,
        "type": t.type,
        "schedule": t.schedule or "",
        "agent_id": str(t.agent_id) if t.agent_id is not None else "",
        "enabled": bool(t.enabled),
        "created_at": _fmt_iso(t.created_at),
        "updated_at": _fmt_iso(t.updated_at),
        # ── 兼容别名 ──
        "trigger_id": str(t.id),
        "title": t.name,
        "time": _fmt_dt(t.created_at),
        "read": not bool(t.enabled),  # 兼容老前端（read=false 表示启用）
    }


@app.get("/api/v1/triggers")
async def list_triggers(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
    agent_id: int | None = Query(None, description="按 agent 过滤"),
) -> list[Any] | dict[str, Any]:
    """List triggers — Console FipTriggerClient 调用的入口（triggers 表）。
    默认裸数组；?paginated=true 拿包装。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Trigger).order_by(_Trigger.id.asc())
        if agent_id is not None:
            query = query.filter_by(agent_id=agent_id)
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        triggers = [_serialize_trigger(t) for t in rows]
    logger.info(
        "Returning %d/%d triggers (page=%d size=%d, agent_id=%s, paginated=%s)",
        len(triggers), total, page, page_size, agent_id, paginated,
    )
    return _maybe_paginate(triggers, total, page, page_size, paginated)


@app.get("/api/v1/triggers/{trigger_id}")
async def get_trigger(trigger_id: int) -> dict[str, Any]:
    """Get trigger detail by id."""
    with _dev_session() as s:
        t = s.query(_Trigger).filter_by(id=trigger_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"trigger {trigger_id} not found")
        return _serialize_trigger(t)


@app.post("/api/v1/triggers")
async def create_trigger(request: dict[str, Any]) -> dict[str, Any]:
    """创建触发器。body: {name, type, schedule?, agent_id?, enabled?}"""
    name = (request.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    with _dev_session() as s:
        t = _Trigger(
            name=name,
            type=request.get("type") or "schedule",
            schedule=request.get("schedule") or "",
            agent_id=request.get("agent_id"),
            enabled=bool(request.get("enabled", True)),
        )
        s.add(t)
        s.flush()
        result = _serialize_trigger(t)
    logger.info("Created trigger id=%s name=%s", result["id"], result["name"])
    return result


@app.put("/api/v1/triggers/{trigger_id}")
async def update_trigger(trigger_id: int, request: dict[str, Any]) -> dict[str, Any]:
    """更新触发器。body: 任一字段 {name, type, schedule, agent_id, enabled}"""
    with _dev_session() as s:
        t = s.query(_Trigger).filter_by(id=trigger_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"trigger {trigger_id} not found")
        for field in ("name", "type", "schedule", "agent_id", "enabled"):
            if field in request:
                setattr(t, field, request[field])
        s.flush()
        result = _serialize_trigger(t)
    logger.info("Updated trigger id=%s", trigger_id)
    return result


@app.delete("/api/v1/triggers/{trigger_id}")
async def delete_trigger(trigger_id: int) -> dict[str, Any]:
    """删除触发器。"""
    with _dev_session() as s:
        t = s.query(_Trigger).filter_by(id=trigger_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"trigger {trigger_id} not found")
        s.delete(t)
    logger.info("Deleted trigger id=%s", trigger_id)
    return {"deleted": trigger_id}


def _agent_gateway_base_url() -> str:
    return os.getenv("SINGLE_AGENT_URL", "http://localhost:8081").rstrip("/")


async def _agent_get_json(path: str) -> dict[str, Any]:
    url = f"{_agent_gateway_base_url()}{path}"
    async with httpx.AsyncClient(timeout=30.0) as client:
        resp = await client.get(url)
        resp.raise_for_status()
        return resp.json()


@app.get("/api/v1/sessions")
async def list_sessions(
    user_id: str = "123",
    limit: int = 1000,
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """Get history sessions — proxied to the single agent gateway (LangGraph checkpointer)。
    agent gateway 当前不支持分页，unified 这边拉全量后切片。默认裸数组。
    """
    page, page_size = _normalize_pagination(page, page_size)
    try:
        data = await _agent_get_json(f"/api/sessions?user_id={user_id}&limit={limit}")
    except Exception as exc:
        logger.warning("Agent session list failed: %s", exc)
        if paginated:
            return _paginated_payload([], 0, page, page_size)
        return []
    all_sessions = []
    for item in data.get("sessions", []):
        all_sessions.append(
            {
                "id": item.get("session_id"),
                "title": item.get("title") or "对话",
                "time": "",
                "agent": "SingleAgent",
                "status": "completed",
                "message_count": item.get("message_count", 0),
            }
        )
    total = len(all_sessions)
    start = (page - 1) * page_size
    end = start + page_size
    sessions = all_sessions[start:end]
    logger.info(
        "Returning %d/%d sessions (page=%d size=%d, agent gateway, paginated=%s)",
        len(sessions), total, page, page_size, paginated,
    )
    return _maybe_paginate(sessions, total, page, page_size, paginated)


@app.get("/api/v1/sessions/{conv_id}")
async def get_session(conv_id: str, user_id: str = "123") -> dict[str, Any]:
    """Get one session with full message history — proxied to the single agent gateway.

    返回 schema 对齐 Console wiremock 期望：{id, title, agent, messages, thread_id}。
    agent gateway 不可达或会话不存在 → 404 + 中文 detail。
    """
    try:
        data = await _agent_get_json(
            f"/api/sessions/detail?user_id={user_id}&session_id={conv_id}"
        )
    except Exception as exc:
        logger.info("Session %s not found via agent gateway: %s", conv_id, exc)
        raise HTTPException(status_code=404, detail=f"session {conv_id} not found") from None
    messages = []
    for i, ev in enumerate(data.get("events", [])):
        if ev.get("event") not in {"user", "assistant"}:
            continue
        messages.append(
            {
                "id": f"m{i}",
                "role": ev.get("event"),
                "content": ev.get("payload", "") or "",
                "content_type": "text",
                "created_at": ev.get("at", "") or "",
            }
        )
    return {
        "id": data.get("session_id", conv_id),
        "title": data.get("title") or "对话",
        "agent": data.get("agent") or "SingleAgent",
        "messages": messages,
        "thread_id": data.get("thread_id", ""),
    }


@app.get("/api/sessions", include_in_schema=False)
async def list_sessions_legacy_alias(
    user_id: str = "123",
    limit: int = Query(50, ge=1, le=200),
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """`/api/sessions` legacy alias — Console FipSessionClient.listSessions 调此路径。"""
    return await list_sessions(
        user_id=user_id, limit=limit,
        page=page, page_size=page_size, paginated=paginated,
    )


@app.get("/api/sessions/detail", include_in_schema=False)
async def get_session_detail_legacy_alias(
    sessionId: str = Query("", description="alias: agent_id (FipSessionClient)"),
    user_id: str = "123",
) -> dict[str, Any]:
    """`/api/sessions/detail?sessionId=X` legacy alias — Console FipSessionClient.getSessionDetail 调此路径。"""
    return await get_session(conv_id=sessionId, user_id=user_id)


@app.get("/api/sessions/{conv_id}", include_in_schema=False)
async def get_session_legacy_alias(conv_id: str, user_id: str = "123") -> dict[str, Any]:
    """`/api/sessions/{conv_id}` legacy alias。"""
    return await get_session(conv_id=conv_id, user_id=user_id)


@app.get("/api/v1/sessions/{conv_id}/messages")
async def list_session_messages(
    conv_id: str,
    user_id: str = "123",
) -> list[dict[str, Any]]:
    """Get message list for one session — proxied to the single agent gateway (LangGraph checkpointer).

    Falls back to the legacy ``_Message`` DB table if the agent gateway is unreachable,
    so historical data from before the rename still loads.
    """
    try:
        data = await _agent_get_json(
            f"/api/sessions/detail?user_id={user_id}&session_id={conv_id}"
        )
        messages: list[dict[str, Any]] = []
        for i, ev in enumerate(data.get("events", [])):
            if ev.get("event") not in {"user", "assistant"}:
                continue
            messages.append(
                {
                    "id": f"m{i}",
                    "role": ev.get("event"),
                    "content": ev.get("payload", "") or "",
                    "content_type": "text",
                    "created_at": ev.get("at", "") or "",
                }
            )
        logger.info(
            "Returning %d messages for conv_id=%s (via agent gateway)",
            len(messages),
            conv_id,
        )
        return messages
    except Exception as exc:
        logger.info("Agent session detail unavailable (%s); falling back to _Message table", exc)

    with _dev_session() as s:
        rows = (
            s.query(_Message)
            .filter_by(session_id=conv_id)
            .order_by(_Message.created_at.asc(), _Message.id.asc())
            .all()
        )
        msgs = [_serialize_message(m) for m in rows]
    logger.info("Returning %d messages for conv_id=%s (via _Message fallback)", len(msgs), conv_id)
    return msgs


@app.get("/api/v1/artifacts")
async def list_artifacts(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """Get artifacts — DB-backed, ordered by created_at desc. 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Artifact).order_by(_Artifact.created_at.desc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        artifacts = [_serialize_artifact(a) for a in rows]
    logger.info(
        "Returning %d/%d artifacts (page=%d size=%d, DB, paginated=%s)",
        len(artifacts), total, page, page_size, paginated,
    )
    return _maybe_paginate(artifacts, total, page, page_size, paginated)


@app.get("/api/v1/artifacts/{artifact_id}")
async def get_artifact(artifact_id: int) -> dict[str, Any]:
    """Get artifact detail by id."""
    with _dev_session() as s:
        a = s.query(_Artifact).filter_by(id=artifact_id).first()
        if a is None:
            raise HTTPException(status_code=404, detail=f"artifact {artifact_id} not found")
        return _serialize_artifact(a)


@app.get("/api/v1/tasks")
async def list_tasks(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """Get tasks — DB-backed. 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = s.query(_Task).order_by(_Task.id.asc())
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        tasks = [_serialize_task(t) for t in rows]
    logger.info(
        "Returning %d/%d tasks (page=%d size=%d, DB, paginated=%s)",
        len(tasks), total, page, page_size, paginated,
    )
    return _maybe_paginate(tasks, total, page, page_size, paginated)


@app.get("/api/v1/tasks/{task_id}")
async def get_task(task_id: int) -> dict[str, Any]:
    """Get task detail by id."""
    with _dev_session() as s:
        t = s.query(_Task).filter_by(id=task_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"task {task_id} not found")
        return _serialize_task(t)


@app.get("/api/v1/notifications")
async def list_notifications(
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """Get notifications — DB-backed, unread first. 默认裸数组。"""
    page, page_size = _normalize_pagination(page, page_size)
    with _dev_session() as s:
        query = (
            s.query(_Notification)
            .order_by(_Notification.read.asc(), _Notification.id.desc())
        )
        total = query.count()
        rows = query.offset((page - 1) * page_size).limit(page_size).all()
        notifs = [_serialize_notification(n) for n in rows]
    logger.info(
        "Returning %d/%d notifications (page=%d size=%d, DB, paginated=%s)",
        len(notifs), total, page, page_size, paginated,
    )
    return _maybe_paginate(notifs, total, page, page_size, paginated)


# ════════════════════════════════════════════════════════════════════════════
# 写接口（POST/PUT/DELETE）— AgenticOrchaConsole 配置后台调用入口
#
# 设计原则：
#   1. 全部要求 X-Internal-Token（与 Console FipInternalTokenProvider 对齐）
#   2. 入参是 dict[str, Any]，便于 Console 端灵活传入；只对必要字段做最基础校验
#   3. 响应一律走既有 _serialize_*（保留双套字段），保持前/后端 schema 兼容
#   4. SQLite 自动建表/seed 已经在 lifespan 完成；首次 INSERT 直接可用
# ════════════════════════════════════════════════════════════════════════════


# ── agents ────────────────────────────────────────────────────────────────
@app.post("/api/v1/agents", dependencies=[Depends(_require_internal)])
async def create_agent(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    with _dev_session() as s:
        a = _Agent(
            name=name,
            description=body.get("description", ""),
            icon=body.get("icon", "fa-robot"),
            bg=body.get("bg", "#FEF3C7"),
            color=body.get("color", "#D97706"),
            category=body.get("category", "通用"),
            status=body.get("status", "active"),
            sort_order=int(body.get("sort_order") or 0),
        )
        s.add(a)
        s.flush()
        s.refresh(a)
        result = _serialize_agent(a)
    logger.info("create_agent id=%s name=%s", result["id"], name)
    return result


@app.put("/api/v1/agents/{agent_id}", dependencies=[Depends(_require_internal)])
async def update_agent(agent_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        a = s.query(_Agent).filter_by(id=agent_id).first()
        if a is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        for field in ("name", "description", "icon", "bg", "color", "category", "status", "sort_order"):
            if field in body and body[field] is not None:
                setattr(a, field, body[field])
        s.flush()
        s.refresh(a)
        result = _serialize_agent(a)
    logger.info("update_agent id=%s", agent_id)
    return result


@app.delete("/api/v1/agents/{agent_id}", dependencies=[Depends(_require_internal)])
async def delete_agent(agent_id: int) -> Response:
    with _dev_session() as s:
        a = s.query(_Agent).filter_by(id=agent_id).first()
        if a is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        s.delete(a)
    logger.info("delete_agent id=%s", agent_id)
    return Response(status_code=204)


# ── skills ────────────────────────────────────────────────────────────────
@app.post("/api/v1/skills", dependencies=[Depends(_require_internal)])
async def create_skill(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    name_cn = (body.get("name_cn") or name).strip()
    with _dev_session() as s:
        if s.query(_Skill).filter_by(name=name).first() is not None:
            raise HTTPException(status_code=409, detail=f"skill name '{name}' already exists")
        sk = _Skill(
            name=name,
            name_cn=name_cn,
            description=body.get("description", ""),
            icon=body.get("icon", "fa-cog"),
            bg=body.get("bg", "#E0F2FE"),
            color=body.get("color", "#0EA5E9"),
            category=body.get("category", "通用"),
            status=body.get("status", "active"),
            usage_count=int(body.get("usage_count") or 0),
        )
        s.add(sk)
        s.flush()
        s.refresh(sk)
        result = _serialize_skill(sk)
    logger.info("create_skill id=%s name=%s", result["id"], name)
    return result


@app.put("/api/v1/skills/{skill_id}", dependencies=[Depends(_require_internal)])
async def update_skill(skill_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        sk = s.query(_Skill).filter_by(id=skill_id).first()
        if sk is None:
            raise HTTPException(status_code=404, detail=f"skill {skill_id} not found")
        for field in ("name_cn", "description", "icon", "bg", "color", "category", "status", "usage_count"):
            if field in body and body[field] is not None:
                setattr(sk, field, body[field])
        if "name" in body and body["name"]:
            sk.name = body["name"]
        s.flush()
        s.refresh(sk)
        result = _serialize_skill(sk)
    logger.info("update_skill id=%s", skill_id)
    return result


@app.delete("/api/v1/skills/{skill_id}", dependencies=[Depends(_require_internal)])
async def delete_skill(skill_id: int) -> Response:
    with _dev_session() as s:
        sk = s.query(_Skill).filter_by(id=skill_id).first()
        if sk is None:
            raise HTTPException(status_code=404, detail=f"skill {skill_id} not found")
        s.delete(sk)
    logger.info("delete_skill id=%s", skill_id)
    return Response(status_code=204)


# ── models (LlmConfig) ────────────────────────────────────────────────────
@app.get("/api/v1/models", dependencies=[Depends(_require_internal)])
async def list_models() -> list[dict[str, Any]]:
    """列出 LlmConfig（dev DB）。Console 配置后台用；空表时返回 seed 默认。"""
    with _dev_session() as s:
        rows = s.query(_LlmConfig).order_by(_LlmConfig.is_default.desc(), _LlmConfig.id.asc()).all()
        return [
            {
                "id": r.id,
                "model_id": r.model_id,
                "display_name": r.display_name,
                "base_url": r.base_url,
                "model_name": r.model_name,
                "api_key": r.api_key,
                "is_default": bool(r.is_default),
                "created_at": _fmt_iso(r.created_at),
            }
            for r in rows
        ]


@app.post("/api/v1/models", dependencies=[Depends(_require_internal)])
async def create_model(body: dict[str, Any]) -> dict[str, Any]:
    model_id = (body.get("model_id") or "").strip()
    if not model_id:
        raise HTTPException(status_code=400, detail="model_id is required")
    with _dev_session() as s:
        if s.query(_LlmConfig).filter_by(model_id=model_id).first() is not None:
            raise HTTPException(status_code=409, detail=f"model_id '{model_id}' already exists")
        if body.get("is_default"):
            s.query(_LlmConfig).filter_by(is_default=True).update({"is_default": False})
        m = _LlmConfig(
            model_id=model_id,
            display_name=body.get("display_name", model_id),
            base_url=body.get("base_url", ""),
            model_name=body.get("model_name", ""),
            api_key=body.get("api_key", ""),
            is_default=bool(body.get("is_default", False)),
        )
        s.add(m)
        s.flush()
        s.refresh(m)
        result = {
            "id": m.id,
            "model_id": m.model_id,
            "display_name": m.display_name,
            "base_url": m.base_url,
            "model_name": m.model_name,
            "api_key": m.api_key,
            "is_default": bool(m.is_default),
            "created_at": _fmt_iso(m.created_at),
        }
    logger.info("create_model id=%s model_id=%s", result["id"], model_id)
    return result


@app.put("/api/v1/models/{model_id}", dependencies=[Depends(_require_internal)])
async def update_model(model_id: str, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        m = s.query(_LlmConfig).filter_by(model_id=model_id).first()
        if m is None:
            raise HTTPException(status_code=404, detail=f"model '{model_id}' not found")
        if body.get("is_default"):
            s.query(_LlmConfig).filter(_LlmConfig.model_id != model_id).update({"is_default": False})
        for field in ("display_name", "base_url", "model_name", "api_key", "is_default"):
            if field in body and body[field] is not None:
                setattr(m, field, body[field])
        s.flush()
        s.refresh(m)
        result = {
            "id": m.id,
            "model_id": m.model_id,
            "display_name": m.display_name,
            "base_url": m.base_url,
            "model_name": m.model_name,
            "api_key": m.api_key,
            "is_default": bool(m.is_default),
            "created_at": _fmt_iso(m.created_at),
        }
    logger.info("update_model model_id=%s", model_id)
    return result


@app.delete("/api/v1/models/{model_id}", dependencies=[Depends(_require_internal)])
async def delete_model(model_id: str) -> Response:
    with _dev_session() as s:
        m = s.query(_LlmConfig).filter_by(model_id=model_id).first()
        if m is None:
            raise HTTPException(status_code=404, detail=f"model '{model_id}' not found")
        s.delete(m)
    logger.info("delete_model model_id=%s", model_id)
    return Response(status_code=204)


# ── datasets (Resource type=ds) ───────────────────────────────────────────
@app.post("/api/v1/datasets", dependencies=[Depends(_require_internal)])
async def create_dataset(body: dict[str, Any]) -> dict[str, Any]:
    title = (body.get("title") or body.get("name") or "").strip()
    if not title:
        raise HTTPException(status_code=400, detail="title is required")
    with _dev_session() as s:
        r = _Resource(title=title, meta=body.get("meta", ""), type="ds")
        s.add(r)
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("create_dataset id=%s title=%s", result["id"], title)
    return result


@app.put("/api/v1/datasets/{ds_id}", dependencies=[Depends(_require_internal)])
async def update_dataset(ds_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=ds_id, type="ds").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"dataset {ds_id} not found")
        if "title" in body and body["title"]:
            r.title = body["title"]
        if "meta" in body and body["meta"] is not None:
            r.meta = body["meta"]
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("update_dataset id=%s", ds_id)
    return result


@app.delete("/api/v1/datasets/{ds_id}", dependencies=[Depends(_require_internal)])
async def delete_dataset(ds_id: int) -> Response:
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=ds_id, type="ds").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"dataset {ds_id} not found")
        s.delete(r)
    logger.info("delete_dataset id=%s", ds_id)
    return Response(status_code=204)


# ── knowledge (Resource type=kb) ──────────────────────────────────────────
@app.post("/api/v1/knowledge", dependencies=[Depends(_require_internal)])
async def create_knowledge(body: dict[str, Any]) -> dict[str, Any]:
    title = (body.get("title") or body.get("name") or "").strip()
    if not title:
        raise HTTPException(status_code=400, detail="title is required")
    with _dev_session() as s:
        r = _Resource(title=title, meta=body.get("meta", ""), type="kb")
        s.add(r)
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("create_knowledge id=%s title=%s", result["id"], title)
    return result


@app.put("/api/v1/knowledge/{kb_id}", dependencies=[Depends(_require_internal)])
async def update_knowledge(kb_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=kb_id, type="kb").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"knowledge {kb_id} not found")
        if "title" in body and body["title"]:
            r.title = body["title"]
        if "meta" in body and body["meta"] is not None:
            r.meta = body["meta"]
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("update_knowledge id=%s", kb_id)
    return result


@app.delete("/api/v1/knowledge/{kb_id}", dependencies=[Depends(_require_internal)])
async def delete_knowledge(kb_id: int) -> Response:
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=kb_id, type="kb").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"knowledge {kb_id} not found")
        s.delete(r)
    logger.info("delete_knowledge id=%s", kb_id)
    return Response(status_code=204)


@app.put("/api/v1/knowledge/{kb_id}/index-config", dependencies=[Depends(_require_internal)])
async def update_knowledge_index_config(kb_id: int, body: dict[str, Any]) -> dict[str, Any]:
    """Update the index_config of a knowledge base.

    Body shape (all optional; missing fields keep the previous value):
        {"type": "dense", "chunk_size": 512, "overlap": 50,
         "embedding_model": "text-embedding-3-small"}

    Persisted into the {@code meta} column as a JSON line prefixed with
    {@code [index]} so {@link _serialize_resource} can reconstruct
    {@code index_config} on read. A dedicated column will replace this
    hack once the ORM gains it.
    """
    with _dev_session() as s:
        r = s.query(_Resource).filter_by(id=kb_id, type="kb").first()
        if r is None:
            raise HTTPException(status_code=404, detail=f"knowledge {kb_id} not found")
        import json as _json
        cfg = {
            "type": body.get("type", "dense"),
            "chunk_size": int(body.get("chunk_size", 512)),
            "overlap": int(body.get("overlap", 50)),
            "embedding_model": body.get("embedding_model"),
        }
        # Strip any previous [index]... block, then append the new one.
        meta_lines = [ln for ln in (r.meta or "").splitlines() if not ln.startswith("[index]")]
        meta_lines.append("[index]" + _json.dumps(cfg, ensure_ascii=False))
        r.meta = "\n".join(meta_lines)
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("update_knowledge_index_config id=%s cfg=%s", kb_id, cfg)
    return result


# ── triggers (Notification 行内映射) ──────────────────────────────────────
@app.post("/api/v1/triggers", dependencies=[Depends(_require_internal)])
async def create_trigger(body: dict[str, Any]) -> dict[str, Any]:
    title = (body.get("title") or body.get("name") or "").strip()
    if not title:
        raise HTTPException(status_code=400, detail="title is required")
    with _dev_session() as s:
        n = _Notification(
            title=title,
            description=body.get("description", ""),
            time_label=body.get("time_label", ""),
            read=bool(body.get("enabled", True)) is False,  # enabled=True → read=false
            icon=body.get("icon", "fa-info-circle"),
            color=body.get("color", "#3B82F6"),
        )
        s.add(n)
        s.flush()
        s.refresh(n)
        result = _serialize_trigger(n)
    logger.info("create_trigger id=%s title=%s", result["id"], title)
    return result


@app.put("/api/v1/triggers/{trigger_id}", dependencies=[Depends(_require_internal)])
async def update_trigger(trigger_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        n = s.query(_Notification).filter_by(id=trigger_id).first()
        if n is None:
            raise HTTPException(status_code=404, detail=f"trigger {trigger_id} not found")
        if "title" in body and body["title"]:
            n.title = body["title"]
        for field in ("description", "time_label", "icon", "color"):
            if field in body and body[field] is not None:
                setattr(n, field, body[field])
        if "enabled" in body and body["enabled"] is not None:
            n.read = not bool(body["enabled"])
        s.flush()
        s.refresh(n)
        result = _serialize_trigger(n)
    logger.info("update_trigger id=%s", trigger_id)
    return result


@app.delete("/api/v1/triggers/{trigger_id}", dependencies=[Depends(_require_internal)])
async def delete_trigger(trigger_id: int) -> Response:
    with _dev_session() as s:
        n = s.query(_Notification).filter_by(id=trigger_id).first()
        if n is None:
            raise HTTPException(status_code=404, detail=f"trigger {trigger_id} not found")
        s.delete(n)
    logger.info("delete_trigger id=%s", trigger_id)
    return Response(status_code=204)


# ════════════════════════════════════════════════════════════════════════════
# Admin 代理：转发到 Agent Gateway :8081（agent_gateway.py:717-744）
#   - /api/admin/drain/*   需 Authorization: Bearer <AGENTICORCHA_INTERNAL_ADMIN_TOKEN>
#   - /api/admin/reload-config  无 auth（agent 端不校验）
#   - unified 侧要求 X-Internal-Token（避免任意来源访问）
# ════════════════════════════════════════════════════════════════════════════


@app.post("/api/admin/reload-config", dependencies=[Depends(_require_internal)])
async def admin_reload_config(request: Request) -> Response:
    body = await request.body()
    return await _agent_admin_proxy("POST", "/api/admin/reload-config", body or None)


@app.post("/api/admin/drain/start", dependencies=[Depends(_require_internal)])
async def admin_drain_start(request: Request) -> Response:
    return await _agent_admin_proxy("POST", "/api/admin/drain/start")


@app.post("/api/admin/drain/stop", dependencies=[Depends(_require_internal)])
async def admin_drain_stop(request: Request) -> Response:
    return await _agent_admin_proxy("POST", "/api/admin/drain/stop")


@app.get("/api/admin/drain/status", dependencies=[Depends(_require_internal)])
async def admin_drain_status(request: Request) -> Response:
    return await _agent_admin_proxy("GET", "/api/admin/drain/status")


@app.post("/api/v1/chat")
async def chat(request: Request) -> StreamingResponse:
    """Accept raw JSON (爱思-input-demo schema shape); route inside gateway.chat."""
    return await gateway.chat(request)


if __name__ == "__main__":
    import uvicorn

    host = os.getenv("SERVER_HOST", "0.0.0.0")
    port = int(os.getenv("SERVER_PORT", "9998"))
    reload = os.getenv("SERVER_RELOAD", "false").lower() == "true"

    logger.info(
        "Starting uvicorn: host=%s, port=%d, reload=%s, log_file=%s",
        host,
        port,
        reload,
        BASE_DIR / "unified_runtime.log",
    )

    uvicorn.run(
        "gateway.unified_main:app",
        host=host,
        port=port,
        reload=reload,
        log_level=os.getenv("LOG_LEVEL", "info").lower(),
        access_log=True,
        log_config=_build_logging_config(),
    )
