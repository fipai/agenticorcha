"""Unified FastAPI entrypoint for skill and workflow runtime backends."""

from __future__ import annotations

import json
import logging
import logging.config
import os
import sys
import time
from collections.abc import AsyncIterator, Iterator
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
from gateway.unified_gateway import UnifiedGateway, _principal_tenant
from gateway.identity_claims import (
    require_verified_jwt_payload,
    validate_principal_claims,
    validate_tenant_context,
)
from gateway.middleware_ops import (
    MetricsMiddleware,
    RequestIdMiddleware,
    current_request_id,
    render_prometheus,
)
from shared.pg_db_util import PgDbUtil

# ── dev 数据层（SQLite via db/）────────────────────────────────────────
from db import init_db as _init_dev_db
from db.database import session_scope as _dev_session
from db.database import readonly_session_scope as _dev_readonly_session
from db.models import (
    Agent as _Agent,
    AgentConfig as _AgentConfig,
    AgentResourceBinding as _AgentResourceBinding,
    Artifact as _Artifact,
    AuditLog as _AuditLog,
    Channel as _Channel,
    ConfigKV as _ConfigKV,
    EvalResult as _EvalResult,
    EvalRun as _EvalRun,
    LlmConfig as _LlmConfig,
    McpServer as _McpServer,
    Message as _Message,
    Notification as _Notification,
    Resource as _Resource,
    Session as _SessionRow,
    Skill as _Skill,
    SkillBinding as _SkillBinding,
    Task as _Task,
    Tenant as _Tenant,
    TokenUsage as _TokenUsage,
    Trigger as _Trigger,
    User as _User,
)

BASE_DIR = Path(__file__).resolve().parent.parent

_APP_LOGGERS = (
    "main",
    "unified_gateway",
    # 名字必须跟模块里的 getLogger(__name__) 完全一致 —— 对不上就拿不到
    # 显式 handler，路由决策("unified chat")会静默消失,线上根本查不到
    # 这次走了哪条路。
    "gateway.unified_gateway",
    "gateway.unified_main",
    "gateway.businessbuilder_integration",
    "gateway.usage_recorder",
    "gateway_proxy",
    "skill_handle",
    "skill_handle.skill_description_service",
    "gateway.skill_handle.skill_description_service",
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
    config = _build_logging_config()
    config["disable_existing_loggers"] = False  # 避免 uvicorn 后续 dictConfig 副作用
    logging.config.dictConfig(config)
    # dictConfig 不会把已存在的 logger 的 disabled 标志复位；任何第三方
    # fileConfig/dictConfig（默认 disable_existing_loggers=True）一旦在进程里
    # 跑过，应用 logger 就永久静音。这里逐个复位。
    for name in _APP_LOGGERS:
        getLogger(name).disabled = False
    lg = getLogger(__name__)
    lg.disabled = False  # 防御: uvicorn configure_logging() 后可能又把 logger.disabled 翻回去
    return lg


logger = _setup_logging()


# ── 启动自检：暴露当前鉴权配置，便于 ops / docker logs 排查 ────────────────────
# 写接口 + admin 代理始终由 _require_internal 强制 X-Internal-Token
# AUTH_REQUIRED 仅控制读接口是否匿名通过；生产部署必须翻 true
_AUTH_REQUIRED_TRUE = frozenset({"true", "1", "yes", "on"})
_AUTH_REQUIRED_FALSE = frozenset({"false", "0", "no", "off"})


def _parse_auth_required(raw: str | None) -> bool:
    """把 AUTH_REQUIRED 解析成布尔值；**缺失 / 空 / 不认识的值一律报错**。

    以前这里是 `os.getenv("AUTH_REQUIRED", "false")` —— 漏配就等于「不鉴权」，
    读接口对全网匿名放行，而日志里只有一行 "AUTH_REQUIRED=False"，没人会去读。
    配置漏掉是运维事故，默默降级是安全事故 —— 所以宁可起不来。
    """
    value = (raw or "").strip().lower()
    if not value:
        raise RuntimeError(
            "AUTH_REQUIRED 未声明：必须显式写成 true（生产）或 false（本地开发）。"
            "不声明就默认放行 = 读接口对全网匿名可访问。"
        )
    if value in _AUTH_REQUIRED_TRUE:
        return True
    if value in _AUTH_REQUIRED_FALSE:
        return False
    raise RuntimeError(
        f"AUTH_REQUIRED 的值 {value!r} 不认识：只接受 true / false"
        f"（也接受 1 / 0、yes / no、on / off）。"
    )


def _auth_required() -> bool:
    """每次都重新读环境变量 —— 缓存会被 mock.patch.dict 之类的改值污染。"""
    return _parse_auth_required(os.getenv("AUTH_REQUIRED"))


def _log_auth_state() -> None:
    """只做披露，不在这里抛异常 —— 抛异常的职责在 _assert_auth_config。"""
    try:
        auth_required: object = _parse_auth_required(os.getenv("AUTH_REQUIRED"))
    except RuntimeError as exc:
        auth_required = f"INVALID ({exc})"
    fip_token = (os.getenv("AGENTICORCHA_FIP_API_TOKEN") or "").strip()
    admin_token = (os.getenv("AGENTICORCHA_INTERNAL_ADMIN_TOKEN") or "").strip()
    logger.warning(
        "[startup] unified_gateway auth state: AUTH_REQUIRED=%s | "
        "fip_api_token=%s | internal_admin_token=%s",
        auth_required,
        "set" if fip_token else "EMPTY (write/admin will 503)",
        "set" if admin_token else "EMPTY (admin proxy will fail)",
    )


# 这些值进过仓库就不再是秘密 —— 公开源码里任何人都能对生产 gateway 写库。
# dev-internal-123 真的在生产当过凭据，直到 2026-11-04 才轮换掉。
_PUBLISHED_WEAK_INTERNAL_TOKENS = frozenset(
    {
        "dev-internal-123",
        "change-me-internal",
        "your-random-token",
        "your-random-internal-token",
    }
)
_MIN_INTERNAL_TOKEN_LENGTH = 32


def _assert_auth_config() -> None:
    """AUTH_REQUIRED=true 就是生产模式：内部写接口的凭据必须是强随机值。

    与 Console 侧 ProdAuthGuard 同一口径 —— 宁可在启动时炸掉，
    也不要让一个可猜测的凭据静默守在写接口前面。

    这里的第一个动作不是检查口令，而是**要求 AUTH_REQUIRED 被显式声明** ——
    声明本身缺失/非法 ⇒ RuntimeError ⇒ 进程在模块导入期就退出，
    端口从未打开。
    """
    auth_required = _auth_required()  # 缺失 / 非法 ⇒ RuntimeError（fail-fast）
    if not auth_required:
        logger.warning(
            "[startup] AUTH_REQUIRED=false —— 这是**开发口径**：读接口对全网匿名放行，"
            "内部写接口的凭据强度也不做检查。生产部署必须是 true。"
        )
        return  # dev 模式：dev-internal-123 是有意为之
    for env_name in ("AGENTICORCHA_FIP_API_TOKEN", "AGENTICORCHA_INTERNAL_ADMIN_TOKEN"):
        value = (os.getenv(env_name) or "").strip()
        if not value:
            raise RuntimeError(
                f"{env_name} 未配置：生产模式不允许内部写接口用空凭据。"
                f"生成方式: openssl rand -hex 32"
            )
        if value in _PUBLISHED_WEAK_INTERNAL_TOKENS:
            raise RuntimeError(
                f"{env_name} 是仓库里公开过的弱口令，生产上等于没有凭据。"
                f"生成方式: openssl rand -hex 32"
            )
        if len(value) < _MIN_INTERNAL_TOKEN_LENGTH:
            raise RuntimeError(
                f"{env_name} 长度不足 {_MIN_INTERNAL_TOKEN_LENGTH} 字符。"
                f"生成方式: openssl rand -hex 32"
            )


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
    prod_env_path = BASE_DIR / ".env"

    # dotenv 用的是 override=True —— 加载完 env 文件后的值才是真正生效的值。
    # 这里先记住加载前的值，才能披露「AUTH_REQUIRED 到底来自哪」。
    auth_required_before = os.getenv("AUTH_REQUIRED")

    if not env_file_path.exists():
        logger.warning("Runtime env file not found: %s", env_file_path)
    load_dotenv(env_file_path, override=True)

    if local_env_path.exists():
        load_dotenv(local_env_path, override=True)
        logger.info("Loaded local secrets: %s", local_env_path)

    auth_required_after = os.getenv("AUTH_REQUIRED")
    if auth_required_before != auth_required_after:
        logger.warning(
            "AUTH_REQUIRED 在加载 env 文件后从 %r 变成 %r（dotenv override=True）—— "
            "生效值以 env 文件为准，OS 环境变量里的值被覆盖了。",
            auth_required_before,
            auth_required_after,
        )
    elif auth_required_after is None:
        logger.warning(
            "AUTH_REQUIRED 未在任何地方声明（OS 环境变量与 env 文件都没有）—— "
            "服务会以「鉴权配置非法」拒绝启动。"
        )

    # 只披露、不修：把 prod/dev 判定改对会让 9 月 29 日那份旧 .env 真的被加载，
    # 而 load_dotenv(override=True) 会用它**覆盖** runtime.env 里的正确配置 ——
    # 修一半比不修更危险。要修就得连带把 override 语义一起改，属于另一件事。
    if runtime_env != "prod" and prod_env_path.exists():
        logger.warning(
            "解析出的运行环境是 %r，但 %s 存在且**从未被加载** —— "
            "_resolve_runtime_env() 只认 argv[1] ∈ {prod, dev}，"
            "而生产启动命令是 `python -m uvicorn gateway.unified_main:app`（argv[1] == '-m'）"
            "⇒ 回落 dev 分支 ⇒ 生产用的 .env 一直没生效。",
            runtime_env,
            prod_env_path,
        )

    chatapi_base_url = os.getenv("CHATAPI_BASE_URL", "")
    api_key = os.getenv("CHATAPI_API_KEY", "")
    logger.info("Runtime environment: %s", runtime_env)
    logger.info("Runtime env file: %s", env_file_path)
    logger.info("CHATAPI_BASE_URL: %s", chatapi_base_url)
    logger.info("CHATAPI_API_KEY configured: %s", bool(api_key and api_key.lower() != "null"))
    return runtime_env


_load_runtime_env()
# 鉴权自检必须排在 env 加载之后 —— 排在前面读的是 OS 环境变量，不是 runtime.env 里的值
# （旧代码就是这样，于是自检与弱口令检查看的都是「没注入的空气」）。
# 放在模块导入期 = 起不来 ⇒ 端口从未打开（比 lifespan 更早，也不受 --lifespan off 影响）。
_log_auth_state()
_assert_auth_config()
SkillDescriptionService.initialize()
LlmUtil.initialize()
PgDbUtil.initialize()

gateway = UnifiedGateway()


_DEFAULT_AGENT_CONFIG: dict[str, Any] = {
    "system_prompt": "你是一个有帮助的助手。",
    "welcome_message": "你好，我可以帮你完成分析、检索和内容生成。",
    "model_id": "deepseek-v4-flash",
    "temperature": 0.7,
    "knowledge_ids": [],
}


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    logger.info("Unified gateway starting")
    await PgDbUtil.ensure_pool()
    # dev 数据层：建表（首次启动）+ seed（如空）
    try:
        _init_dev_db()
        # alembic 的 fileConfig 会把进程级日志配置换成它自己的(root 变成 WARNING +
        # alembic console handler)，迁移跑完把网关的 JSON 日志配置装回去，
        # 否则 root 上的记录不再进 unified_runtime.log。
        _setup_logging()
        with _dev_session() as s:
            n_agents = s.query(_Agent).count()
            n_skills = s.query(_Skill).count()
        if n_agents == 0 or n_skills == 0:
            logger.info("dev DB is empty, seeding…")
            from db.seed import seed_all
            seed_all(force=False)
        _backfill_legacy_agent_configs()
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
        "/metrics",
        "/docs",
        "/redoc",
        "/openapi.json",
        "/docs/oauth2-redirect",
    }
)


def _extract_fip_cookie(request: Request) -> str | None:
    """从 Cookie 头解析 fip_access_token。

    `request.cookies` 在 BaseHTTPMiddleware 里不可靠 (实测返回空 dict)，
    改用直接 parse `Cookie` 头。格式: `k1=v1; k2=v2; ...`。
    找不到 / 解码失败返回 None。
    """
    cookie_header = request.headers.get("Cookie", "")
    if not cookie_header:
        return None
    for chunk in cookie_header.split(";"):
        chunk = chunk.strip()
        if not chunk or "=" not in chunk:
            continue
        name, _, value = chunk.partition("=")
        if name == "fip_access_token":
            from urllib.parse import unquote
            return unquote(value)
    return None


def _expected_internal_token() -> str:
    """Dev/internal fallback token. 优先 env `AGENTICORCHA_FIP_API_TOKEN`,
    兼容老的 `ORCHESTRATOR_INTERNAL_ADMIN_TOKEN`（向后兼容）。"""
    return (
        os.getenv("AGENTICORCHA_FIP_API_TOKEN")
        or os.getenv("ORCHESTRATOR_INTERNAL_ADMIN_TOKEN")
        or ""
    )


# JWKS 进程内缓存 —— 原来每个请求都去 account.fipai.cn 拉一次公钥，
# Account 抖动一下就把所有人打成 401（实测生产 23:03 出现过一串
# /api/v1/* 401，几秒后自动恢复）。公钥轮换周期远长于 TTL，
# 缓存 + 过期兜底不会影响验签正确性。
_JWKS_CACHE: dict[str, Any] | None = None
_JWKS_CACHE_AT: float = 0.0
_JWKS_TTL_SECONDS: float = 300.0


async def _load_jwks(jwks_uri: str, *, force_refresh: bool = False) -> dict[str, Any] | None:
    """取 JWKS：TTL 缓存 + 拉取失败时沿用旧缓存。

    - 缓存新鲜（<300s）直接用，不打扰 Account
    - 拉取失败但有旧缓存 → 沿用旧缓存并告警（验签继续）
    - 两者都没有 → None（此时才 401）
    """
    global _JWKS_CACHE, _JWKS_CACHE_AT
    now = time.monotonic()
    if not force_refresh and _JWKS_CACHE is not None and (now - _JWKS_CACHE_AT) < _JWKS_TTL_SECONDS:
        return _JWKS_CACHE
    try:
        async with httpx.AsyncClient(timeout=3.0) as client:
            resp = await client.get(jwks_uri)
            resp.raise_for_status()
        jwks_dict = resp.json()
        _JWKS_CACHE = jwks_dict
        _JWKS_CACHE_AT = now
        return jwks_dict
    except Exception as exc:
        if _JWKS_CACHE is not None:
            logger.warning("JWKS 拉取失败(%s)，沿用缓存(age=%.0fs)", exc, now - _JWKS_CACHE_AT)
            return _JWKS_CACHE
        logger.warning("JWKS 拉取/解析失败：%s", exc)
        return None


async def _verify_jwt_token(token: str) -> dict[str, Any] | None:
    """校验 JWT（HS256/RS256）。RS256 用 `OAUTH2_JWKS_URI` 拉公钥；
    HS256 用 `OAUTH2_HS_SECRET`。校验失败返回 None。

    Note: 原代码用 PyJWT 的 PyJWKClient,但 ECS .venv311 里只装了 auth0/jwt 1.4.0
    (import 名也是 jwt,没有 PyJWKClient / get_unverified_header),原 import 永远
    ImportError,JWT 校验全失败 → /api/v1/me 全部 401 (admin Java 端读 cookie 走
    自己的 JwtDecoder 不受影响 → /admin/api/v1/me 通,orcha.fipai.cn/ 不通)。
    改为 auth0 jwt 的 JWKSet API + 手动解析 header + 手动 aud/iss 校验
    (auth0 的 JWT.decode 不验 aud/iss)。
    """
    if not token:
        return None
    try:
        import jwt as _jwt
    except ImportError:
        logger.warning("jwt 库未安装,跳过 JWT 校验")
        return None
    # Default to Account production contract: RS256 + JWKS.
    algorithm = (
        os.getenv("OAUTH2_ALGORITHM")
        or os.getenv("FIP_JWT_ALGORITHM")
        or "RS256"
    ).strip()
    key: Any = None
    if algorithm.startswith("HS"):
        secret = os.getenv("OAUTH2_HS_SECRET") or os.getenv("OAUTH2_JWT_SECRET")
        if not secret:
            return None
        # auth0 jwt 用 oct 类型 JWK 装 HS256 secret
        import base64 as _b64
        key = _jwt.jwk_from_dict({
            "kty": "oct",
            "k": _b64.urlsafe_b64encode(secret.encode("utf-8")).rstrip(b"=").decode(),
        })
    else:
        jwks_uri = (
            os.getenv("OAUTH2_JWKS_URI")
            or os.getenv("FIP_JWT_JWKS")
            or "https://account.fipai.cn/.well-known/jwks.json"
        ).strip() or None
        if not jwks_uri:
            return None
        try:
            jwks_dict = await _load_jwks(jwks_uri)
            if jwks_dict is None:
                return None
            jwk_set = _jwt.JWKSet.from_dict(jwks_dict)
            # auth0 jwt 没有 get_unverified_header, 手动解 header
            import base64 as _b64
            import json as _json
            header_b64 = token.split(".", 1)[0]
            header_b64 += "=" * (-len(header_b64) % 4)
            unverified_header = _json.loads(_b64.urlsafe_b64decode(header_b64))
            target_kid = unverified_header.get("kid")
            signing_jwk = None
            for jwk in jwk_set.data:
                if jwk.get_kid() == target_kid:
                    signing_jwk = jwk
                    break
            if signing_jwk is None:
                # kid 对不上 → 大概率是 Account 刚轮换过公钥 → 强制刷新一次再找
                fresh = await _load_jwks(jwks_uri, force_refresh=True)
                if fresh is not None:
                    jwk_set = _jwt.JWKSet.from_dict(fresh)
                    for jwk in jwk_set.data:
                        if jwk.get_kid() == target_kid:
                            signing_jwk = jwk
                            break
            if signing_jwk is None:
                logger.warning("JWKS 中找不到 kid=%s 的 key", target_kid)
                return None
            key = signing_jwk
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
    try:
        payload = _jwt.JWT().decode(token, key, algorithms=[algorithm])
        # auth0 JWT.decode 不验 aud/iss,手动补
        if audience:
            aud_claim = payload.get("aud")
            if isinstance(aud_claim, list):
                if audience not in aud_claim:
                    raise ValueError(f"Audience mismatch: expected {audience}, got {aud_claim}")
            elif aud_claim != audience:
                raise ValueError(f"Audience mismatch: expected {audience}, got {aud_claim}")
        if issuer and payload.get("iss") != issuer:
            raise ValueError(f"Issuer mismatch: expected {issuer}, got {payload.get('iss')}")
        return payload
    except Exception as exc:
        logger.info("JWT 校验失败：%s", exc)
        return None


class _AuthMiddleware(BaseHTTPMiddleware):
    async def dispatch(self, request: Request, call_next):
        if request.url.path in _AUTH_BYPASS_PATHS:
            return await call_next(request)

        # AUTH_REQUIRED 没声明或值非法 ⇒ 拒绝放行（503），**绝不**按「不鉴权」处理。
        # 旧代码这里是 `os.getenv("AUTH_REQUIRED", "false")` —— 漏配 = 匿名放行。
        try:
            auth_required = _auth_required()
        except RuntimeError as exc:
            logger.error("[auth] AUTH_REQUIRED 未声明或非法，拒绝以匿名身份放行：%s", exc)
            return JSONResponse(
                {
                    "error": "service_unavailable",
                    "detail": "鉴权配置非法，服务拒绝以匿名身份放行请求。",
                },
                status_code=503,
            )

        # Phase 5 (Plan B): 跨子域 cookie SSO. 07Account 已在 Set-Cookie 里下发
        # fip_access_token=...; Domain=.fipai.cn, 浏览器自动带, 但 Starlette
        # request.headers 是按 ASGI scope 快照的; 改成: header 缺失时把 cookie
        # 里的 token 注入到 scope["headers"], 后续 request.headers.get 就能读到。
        # 不动 Authorization header 优先级 — header 优先于 cookie。
        #
        # 经验证:`request.cookies` 在 BaseHTTPMiddleware 下不可靠(空 dict),
        # 直接 parse `Cookie` 头。
        auth_header = request.headers.get("Authorization", "")
        from_cookie = False
        if not auth_header:
            cookie_token = _extract_fip_cookie(request)
            if cookie_token:
                # 注意:BaseHTTPMiddleware 里 `request.headers` 是构造时缓存的,
                # 改 `scope["headers"]` 后 `request.headers.get("Authorization")`
                # 仍返回空。直接拿 cookie_token 拼 Bearer 字符串,跳过这一步。
                scope_headers = list(request.scope.get("headers") or [])
                scope_headers = [(k, v) for k, v in scope_headers if k != b"authorization"]
                scope_headers.append((b"authorization", b"Bearer " + cookie_token.encode("utf-8")))
                request.scope["headers"] = scope_headers
                auth_header = "Bearer " + cookie_token
                from_cookie = True

        if auth_header.lower().startswith("bearer "):
            token = auth_header.split(" ", 1)[1].strip()
            payload = await _verify_jwt_token(token)
            try:
                payload = require_verified_jwt_payload(payload)
            except ValueError:
                return JSONResponse(
                    {"error": "unauthorized", "detail": "invalid or expired token"},
                    status_code=401,
                )
            else:
                # Account-specific authorization contract.
                token_type = payload.get("token_type")
                product_scopes = payload.get("product_scopes") if isinstance(payload.get("product_scopes"), list) else []
                roles = payload.get("roles") if isinstance(payload.get("roles"), list) else []
                platform_roles = payload.get("platform_roles") if isinstance(payload.get("platform_roles"), list) else []

                if token_type != "access":
                    return JSONResponse(
                        {"error": "unauthorized", "detail": "token_type must be access"},
                        status_code=401,
                    )
                try:
                    identity = validate_principal_claims(payload)
                    tenant_id = validate_tenant_context(
                        payload, request.headers.get("X-Tenant-Id"), from_cookie=from_cookie
                    )
                except ValueError as exc:
                    return JSONResponse(
                        {"error": "forbidden", "detail": str(exc)},
                        status_code=403,
                    )
                # /api/v1/me 是用户读自己身份(topbar 用),不该被 product scope 卡住 ——
                # 已登录但没 console 权限的用户也应该能看到自己的名字/退出。
                # 其余业务 endpoint 仍然要求 product_scopes 含 'agenticorcha'。
                # (docs/architecture-product.md §「产品级权限」早就写了这条放行口径,
                #  实现里漏了,导致顶栏直接 403。)
                is_me_endpoint = request.url.path == "/api/v1/me"
                if (
                    not is_me_endpoint
                    and "agenticorcha" not in product_scopes
                    and auth_required
                ):
                    return JSONResponse(
                        {"error": "forbidden", "detail": "No access to AgenticOrcha"},
                        status_code=403,
                    )

                request.state.principal = {
                    "auth_mode": "jwt",
                    "principal_type": identity["principal_type"],
                    "service_name": identity["service_name"],
                    "subject": payload.get("user_id") or payload.get("sub"),
                    "tenant_id": tenant_id,
                    "roles": identity["roles"],
                    "platform_roles": identity["platform_roles"],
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

        if auth_required:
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


class _PageSizeAliasMiddleware:
    """主站 SPA 的分页参数叫 pageSize, 后端契约是 page_size。

    FastAPI 会静默忽略未知 query 参数, 于是 pageSize=100 被丢掉、只按默认
    50 条返回, 列表页看起来少了一批。这里在 ASGI 层做别名归一。
    """

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] == "http":
            query = scope.get("query_string") or b""
            if b"pageSize=" in query and b"page_size=" not in query:
                scope["query_string"] = query.replace(b"pageSize=", b"page_size=")
        await self.app(scope, receive, send)


import secrets  # noqa: E402  放在 _AuthMiddleware 后以满足 M-W 顺序

app.add_middleware(_AuthMiddleware)
app.add_middleware(_PageSizeAliasMiddleware)
from utils.cors_config import install_cors  # noqa: E402

install_cors(app, allow_credentials=False)


# ── 写接口鉴权：X-Internal-Token（AgenticOrchaConsole 调用入口）─────────
# 读接口保持匿名（前端 SPA 直接用），仅写接口和 admin 代理强制要求
# X-Internal-Token 一致。Console 端见 FipInternalTokenProvider。
def _fip_api_token() -> str:
    return (os.getenv("AGENTICORCHA_FIP_API_TOKEN") or "").strip()


def _utcnow_naive() -> "datetime":
    """Naive UTC datetime,匹配 DB 列(DateTime without tz)。"""
    from datetime import datetime as _dt
    return _dt.utcnow()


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


def _mount_businessbuilder_router() -> None:
    """Mount the BusinessBuilder integration router (FIP contract §9).

    BusinessBuilder 的 AI 生成功能通过这三个端点委托给 Orcha 的聊天模型。
    Fail-soft: 导入失败只告警,不拖垮整个网关。
    """
    try:
        from gateway.businessbuilder_integration import router as bb_router

        app.include_router(bb_router)
        logger.info("Mounted businessbuilder_integration_router")
    except Exception as exc:
        logger.warning("businessbuilder_integration_router not mounted: %s", exc)


_mount_businessbuilder_router()


@app.get("/health")
async def health_check() -> dict[str, Any]:
    return {
        "status": "ok",
        "service": "agenticorcha-unified-gateway",
        "timestamp": int(time.time()),
    }


@app.get("/metrics", response_class=Response)
async def metrics_endpoint() -> Response:
    """Prometheus 0.0.4 text format. 跳过鉴权 (在 _AUTH_BYPASS_PATHS 加了 /metrics)."""
    body = render_prometheus()
    return Response(content=body, media_type="text/plain; version=0.0.4; charset=utf-8")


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


# ── P2-1 Token 用量聚合(DashboardToken 消费)───────────────────────────


def _sum_optional(rows: list, attr: str) -> int | None:
    """对可空列求和 —— 全是 NULL 时返回 None（未接入），不是 0。"""
    values = [getattr(r, attr) for r in rows if getattr(r, attr, None) is not None]
    if not values:
        return None
    return sum(values)



@app.get("/api/v1/dashboard/token")
async def dashboard_token(
    days: int = Query(30, ge=1, le=365),
    bucket_days: int = Query(1, ge=1, le=30),
) -> dict[str, Any]:
    """聚合 token_usage 表:总/分项 + byAgent + byVendor + 时序 buckets。

    来自 agent gateway 在 chat 流结束时通过 ``/api/v1/internal/token_usage`` 上报。
    """
    from datetime import datetime, timedelta, timezone

    cutoff = datetime.now(timezone.utc) - timedelta(days=days)
    bucket_seconds = bucket_days * 86400

    with _dev_readonly_session() as s:
        rows = (
            s.query(_TokenUsage)
            .filter(_TokenUsage.at >= cutoff)
            .all()
        )

        total_tokens = sum(r.total_tokens for r in rows)
        # 拆分列可能是 NULL（direct_llm 只报总量，拆不出来）。
        # 全为 NULL 时返回 None ——「未接入」，不是 0。
        prompt_tokens = _sum_optional(rows, "prompt_tokens")
        completion_tokens = _sum_optional(rows, "completion_tokens")
        cache_hit_tokens = _sum_optional(rows, "cache_hit_tokens")

        by_agent: dict[str, int] = {}
        by_vendor: dict[str, int] = {}
        by_model: dict[str, int] = {}
        for r in rows:
            by_agent[r.agent_name or "(unknown)"] = by_agent.get(r.agent_name or "(unknown)", 0) + r.total_tokens
            by_vendor[r.provider or "unknown"] = by_vendor.get(r.provider or "unknown", 0) + r.total_tokens
            key = f"{r.provider or 'unknown'}/{r.model or '?'}"
            by_model[key] = by_model.get(key, 0) + r.total_tokens

        # 时序 buckets: 按 at 切到 bucket_seconds 粒度
        bucket_totals: dict[int, int] = {}
        for r in rows:
            ts = int(r.at.replace(tzinfo=timezone.utc).timestamp())
            bucket_idx = ts // bucket_seconds
            bucket_totals[bucket_idx] = bucket_totals.get(bucket_idx, 0) + r.total_tokens
        # 填零到今天
        end_ts = int(datetime.now(timezone.utc).timestamp())
        start_ts = int(cutoff.timestamp())
        end_bucket = end_ts // bucket_seconds
        start_bucket = start_ts // bucket_seconds
        timeseries = []
        for b in range(start_bucket, end_bucket + 1):
            bucket_ts = b * bucket_seconds
            timeseries.append({
                "timestamp": datetime.fromtimestamp(bucket_ts, timezone.utc).isoformat(),
                "tokens": bucket_totals.get(b, 0),
            })

    return {
        "window_days": days,
        "bucket_days": bucket_days,
        "totalTokens": total_tokens,
        "promptTokens": prompt_tokens,
        "completionTokens": completion_tokens,
        "cacheHitTokens": cache_hit_tokens,
        "cacheHitRate": (
            round(cache_hit_tokens / prompt_tokens * 100, 1)
            if prompt_tokens else None
        ),
        "byAgent": by_agent,
        "byVendor": by_vendor,
        "byModel": by_model,
        "timeseries": timeseries,
    }


@app.get("/api/v1/dashboard/activity")
async def dashboard_activity(
    days: int = Query(30, ge=1, le=365),
) -> dict[str, Any]:
    """活跃度聚合 — DAU / 调用次数 / 每日曲线(Console 业务分析页消费)。

    只统计 ``data_source='REAL'`` 的会话;平台内置的演示会话不计入任何数字,
    否则 DAU / 调用量会被 seed 数据撑成假繁荣。

    口径:
      * 调用次数 = REAL 会话下 role='assistant' 的消息数(每条 = 一次模型调用)
      * DAU = 近 24h 内有调用、且能归属到 user_id 的不同用户数;
        窗口内有会话但都关联不到用户时返回 null(未接入),此时调用次数仍然可用
      * daily = 近 days 天每天的调用次数
    """
    from datetime import datetime, timedelta

    # DB 列是 naive UTC(DateTime without tz),比较时也必须用 naive,否则 TypeError
    now = datetime.utcnow()
    cutoff = now - timedelta(days=days)

    with _dev_readonly_session() as s:
        rows = (
            s.query(_Message, _SessionRow)
            .join(_SessionRow, _Message.session_id == _SessionRow.id)
            .filter(_SessionRow.data_source == "REAL")
            .filter(_Message.created_at >= cutoff)
            .all()
        )

        daily: dict[str, int] = {}
        total = 0
        window_start = now - timedelta(hours=24)
        users_24h: set[int] = set()
        sessions_24h: set[str] = set()
        invocations_24h = 0
        for msg, sess in rows:
            if msg.role != "assistant":
                continue
            total += 1
            day = msg.created_at.date().isoformat()
            daily[day] = daily.get(day, 0) + 1
            if msg.created_at >= window_start:
                invocations_24h += 1
                sessions_24h.add(sess.id)
                if sess.user_id is not None:
                    users_24h.add(sess.user_id)

    today = now.date().isoformat()
    today_invocations = daily.get(today, 0)

    # 窗口内一个会话都没有 → DAU 是真实的 0
    # 窗口内有会话但都关联不到 user_id → DAU 无从归属,返回 null 而不是 0
    # 注意 sessions_24h 是集合,拿它跟 0 比永远 False —— 那会让 DAU 恒为 null(未接入),
    # 哪怕压根没人用过平台也显示「未接入」。
    if not sessions_24h:
        dau: int | None = 0
    elif users_24h:
        dau = len(users_24h)
    else:
        dau = None

    timeseries = [
        {"date": (now.date() - timedelta(days=i)).isoformat(),
         "count": daily.get((now.date() - timedelta(days=i)).isoformat(), 0)}
        for i in range(days - 1, -1, -1)
    ]

    return {
        "windowDays": days,
        "dau": dau,
        "dauAttributable": dau is not None,
        "sessions24h": len(sessions_24h),
        "totalInvocations": total,
        "todayInvocations": today_invocations,
        "invocations24h": invocations_24h,
        "daily": timeseries,
        "dataSource": "REAL",
    }


@app.get("/api/v1/observability/dashboard")
async def observability_dashboard(
    request: Request,
    ping: bool = Query(False, description="探活下游 sandbox/direct_llm/console"),
) -> dict[str, Any]:
    """运维总览 — 服务健康 + 库表行数 + 24h/7d token usage + 最近 eval/audit/audit.

    ping=True 时探活 :44772 (execd) / :7998 (direct_llm) / :8088 (console);
    关闭时只查 DB, 适合 Prom 高频抓取。
    """
    import asyncio
    import sqlite3
    from datetime import datetime, timedelta, timezone
    from pathlib import Path

    request_id = getattr(request.state, "request_id", None) or current_request_id()

    # ── DB 行数 (单连接 + 单 SQL, 避免 ORM 反射开销) ──
    # 优先 env LLM_DB_PATH (与 ECS runtime.env 一致), 本地默认相对 ./data/dev.db
    db_path_str = (
        os.getenv("LLM_DB_PATH")
        or str(Path(__file__).resolve().parent.parent / "data" / "dev.db")
    )
    db_path = Path(db_path_str)
    table_counts: dict[str, int] = {}
    db_size_bytes: int = 0
    try:
        if db_path.exists():
            db_size_bytes = db_path.stat().st_size
            con = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True, timeout=2.0)
            try:
                cur = con.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'alembic_%'")
                tables = [r[0] for r in cur.fetchall()]
                for tbl in tables:
                    try:
                        (n,) = con.execute(f"SELECT COUNT(*) FROM [{tbl}]").fetchone()
                        table_counts[tbl] = int(n)
                    except sqlite3.OperationalError:
                        table_counts[tbl] = -1  # 表查询失败 (损坏 / lock)
            finally:
                con.close()
    except Exception as exc:  # noqa: BLE001
        table_counts = {"_error": str(exc)}

    # ── 24h / 7d token usage 聚合 ──
    token_24h = token_7d = 0
    try:
        from db.models import TokenUsage as _TU  # noqa: WPS433
        cutoff_24h = datetime.now(timezone.utc) - timedelta(hours=24)
        cutoff_7d = datetime.now(timezone.utc) - timedelta(days=7)
        with _dev_session() as s:
            token_24h = (
                s.query(_TU).filter(_TU.at >= cutoff_24h).with_entities(_TU.total_tokens).all()
            )
            token_24h = sum(int(r[0] or 0) for r in token_24h)
            token_7d = (
                s.query(_TU).filter(_TU.at >= cutoff_7d).with_entities(_TU.total_tokens).all()
            )
            token_7d = sum(int(r[0] or 0) for r in token_7d)
    except Exception as exc:  # noqa: BLE001
        token_24h = token_7d = -1

    # ── 最近 5 条 eval / audit ──
    recent_eval: list[dict[str, Any]] = []
    recent_audit: list[dict[str, Any]] = []
    try:
        from db.models import EvalRun as _ER, AuditLog as _AL  # noqa: WPS433
        with _dev_session() as s:
            for r in (
                s.query(_ER).order_by(_ER.created_at.desc()).limit(5).all()
            ):
                rate = (
                    round(r.dataset_passed / r.dataset_size * 100, 1)
                    if r.dataset_size else 0
                )
                recent_eval.append({
                    "id": r.id,
                    "name": r.name,
                    "target": r.target_name,
                    "passRate": rate,
                    "score": r.score,
                    "datasetSize": r.dataset_size,
                    "datasetPassed": r.dataset_passed,
                    "status": r.status,
                    "createdAt": _fmt_iso(r.created_at),
                })
            for r in (
                s.query(_AL).order_by(_AL.at.desc()).limit(5).all()
            ):
                recent_audit.append({
                    "id": r.id,
                    "action": r.action,
                    "target": r.target,
                    "source": r.source,
                    "actor": r.actor,
                    "ip": r.ip,
                    "at": _fmt_iso(r.at),
                })
    except Exception as exc:  # noqa: BLE001
        recent_audit = [{"_error": str(exc)}]

    out: dict[str, Any] = {
        "request_id": request_id,
        "ts": int(time.time()),
        "db": {
            "path": str(db_path),
            "size_bytes": db_size_bytes,
            "tables": table_counts,
        },
        "token_usage": {"last_24h": token_24h, "last_7d": token_7d},
        "recent": {"eval_runs": recent_eval, "audit_logs": recent_audit},
    }

    if ping:
        async def _probe(name: str, url: str) -> dict[str, Any]:
            t0 = time.perf_counter()
            try:
                async with httpx.AsyncClient(timeout=2.0) as c:
                    r = await c.get(url)
                return {"name": name, "url": url, "ok": r.status_code < 500, "status": r.status_code, "ms": int((time.perf_counter() - t0) * 1000)}
            except Exception as exc:  # noqa: BLE001
                return {"name": name, "url": url, "ok": False, "error": str(exc)[:120], "ms": int((time.perf_counter() - t0) * 1000)}

        probes = await asyncio.gather(
            _probe("execd", "http://127.0.0.1:44772/healthz"),
            _probe("direct_llm", "http://127.0.0.1:7998/health"),
            _probe("console", "http://127.0.0.1:8088/actuator/health"),
        )
        out["services"] = probes
    return out


@app.post("/api/v1/internal/token_usage", dependencies=[Depends(_require_internal)])
async def internal_record_token_usage(body: dict[str, Any]) -> dict[str, Any]:
    """Agent gateway 在 chat 流结束时调用 — 写入一条 token_usage。

    body 字段(可选):conversation_id, user_id, tenant_id, tenant_uuid, agent_name,
    provider, model, prompt_tokens, completion_tokens, total_tokens,
    cache_hit_tokens, cache_miss_tokens, is_mock。

    tenant_uuid 是跨产品统一租户键（Account 的 tenant_uuid），与 tenant_id 并存。
    拿不到就留 null,不猜:没有依据的键比空键更糟。
    """
    from datetime import datetime, timezone

    at_raw = body.get("at")
    at = None
    if at_raw:
        try:
            at = datetime.fromisoformat(str(at_raw).replace("Z", "+00:00"))
            if at.tzinfo is None:
                at = at.replace(tzinfo=timezone.utc)
        except ValueError:
            at = None

    prompt = int(body.get("prompt_tokens") or 0)
    completion = int(body.get("completion_tokens") or 0)
    total = int(body.get("total_tokens") or 0)
    if total <= 0:
        total = prompt + completion

    with _dev_session() as s:
        row = _TokenUsage(
            conversation_id=(body.get("conversation_id") or None),
            user_id=body.get("user_id") if isinstance(body.get("user_id"), int) else None,
            tenant_id=(body.get("tenant_id") or None),
            tenant_uuid=(body.get("tenant_uuid") or None),
            agent_name=(body.get("agent_name") or None),
            provider=(body.get("provider") or "unknown")[:32],
            model=(body.get("model") or "")[:64],
            prompt_tokens=prompt,
            completion_tokens=completion,
            total_tokens=total,
            cache_hit_tokens=int(body.get("cache_hit_tokens") or 0),
            cache_miss_tokens=int(body.get("cache_miss_tokens") or 0),
            is_mock=1 if body.get("is_mock") else 0,
            at=at or datetime.now(timezone.utc),
        )
        s.add(row)
        s.flush()
        rid = row.id
    logger.info(
        "token_usage recorded id=%s conv=%s agent=%s total=%d",
        rid, row.conversation_id, row.agent_name, total,
    )
    return {"id": rid, "ok": True}


# ── P2-2: 大数据量导出 endpoint ────────────────────────────────────────
# 解决 Console 列表页因 sessions/notifications/token_usage 行数累积到
# 几千行后 fetch+render 卡顿。服务端流式输出 CSV / JSON,前端用 <a download> 落盘。
# 不分页 → 全表扫描 + 一次性 encode,适合 dev/中规模数据(几十万行内);
# 千万级以后再切异步 + S3 / 预签名 URL。

_EXPORT_TABLES = {
    "sessions": _SessionRow,
    "notifications": _Notification,
    "token_usage": _TokenUsage,
}


def _csv_escape(v: Any) -> str:
    """转义 CSV 字段:含 , " \n 的值用双引号包裹,内部 " 加双。"""
    if v is None:
        return ""
    s = str(v)
    if any(c in s for c in (",", "\"", "\n", "\r")):
        return '"' + s.replace('"', '""') + '"'
    return s


@app.get("/api/v1/export/{table}")
async def export_table(
    table: str,
    format: str = Query("csv", pattern="^(csv|json)$"),
    limit: int = Query(50000, ge=1, le=500000),
) -> StreamingResponse:
    """流式导出指定表为 CSV / JSON。

    Path ``table`` ∈ {sessions, notifications, token_usage}
    Query ``format`` ∈ {csv, json};``limit`` 控制最多导多少行(默认 5w)。

    返回 ``Content-Disposition: attachment`` 让浏览器触发下载。
    """
    if table not in _EXPORT_TABLES:
        raise HTTPException(
            status_code=404,
            detail=f"unknown table '{table}'; allowed: {sorted(_EXPORT_TABLES)}",
        )
    model = _EXPORT_TABLES[table]

    with _dev_session() as s:
        rows = s.query(model).order_by(model.id.asc()).limit(limit).all()
        # 序列化在 session 内完成,避免 lazy load 后 session 已关
        if format == "csv":
            # 收集列名(取 ORM __table__.columns 顺序)
            cols = [c.name for c in model.__table__.columns]
            data: list[list[str]] = []
            for r in rows:
                data.append([_csv_escape(getattr(r, c, "")) for c in cols])
            header = ",".join(cols)

            def _gen_csv() -> Iterator[str]:
                yield header + "\n"
                for row in data:
                    yield ",".join(row) + "\n"

            filename = f"{table}.csv"
            return StreamingResponse(
                _gen_csv(),
                media_type="text/csv; charset=utf-8",
                headers={"Content-Disposition": f'attachment; filename="{filename}"'},
            )
        else:  # json
            cols = [c.name for c in model.__table__.columns]

            def _gen_json() -> Iterator[str]:
                yield "[\n"
                first = True
                for r in rows:
                    obj = {c: getattr(r, c, None) for c in cols}
                    # datetime → isoformat str(JSON 不接受 naive datetime)
                    for k, v in list(obj.items()):
                        if hasattr(v, "isoformat"):
                            obj[k] = v.isoformat()
                    line = json.dumps(obj, ensure_ascii=False, default=str)
                    if first:
                        yield line
                        first = False
                    else:
                        yield ",\n" + line
                yield "\n]\n"

            filename = f"{table}.json"
            return StreamingResponse(
                _gen_json(),
                media_type="application/json; charset=utf-8",
                headers={"Content-Disposition": f'attachment; filename="{filename}"'},
            )


# ── P2-3: audit_log 列表查询 ────────────────────────────────────────
@app.get("/api/v1/audit/logs")
async def list_audit_logs(
    limit: int = Query(100, ge=1, le=1000),
    offset: int = Query(0, ge=0),
    actor: str | None = Query(None),
    action: str | None = Query(None),
    target_prefix: str | None = Query(None),
    days: int = Query(7, ge=1, le=90),
) -> dict[str, Any]:
    """按时间倒序列出 audit_log,支持 actor / action / 时间窗筛选。

    返回 {items: [...], total: int}。target_prefix 用于「只看某资源类型」
    的过滤(传 "agents/" 只看 agent 相关操作)。
    """
    from datetime import datetime, timedelta, timezone
    cutoff = datetime.now(timezone.utc) - timedelta(days=days)
    with _dev_session() as s:
        q = s.query(_AuditLog).filter(_AuditLog.at >= cutoff)
        if actor:
            q = q.filter(_AuditLog.actor == actor)
        if action:
            q = q.filter(_AuditLog.action == action)
        if target_prefix:
            q = q.filter(_AuditLog.target.like(f"{target_prefix}%"))
        total = q.count()
        rows = q.order_by(_AuditLog.id.desc()).offset(offset).limit(limit).all()
        items = [
            {
                "id": r.id,
                "actor": r.actor,
                "action": r.action,
                "target": r.target,
                "source": r.source,
                "tenantId": r.tenant_id,
                "ip": r.ip,
                "metadata": json.loads(r.metadata_json or "{}") if r.metadata_json else None,
                "at": r.at.isoformat() if r.at else None,
            }
            for r in rows
        ]
    return {"items": items, "total": total}


# ── P2-4: tenants CRUD ──────────────────────────────────────────────
def _serialize_tenant(t: _Tenant) -> dict[str, Any]:
    return {
        "id": t.id,
        "name": t.name,
        "displayName": t.display_name,
        "plan": t.plan,
        "status": t.status,
        "quotaConfig": json.loads(t.quota_config) if t.quota_config else None,
        "ssoConfig": json.loads(t.sso_config) if t.sso_config else None,
        "billingEmail": t.billing_email,
        "contactName": t.contact_name,
        "contactPhone": t.contact_phone,
        "note": t.note,
        "createdAt": t.created_at.isoformat() if t.created_at else None,
        "updatedAt": t.updated_at.isoformat() if t.updated_at else None,
    }


@app.get("/api/v1/tenants")
async def list_tenants(
    limit: int = Query(100, ge=1, le=500),
    offset: int = Query(0, ge=0),
    plan: str | None = Query(None),
    status: str | None = Query(None),
) -> dict[str, Any]:
    with _dev_session() as s:
        q = s.query(_Tenant)
        if plan:
            q = q.filter(_Tenant.plan == plan)
        if status:
            q = q.filter(_Tenant.status == status)
        total = q.count()
        rows = q.order_by(_Tenant.id.asc()).offset(offset).limit(limit).all()
        return {
            "items": [_serialize_tenant(r) for r in rows],
            "total": total,
        }


@app.post("/api/v1/tenants", dependencies=[Depends(_require_internal)])
async def create_tenant(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    with _dev_session() as s:
        existing = s.query(_Tenant).filter(_Tenant.name == name).first()
        if existing:
            raise HTTPException(status_code=409, detail=f"tenant '{name}' already exists")
        t = _Tenant(
            name=name[:64],
            display_name=(body.get("displayName") or name)[:128],
            plan=(body.get("plan") or "free")[:32],
            status=(body.get("status") or "active")[:16],
            quota_config=json.dumps(body.get("quotaConfig") or {}, ensure_ascii=False) if body.get("quotaConfig") is not None else None,
            sso_config=json.dumps(body.get("ssoConfig") or {}, ensure_ascii=False) if body.get("ssoConfig") is not None else None,
            billing_email=(body.get("billingEmail") or None),
            contact_name=(body.get("contactName") or None),
            contact_phone=(body.get("contactPhone") or None),
            note=(body.get("note") or None),
        )
        s.add(t)
        s.flush()
        return _serialize_tenant(t)


@app.put("/api/v1/tenants/{tenant_id}", dependencies=[Depends(_require_internal)])
async def update_tenant(tenant_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        t = s.query(_Tenant).filter(_Tenant.id == tenant_id).first()
        if not t:
            raise HTTPException(status_code=404, detail=f"tenant {tenant_id} not found")
        if "displayName" in body:
            t.display_name = (body["displayName"] or t.display_name)[:128]
        if "plan" in body:
            t.plan = (body["plan"] or "free")[:32]
        if "status" in body:
            t.status = (body["status"] or "active")[:16]
        if "quotaConfig" in body:
            t.quota_config = json.dumps(body["quotaConfig"], ensure_ascii=False) if body["quotaConfig"] is not None else None
        if "ssoConfig" in body:
            t.sso_config = json.dumps(body["ssoConfig"], ensure_ascii=False) if body["ssoConfig"] is not None else None
        if "billingEmail" in body:
            t.billing_email = body["billingEmail"] or None
        if "contactName" in body:
            t.contact_name = body["contactName"] or None
        if "contactPhone" in body:
            t.contact_phone = body["contactPhone"] or None
        if "note" in body:
            t.note = body["note"] or None
        s.flush()
        return _serialize_tenant(t)


@app.delete("/api/v1/tenants/{tenant_id}", dependencies=[Depends(_require_internal)])
async def delete_tenant(tenant_id: int) -> dict[str, Any]:
    with _dev_session() as s:
        t = s.query(_Tenant).filter(_Tenant.id == tenant_id).first()
        if not t:
            raise HTTPException(status_code=404, detail=f"tenant {tenant_id} not found")
        s.delete(t)
        return {"ok": True, "id": tenant_id}


# ── P2-5: MCP Servers CRUD ─────────────────────────────────────────
def _serialize_mcp(m: _McpServer) -> dict[str, Any]:
    return {
        "id": m.id,
        "name": m.name,
        "displayName": m.display_name,
        "description": m.description,
        "transport": m.transport,
        "url": m.url,
        "envConfig": json.loads(m.env_config) if m.env_config else None,
        "tools": json.loads(m.tools_json) if m.tools_json else [],
        "enabled": m.enabled,
        "status": m.status,
        "lastCheckAt": m.last_check_at.isoformat() if m.last_check_at else None,
        "lastError": m.last_error,
        "createdAt": m.created_at.isoformat() if m.created_at else None,
        "updatedAt": m.updated_at.isoformat() if m.updated_at else None,
    }


@app.get("/api/v1/mcp/servers")
async def list_mcp_servers(
    limit: int = Query(100, ge=1, le=500),
    offset: int = Query(0, ge=0),
    enabled: bool | None = Query(None),
    status: str | None = Query(None),
) -> dict[str, Any]:
    with _dev_session() as s:
        q = s.query(_McpServer)
        if enabled is not None:
            q = q.filter(_McpServer.enabled == enabled)
        if status:
            q = q.filter(_McpServer.status == status)
        total = q.count()
        rows = q.order_by(_McpServer.id.asc()).offset(offset).limit(limit).all()
        return {
            "items": [_serialize_mcp(r) for r in rows],
            "total": total,
        }


@app.post("/api/v1/mcp/servers", dependencies=[Depends(_require_internal)])
async def create_mcp_server(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    with _dev_session() as s:
        if s.query(_McpServer).filter(_McpServer.name == name).first():
            raise HTTPException(status_code=409, detail=f"mcp server '{name}' already exists")
        m = _McpServer(
            name=name[:64],
            display_name=(body.get("displayName") or name)[:128],
            description=(body.get("description") or "")[:1024],
            transport=(body.get("transport") or "http")[:16],
            url=(body.get("url") or None),
            env_config=json.dumps(body.get("envConfig") or {}, ensure_ascii=False) if body.get("envConfig") else None,
            tools_json=json.dumps(body.get("tools") or [], ensure_ascii=False) if body.get("tools") else None,
            enabled=bool(body.get("enabled", True)),
            status="unknown",
        )
        s.add(m)
        s.flush()
        return _serialize_mcp(m)


@app.put("/api/v1/mcp/servers/{server_id}", dependencies=[Depends(_require_internal)])
async def update_mcp_server(server_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        m = s.query(_McpServer).filter(_McpServer.id == server_id).first()
        if not m:
            raise HTTPException(status_code=404, detail=f"mcp server {server_id} not found")
        if "displayName" in body:
            m.display_name = (body["displayName"] or m.display_name)[:128]
        if "description" in body:
            m.description = (body["description"] or "")[:1024]
        if "transport" in body:
            m.transport = (body["transport"] or "http")[:16]
        if "url" in body:
            m.url = body["url"] or None
        if "envConfig" in body:
            m.env_config = json.dumps(body["envConfig"], ensure_ascii=False) if body["envConfig"] else None
        if "tools" in body:
            m.tools_json = json.dumps(body["tools"], ensure_ascii=False) if body["tools"] else None
        if "enabled" in body:
            m.enabled = bool(body["enabled"])
        s.flush()
        return _serialize_mcp(m)


@app.delete("/api/v1/mcp/servers/{server_id}", dependencies=[Depends(_require_internal)])
async def delete_mcp_server(server_id: int) -> dict[str, Any]:
    with _dev_session() as s:
        m = s.query(_McpServer).filter(_McpServer.id == server_id).first()
        if not m:
            raise HTTPException(status_code=404, detail=f"mcp server {server_id} not found")
        s.delete(m)
        return {"ok": True, "id": server_id}


@app.post("/api/v1/mcp/servers/{server_id}/check", dependencies=[Depends(_require_internal)])
async def health_check_mcp_server(server_id: int) -> dict[str, Any]:
    """轻量级 health check:HTTP transport 试 GET / 或 ping 路径,
    更新 status / last_check_at / last_error。失败不抛错,只更新字段。"""
    import httpx as _httpx
    with _dev_session() as s:
        m = s.query(_McpServer).filter(_McpServer.id == server_id).first()
        if not m:
            raise HTTPException(status_code=404, detail=f"mcp server {server_id} not found")
        url = m.url
        transport = m.transport
        old_status = m.status
        new_status = "unknown"
        last_error = None
        if not url:
            new_status = "unconfigured"
            last_error = "url is empty"
        elif transport in ("http", "sse"):
            try:
                async with _httpx.AsyncClient(timeout=5.0) as c:
                    r = await c.get(url.rstrip("/") + "/")
                    new_status = "healthy" if r.status_code < 500 else "unhealthy"
                    if new_status == "unhealthy":
                        last_error = f"HTTP {r.status_code}"
            except Exception as exc:
                new_status = "unhealthy"
                last_error = str(exc)[:512]
        else:
            # stdio/websocket 暂不支持自动 check,标 unknown
            new_status = "unknown"
            last_error = "transport not supported for auto check"
        m.status = new_status
        m.last_check_at = _utcnow_naive()
        m.last_error = last_error
        s.flush()
        return {
            "id": server_id,
            "previousStatus": old_status,
            "currentStatus": new_status,
            "lastError": last_error,
            "lastCheckAt": m.last_check_at.isoformat(),
        }


# ── P2-6: Channels CRUD ───────────────────────────────────────────
def _serialize_channel(c: _Channel) -> dict[str, Any]:
    return {
        "id": c.id,
        "name": c.name,
        "displayName": c.display_name,
        "type": c.type,
        "config": json.loads(c.config_json) if c.config_json else {},
        "agents": json.loads(c.agents_json) if c.agents_json else [],
        "enabled": c.enabled,
        "status": c.status,
        "lastCheckAt": c.last_check_at.isoformat() if c.last_check_at else None,
        "lastError": c.last_error,
        "note": c.note,
        "createdAt": c.created_at.isoformat() if c.created_at else None,
        "updatedAt": c.updated_at.isoformat() if c.updated_at else None,
    }


@app.get("/api/v1/channels")
async def list_channels(
    limit: int = Query(100, ge=1, le=500),
    offset: int = Query(0, ge=0),
    type: str | None = Query(None),
    enabled: bool | None = Query(None),
) -> dict[str, Any]:
    with _dev_session() as s:
        q = s.query(_Channel)
        if type:
            q = q.filter(_Channel.type == type)
        if enabled is not None:
            q = q.filter(_Channel.enabled == enabled)
        total = q.count()
        rows = q.order_by(_Channel.id.asc()).offset(offset).limit(limit).all()
        return {"items": [_serialize_channel(r) for r in rows], "total": total}


@app.post("/api/v1/channels", dependencies=[Depends(_require_internal)])
async def create_channel(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    typ = (body.get("type") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    if not typ:
        raise HTTPException(status_code=400, detail="type is required")
    with _dev_session() as s:
        if s.query(_Channel).filter(_Channel.name == name).first():
            raise HTTPException(status_code=409, detail=f"channel '{name}' already exists")
        c = _Channel(
            name=name[:64],
            display_name=(body.get("displayName") or name)[:128],
            type=typ[:16],
            config_json=json.dumps(body.get("config") or {}, ensure_ascii=False) if body.get("config") else None,
            agents_json=json.dumps(body.get("agents") or [], ensure_ascii=False) if body.get("agents") else None,
            enabled=bool(body.get("enabled", True)),
            note=body.get("note"),
            status="unknown",
        )
        s.add(c)
        s.flush()
        return _serialize_channel(c)


@app.put("/api/v1/channels/{channel_id}", dependencies=[Depends(_require_internal)])
async def update_channel(channel_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        c = s.query(_Channel).filter(_Channel.id == channel_id).first()
        if not c:
            raise HTTPException(status_code=404, detail=f"channel {channel_id} not found")
        if "displayName" in body:
            c.display_name = (body["displayName"] or c.display_name)[:128]
        if "type" in body:
            c.type = (body["type"] or c.type)[:16]
        if "config" in body:
            c.config_json = json.dumps(body["config"], ensure_ascii=False) if body["config"] else None
        if "agents" in body:
            c.agents_json = json.dumps(body["agents"], ensure_ascii=False) if body["agents"] else None
        if "enabled" in body:
            c.enabled = bool(body["enabled"])
        if "note" in body:
            c.note = body["note"]
        s.flush()
        return _serialize_channel(c)


@app.delete("/api/v1/channels/{channel_id}", dependencies=[Depends(_require_internal)])
async def delete_channel(channel_id: int) -> dict[str, Any]:
    with _dev_session() as s:
        c = s.query(_Channel).filter(_Channel.id == channel_id).first()
        if not c:
            raise HTTPException(status_code=404, detail=f"channel {channel_id} not found")
        s.delete(c)
        return {"ok": True, "id": channel_id}


@app.post("/api/v1/channels/{channel_id}/check", dependencies=[Depends(_require_internal)])
async def health_check_channel(channel_id: int) -> dict[str, Any]:
    """轻量级 health check:webhook 试 POST + ping payload;其他类型留空。

    真实环境可接 slack/dingtalk 的 /test endpoint。这里保守只 check webhook。
    """
    import httpx as _httpx
    with _dev_session() as s:
        c = s.query(_Channel).filter(_Channel.id == channel_id).first()
        if not c:
            raise HTTPException(status_code=404, detail=f"channel {channel_id} not found")
        cfg = json.loads(c.config_json) if c.config_json else {}
        old_status = c.status
        new_status = "unknown"
        last_error = None
        if c.type == "webhook" and cfg.get("url"):
            try:
                async with _httpx.AsyncClient(timeout=5.0) as cli:
                    r = await cli.post(cfg["url"], json={"_ping": True, "channel": c.name})
                    new_status = "healthy" if r.status_code < 500 else "unhealthy"
                    if new_status == "unhealthy":
                        last_error = f"HTTP {r.status_code}"
            except Exception as exc:
                new_status = "unhealthy"
                last_error = str(exc)[:512]
        else:
            new_status = "unconfigured"
            last_error = f"{c.type} 无 url 或不支持自动 check"
        c.status = new_status
        c.last_check_at = _utcnow_naive()
        c.last_error = last_error
        s.flush()
        return {
            "id": channel_id,
            "previousStatus": old_status,
            "currentStatus": new_status,
            "lastError": last_error,
            "lastCheckAt": c.last_check_at.isoformat(),
        }


# ── P2-7: Config KV CRUD + key/value 读取 ─────────────────────────
# 列表接口不打码(只看 key + description),secret 在 GET /api/v1/config/kv/{key}
# 详情接口里按需透出。
_MASK = "***"


def _serialize_config_kv(k: _ConfigKV, *, reveal_secret: bool = False) -> dict[str, Any]:
    if k.is_secret and not reveal_secret:
        value_display = _MASK
    else:
        value_display = k.value
    # 解析 typed value 供前端直接用
    typed: Any = k.value
    if k.value_type == "bool":
        typed = k.value.lower() in ("1", "true", "yes")
    elif k.value_type in ("int", "float"):
        try:
            typed = int(k.value) if k.value_type == "int" else float(k.value)
        except ValueError:
            typed = None
    elif k.value_type == "json":
        try:
            typed = json.loads(k.value)
        except json.JSONDecodeError:
            typed = None
    return {
        "id": k.id,
        "key": k.key,
        "value": value_display,
        "valueType": k.value_type,
        "typedValue": typed,
        "isSecret": k.is_secret,
        "description": k.description,
        "category": k.category,
        "updatedBy": k.updated_by,
        "createdAt": k.created_at.isoformat() if k.created_at else None,
        "updatedAt": k.updated_at.isoformat() if k.updated_at else None,
    }


@app.get("/api/v1/config/kv")
async def list_config_kv(
    category: str | None = Query(None),
    keyword: str | None = Query(None),
) -> dict[str, Any]:
    with _dev_session() as s:
        q = s.query(_ConfigKV)
        if category:
            q = q.filter(_ConfigKV.category == category)
        if keyword:
            q = q.filter(_ConfigKV.key.like(f"%{keyword}%"))
        rows = q.order_by(_ConfigKV.category.asc(), _ConfigKV.key.asc()).all()
        return {
            "items": [_serialize_config_kv(r) for r in rows],
            "total": len(rows),
        }


@app.get("/api/v1/config/kv/{key}")
async def get_config_kv(key: str) -> dict[str, Any]:
    """单 key 详情 — secret 配置也透出真实 value(给管理员)。"""
    with _dev_session() as s:
        k = s.query(_ConfigKV).filter(_ConfigKV.key == key).first()
        if not k:
            raise HTTPException(status_code=404, detail=f"config key '{key}' not found")
        return _serialize_config_kv(k, reveal_secret=True)


@app.put("/api/v1/config/kv/{key}", dependencies=[Depends(_require_internal)])
async def upsert_config_kv(key: str, body: dict[str, Any]) -> dict[str, Any]:
    """upsert:存在则更新,不存在则新建。``value`` / ``valueType`` / ``description``
    / ``category`` / ``isSecret`` 都可改。"""
    with _dev_session() as s:
        k = s.query(_ConfigKV).filter(_ConfigKV.key == key).first()
        if not k:
            k = _ConfigKV(key=key[:128], value="")
            s.add(k)
            s.flush()
        if "value" in body:
            k.value = str(body["value"])
        if "valueType" in body:
            k.value_type = (body["valueType"] or "str")[:16]
        if "description" in body:
            k.description = body["description"]
        if "category" in body:
            k.category = (body["category"] or "general")[:64]
        if "isSecret" in body:
            k.is_secret = bool(body["isSecret"])
        k.updated_by = body.get("updatedBy") or "admin"
        s.flush()
        return _serialize_config_kv(k, reveal_secret=True)


@app.delete("/api/v1/config/kv/{key}", dependencies=[Depends(_require_internal)])
async def delete_config_kv(key: str) -> dict[str, Any]:
    with _dev_session() as s:
        k = s.query(_ConfigKV).filter(_ConfigKV.key == key).first()
        if not k:
            raise HTTPException(status_code=404, detail=f"config key '{key}' not found")
        s.delete(k)
        return {"ok": True, "key": key}


# ── P2-8: Eval Harness (run / result CRUD + 自动打分) ─────────────
# 当前实现是「mock grader」 — 不真调 LLM,改用字符串相似度 + 长度阈值打分。
# 真实环境后续接 LangSmith / RAGAS / promptfoo,接口形状保持不变。
def _grade(actual: str, expected: str | None) -> tuple[int, bool]:
    """简单 grader:含 expected 关键字 + 长度阈值 → 0/100 pass/fail。"""
    if not actual:
        return 0, False
    if expected:
        # 关键词包含率,简单 substring 计数
        keys = [k for k in expected.replace("\n", " ").split() if len(k) > 1]
        if keys:
            hits = sum(1 for k in keys if k in actual)
            score = round(hits * 100 / len(keys))
            return score, score >= 60
    # 没有 expected:长度超过 30 字符算 OK(避免空回答蒙混)
    return (100 if len(actual) >= 30 else 50), len(actual) >= 30


def _serialize_eval_run(r: _EvalRun) -> dict[str, Any]:
    metrics = json.loads(r.metrics_json) if r.metrics_json else {}
    # scoredCount 只在「用例带真实 actual」的 run 上有。老数据是旧版 mock 打出来的
    # （网关会给缺 actual 的用例编一句 "mock answer ..."），metrics 里没这个键。
    scored_count = metrics.get("scoredCount")
    mock_scored = scored_count is None
    denominator = scored_count if scored_count is not None else r.dataset_size
    return {
        "id": r.id,
        "name": r.name,
        "targetKind": r.target_kind,
        "targetId": r.target_id,
        "targetName": r.target_name,
        "datasetName": r.dataset_name,
        "datasetSize": r.dataset_size,
        "datasetPassed": r.dataset_passed,
        "score": float(r.score),
        "metrics": metrics,
        "status": r.status,
        "note": r.note,
        "triggeredBy": r.triggered_by,
        "startedAt": r.started_at.isoformat() if r.started_at else None,
        "finishedAt": r.finished_at.isoformat() if r.finished_at else None,
        "createdAt": r.created_at.isoformat() if r.created_at else None,
        "dataSource": r.data_source,
        # 派生指标
        "passRate": (
            round(r.dataset_passed * 100 / denominator, 1) if denominator else None
        ),
        "scoredCount": scored_count,
        "grader": metrics.get("grader"),
        "mockScored": mock_scored,
        "durationMs": (
            int((r.finished_at - r.started_at).total_seconds() * 1000)
            if r.started_at and r.finished_at else None
        ),
    }


def _serialize_eval_result(r: _EvalResult) -> dict[str, Any]:
    return {
        "id": r.id,
        "runId": r.run_id,
        "caseId": r.case_id,
        "question": r.question,
        "expected": r.expected,
        "actual": r.actual,
        "score": float(r.score),
        "passed": r.passed,
        "latencyMs": r.latency_ms,
        "tokensUsed": r.tokens_used,
        "error": r.error,
        "metadata": json.loads(r.metadata_json) if r.metadata_json else {},
        "createdAt": r.created_at.isoformat() if r.created_at else None,
    }


@app.get("/api/v1/eval/runs")
async def list_eval_runs(
    limit: int = Query(50, ge=1, le=500),
    target_kind: str | None = Query(None),
    target_id: int | None = Query(None),
) -> dict[str, Any]:
    with _dev_session() as s:
        q = s.query(_EvalRun)
        if target_kind:
            q = q.filter(_EvalRun.target_kind == target_kind)
        if target_id is not None:
            q = q.filter(_EvalRun.target_id == target_id)
        rows = q.order_by(_EvalRun.id.desc()).limit(limit).all()
        return {"items": [_serialize_eval_run(r) for r in rows], "total": len(rows)}


@app.get("/api/v1/eval/runs/{run_id}")
async def get_eval_run(run_id: int) -> dict[str, Any]:
    with _dev_session() as s:
        r = s.query(_EvalRun).filter(_EvalRun.id == run_id).first()
        if not r:
            raise HTTPException(status_code=404, detail=f"eval run {run_id} not found")
        result_rows = (
            s.query(_EvalResult)
            .filter(_EvalResult.run_id == run_id)
            .order_by(_EvalResult.id.asc())
            .all()
        )
        return {
            **_serialize_eval_run(r),
            "results": [_serialize_eval_result(x) for x in result_rows],
        }


@app.post("/api/v1/eval/runs", dependencies=[Depends(_require_internal)])
async def create_eval_run(body: dict[str, Any]) -> dict[str, Any]:
    """创建 eval run 并按关键词包含率评分。body:

    {
      "name": "销售分析 v3 baseline",
      "targetKind": "agent",
      "targetId": 1,
      "targetName": "销售分析",
      "datasetName": "qa-50",
      "cases": [{"id": "q1", "question": "...", "expected": "...", "actual": "..."}, ...],
      "note": "...",
      "triggeredBy": "console"
    }

    ``actual`` 是被评测 agent 的真实回答 —— 评分器只看它跟 ``expected`` 的
    关键词命中。缺 ``actual`` 的用例记为未评分（不会编造答案），该 run 的
    passRate 分母只含真正评过分的用例。评分类本身是关键词近似，不是 LLM judge。
    """
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="name is required")
    target_kind = (body.get("targetKind") or "agent")[:16]
    target_id = body.get("targetId")
    target_name = body.get("targetName")
    dataset_name = (body.get("datasetName") or "default")[:128]
    cases = body.get("cases") or []
    if not isinstance(cases, list):
        raise HTTPException(status_code=400, detail="cases must be a list")

    # 写入 run + 立即「假装跑完」 + 生成 results
    # 真实环境替换成后台 task + LangSmith callback
    now = _utcnow_naive()
    total_score = 0
    passed = 0
    scored = 0
    scored_latencies: list[int] = []
    result_rows: list[_EvalResult] = []
    for i, c in enumerate(cases):
        case_id = str(c.get("id") or f"case-{i}")[:64]
        question = str(c.get("question") or "")[:2048]
        expected = c.get("expected")
        actual = c.get("actual")
        if actual is None or not str(actual).strip():
            # 没有真实执行器 —— 不给缺失的用例编答案。这条记为未评分,
            # passRate 的分母不含它,免得一个假的 0% 混进真实指标里。
            result_rows.append(_EvalResult(
                case_id=case_id,
                question=question,
                expected=expected,
                actual=None,
                score=0,
                passed=False,
                latency_ms=0,
                tokens_used=0,
                error=c.get("error") or "no actual answer — eval harness 没有真实执行器，用例未评分",
            ))
            continue
        actual = str(actual)
        score, ok = _grade(actual, expected)
        scored += 1
        total_score += score
        if ok:
            passed += 1
        latency_ms = int(c.get("latencyMs") or 0)
        scored_latencies.append(latency_ms)
        result_rows.append(_EvalResult(
            case_id=case_id,
            question=question,
            expected=expected,
            actual=actual[:4096],
            score=score,
            passed=ok,
            latency_ms=latency_ms,
            tokens_used=int(c.get("tokensUsed") or 0),
            error=c.get("error"),
        ))

    avg_score = round(total_score / scored, 1) if scored else 0

    with _dev_session() as s:
        run = _EvalRun(
            name=name[:128],
            target_kind=target_kind,
            target_id=target_id if isinstance(target_id, int) else None,
            target_name=(target_name or "")[:128] or None,
            dataset_name=dataset_name,
            dataset_size=len(cases),
            dataset_passed=passed,
            score=int(avg_score),
            metrics_json=json.dumps({
                "avg_score": avg_score,
                "pass_rate": round(passed * 100 / scored, 1) if scored else None,
                "scoredCount": scored,
                "unscoredCount": len(cases) - scored,
                "grader": "keyword-substring",
                "latency_p50_ms": (
                    sorted(scored_latencies)[len(scored_latencies) // 2]
                    if scored_latencies else None
                ),
            }, ensure_ascii=False),
            status="completed",
            note=body.get("note"),
            triggered_by=(body.get("triggeredBy") or "console")[:64],
            started_at=now,
            finished_at=now,
            data_source="REAL",
        )
        s.add(run)
        s.flush()
        for rr in result_rows:
            rr.run_id = run.id
        s.add_all(result_rows)
        return _serialize_eval_run(run)


@app.delete("/api/v1/eval/runs/{run_id}", dependencies=[Depends(_require_internal)])
async def delete_eval_run(run_id: int) -> dict[str, Any]:
    with _dev_session() as s:
        r = s.query(_EvalRun).filter(_EvalRun.id == run_id).first()
        if not r:
            raise HTTPException(status_code=404, detail=f"eval run {run_id} not found")
        s.delete(r)
        return {"ok": True, "id": run_id}


# ==================== Request Models ====================

class SkillsRequest(BaseModel):
    # 身份三元组是旧 CHATAPI 通道的概念。没有真实值就是 None ——
    # 不填 123/456/789 这种编造数字(它们只是当年 demo 环境的固定值)。
    group_id: int | None = None
    user_id: int | None = None
    enterprise_id: int | None = None
    is_farm: bool = False
    conversation_id: str = ""


# ==================== API Routes ====================


# ── P2-3: audit_log helper + middleware 写 hook ─────────────────────
_WRITE_METHODS = {"POST", "PUT", "DELETE", "PATCH"}
_AUDIT_SKIP_PREFIXES = (
    "/api/v1/internal/",  # 内部健康/上报(自己写自己反而产生噪音)
    "/api/v1/dashboard/",
    "/api/v1/export/",
    "/api/v1/audit",
    "/healthz",
)


def _audit_extract_target(method: str, path: str) -> str:
    """从 method + path 拼出 target 字符串,例: agents/3, skills:42, triggers/1."""
    parts = [p for p in path.split("/") if p]
    # 跳过空段 / 'api' / 'v1'
    filtered = [p for p in parts if p not in {"api", "v1"}]
    if not filtered:
        return path
    if len(filtered) == 1:
        return f"{filtered[0]}"
    # 倒数第 2 段是 collection 名,最后一段是 id
    return f"{filtered[-2]}/{filtered[-1]}"


def _audit_write(
    *,
    request: Request,
    method: str,
    path: str,
    status_code: int,
) -> None:
    """任何写接口落地一行 audit_log。失败也写(便于追踪 4xx/5xx 调用方)。"""
    if method not in _WRITE_METHODS:
        return
    if any(path.startswith(p) for p in _AUDIT_SKIP_PREFIXES):
        return
    try:
        principal = getattr(request.state, "principal", None) or {}
        subject = principal.get("subject") or "anonymous"
        tenant_id = principal.get("tenant_id")
        if isinstance(subject, dict):
            actor = str(subject.get("user_id") or subject.get("sub") or "internal")
        else:
            actor = str(subject) if subject else "anonymous"
        ip = request.client.host if request.client else None
        action = {"POST": "create", "PUT": "update", "PATCH": "update", "DELETE": "delete"}.get(method, "write")
        target = _audit_extract_target(method, path)
        with _dev_session() as s:
            s.add(_AuditLog(
                actor=actor[:64],
                actor_id=None,
                action=action,
                target=target[:128],
                source="api",
                tenant_id=tenant_id,
                ip=ip,
                metadata_json=json.dumps(
                    {"status": status_code, "method": method, "path": path},
                    ensure_ascii=False,
                )[:2048],
            ))
            s.commit()
    except Exception as exc:  # 审计写失败不能影响主业务
        logger.warning("audit_log write failed (ignored): %s", exc)


class _AuditMiddleware(BaseHTTPMiddleware):
    """捕获所有 /api/v1/* 写操作,在响应后写 audit_log。"""

    async def dispatch(self, request: Request, call_next):
        response = await call_next(request)
        try:
            _audit_write(
                request=request,
                method=request.method,
                path=request.url.path,
                status_code=response.status_code,
            )
        except Exception:
            pass  # middleware 永不 raise
        return response


app.add_middleware(_AuditMiddleware)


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


def _skill_binding_counts(session, skill_ids: list[int]) -> dict[int, int]:
    """skill_id → 实际绑定它的 agent 数（来自 skill_bindings 表）。

    skills.usage_count 只是 seed 写死的计数器，真实运行时没人更新它 ——
    拿它当「几个智能体在用」是在显示一个编造的数字。
    """
    if not skill_ids:
        return {}
    rows = (
        session.query(_SkillBinding.skill_id)
        .filter(_SkillBinding.skill_id.in_(skill_ids))
        .all()
    )
    counts: dict[int, int] = {}
    for (skill_id,) in rows:
        counts[skill_id] = counts.get(skill_id, 0) + 1
    return counts


def _serialize_skill(
    s: _Skill,
    *,
    agent_id: str | int | None = None,
    agent_ids: list[str] | None = None,
    binding_count: int | None = None,
) -> dict[str, Any]:
    """Serialize Skill。返回双套字段名：
    - 前端用：id/name/name_cn/description/type/category/icon/bg/color/usage/status
    - Console SkillService.toSkillDto 用：skill_id/type/display_name/description/
      version/author/binding_count/created_at/updated_at
    - agent_id / agent_ids 字段：Console AgentService.filterSkillsForAgent 据此过滤。
      - agent_ids：所有 binding 的 agent_id 列表（共享 skill 多个 agent 同时可见）；
      - agent_id：第一个 binding 的 agent_id（保留旧字段，前向兼容）。

    Console 读 skill_id 优先、id 兜底；type 已在两边同名（用 category 映射）。
    """
    if agent_ids is None:
        agent_ids = [str(agent_id)] if agent_id is not None else []
    else:
        # 永远字符串化
        agent_ids = [str(a) for a in agent_ids if a is not None]
    aid_str = agent_ids[0] if agent_ids else ("" if agent_id is None else str(agent_id))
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
        "usage": binding_count if binding_count is not None else s.usage_count,
        "status": s.status,
        "dataSource": s.data_source,
        # ── Console FipSkillClient 期望（PHASE3-PLAN §3.1）──
        "skill_id": str(s.id),
        "display_name": s.name_cn,
        # skills 表没有 version / author / updated_at 列 —— 没有就是没有,
        # 不填占位串。绑定数来自 skill_bindings 实际行数（usage_count 只是
        # seed 写死的计数器,真实运行时没人更新它）。
        "version": None,
        "author": None,
        "binding_count": binding_count if binding_count is not None else s.usage_count,
        "created_at": _fmt_iso(s.created_at),
        "updated_at": None,
        # ── Console AgentService.filterSkillsForAgent 用 ──
        "agent_id": aid_str,
        # Phase P0-A — 共享 skill 修复：所有 binding 的 agent_id 列表，
        # Console filterSkillsForAgent 据此 contains() 匹配。
        "agent_ids": agent_ids,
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
        "dataSource": a.data_source,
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


def _agent_config_value(raw: object) -> dict[str, Any]:
    """Normalize a stored Agent config without exposing malformed JSON."""
    value: dict[str, Any] = {}
    if isinstance(raw, str) and raw.strip():
        try:
            decoded = json.loads(raw)
            if isinstance(decoded, dict):
                value = decoded
        except json.JSONDecodeError:
            logger.warning("Invalid Agent config JSON; using defaults")
    elif isinstance(raw, dict):
        value = raw
    result = {**_DEFAULT_AGENT_CONFIG, **value}
    try:
        result["temperature"] = max(0.0, min(2.0, float(result["temperature"])))
    except (TypeError, ValueError):
        result["temperature"] = _DEFAULT_AGENT_CONFIG["temperature"]
    result["system_prompt"] = str(result.get("system_prompt") or "").strip()
    result["welcome_message"] = str(result.get("welcome_message") or "").strip()
    result["model_id"] = str(result.get("model_id") or _DEFAULT_AGENT_CONFIG["model_id"]).strip()
    skill_ids = result.get("skill_ids") or []
    result["skill_ids"] = sorted({int(skill_id) for skill_id in skill_ids if str(skill_id).isdigit()})
    knowledge_ids = result.get("knowledge_ids") or []
    result["knowledge_ids"] = sorted({int(resource_id) for resource_id in knowledge_ids if str(resource_id).isdigit()})
    return result


def _get_agent_config(session, agent_id: int, *, create: bool = False) -> _AgentConfig | None:
    row = session.query(_AgentConfig).filter_by(agent_id=agent_id).first()
    if row is None and create:
        default_json = json.dumps(_DEFAULT_AGENT_CONFIG, ensure_ascii=False)
        row = _AgentConfig(
            agent_id=agent_id,
            draft_json=default_json,
            published_json="{}",
            draft_version=1,
            published_version=0,
        )
        session.add(row)
        session.flush()
    return row


def _backfill_legacy_agent_configs() -> None:
    """Give pre-config Agent rows a safe v1 snapshot after schema migration."""
    with _dev_session() as s:
        for agent in s.query(_Agent).all():
            row = _get_agent_config(s, agent.id, create=True)
            if row is None or row.published_version > 0:
                continue
            skill_ids = _agent_skill_ids(s, agent.id)
            if not skill_ids:
                continue
            config = _agent_config_value(row.draft_json)
            config["skill_ids"] = skill_ids
            config["knowledge_ids"] = _agent_resource_ids(s, agent.id)
            config["version"] = 1
            row.published_json = json.dumps(config, ensure_ascii=False)
            row.published_version = 1
            row.published_at = _utcnow_naive()
            logger.info("backfilled legacy Agent id=%s with published v1", agent.id)


def _agent_skill_ids(session, agent_id: int) -> list[int]:
    rows = (
        session.query(_SkillBinding.skill_id)
        .filter_by(agent_id=agent_id)
        .order_by(_SkillBinding.skill_id.asc())
        .all()
    )
    return [int(row[0]) for row in rows]


def _agent_resource_ids(session, agent_id: int, resource_type: str = "kb") -> list[int]:
    rows = (
        session.query(_AgentResourceBinding.resource_id)
        .filter_by(agent_id=agent_id, resource_type=resource_type)
        .order_by(_AgentResourceBinding.resource_id.asc())
        .all()
    )
    return [int(row[0]) for row in rows]


def _agent_config_response(session, agent: _Agent, row: _AgentConfig) -> dict[str, Any]:
    draft = _agent_config_value(row.draft_json)
    draft["skill_ids"] = _agent_skill_ids(session, agent.id)
    draft["knowledge_ids"] = _agent_resource_ids(session, agent.id)
    published = None
    if row.published_version > 0:
        published = _agent_config_value(row.published_json)
        published["version"] = row.published_version
    return {
        "agent": _serialize_agent(agent),
        "draft": draft,
        "published": published,
        "draft_version": row.draft_version,
        "published_version": row.published_version,
        "published_at": _fmt_iso(row.published_at),
    }


def _config_body(body: dict[str, Any], current: dict[str, Any]) -> dict[str, Any]:
    result = dict(current)
    aliases = {
        "systemPrompt": "system_prompt",
        "welcomeMessage": "welcome_message",
        "modelId": "model_id",
        "skillIds": "skill_ids",
        "knowledgeIds": "knowledge_ids",
    }
    for key, value in body.items():
        target = aliases.get(key, key)
        if target in {"system_prompt", "welcome_message", "model_id", "temperature", "skill_ids", "knowledge_ids"}:
            result[target] = value
    return _agent_config_value(result)


def _replace_agent_skills(session, agent_id: int, skill_ids: list[int]) -> None:
    existing = {
        int(row[0])
        for row in session.query(_SkillBinding.skill_id).filter_by(agent_id=agent_id).all()
    }
    requested = set(skill_ids)
    missing = requested - existing
    if missing:
        found = {
            int(row[0])
            for row in session.query(_Skill.id).filter(_Skill.id.in_(missing)).all()
        }
        if found != missing:
            raise HTTPException(status_code=400, detail="one or more skill_ids do not exist")
    for skill_id in existing - requested:
        session.query(_SkillBinding).filter_by(agent_id=agent_id, skill_id=skill_id).delete()
    for skill_id in missing:
        session.add(_SkillBinding(agent_id=agent_id, skill_id=skill_id))


def _replace_agent_resources(
    session, agent_id: int, resource_ids: list[int], resource_type: str = "kb"
) -> None:
    requested = set(resource_ids)
    found = {
        int(row[0])
        for row in session.query(_Resource.id)
        .filter(_Resource.type == resource_type, _Resource.id.in_(requested))
        .all()
    } if requested else set()
    if found != requested:
        raise HTTPException(status_code=400, detail="one or more knowledge_ids do not exist")
    query = session.query(_AgentResourceBinding).filter_by(
        agent_id=agent_id, resource_type=resource_type
    )
    existing = {int(row.resource_id): row for row in query.all()}
    for resource_id, row in existing.items():
        if resource_id not in requested:
            session.delete(row)
    for resource_id in sorted(requested - set(existing)):
        session.add(_AgentResourceBinding(
            agent_id=agent_id, resource_id=resource_id, resource_type=resource_type
        ))


def _serialize_session(row: _SessionRow) -> dict[str, Any]:
    return {
        "id": row.id,
        "title": row.title,
        "time": _fmt_dt(row.last_message_at),
        "agent": row.agent_name,
        "agent_id": row.agent_id,
        "status": row.status,
        "dataSource": row.data_source,
    }


def _serialize_session_detail(row: _SessionRow) -> dict[str, Any]:
    """会话详情：基础字段 + 消息列表。"""
    base = _serialize_session(row)
    base["created_at"] = _fmt_dt(row.created_at)
    base["messages"] = [_serialize_message(m) for m in row.messages]
    return base


def _session_data_source(conv_id: str) -> str:
    """会话的数据来源标记。查不到按 REAL 算 —— 查不到说明不是 seed 演示会话。"""
    try:
        with _dev_session() as s:
            row = s.get(_SessionRow, conv_id)
            if row is not None:
                return row.data_source
    except Exception:
        logger.warning("Failed to read session data_source for %s", conv_id)
    return "REAL"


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
        "dataSource": t.data_source,
    }


def _serialize_notification(n: _Notification) -> dict[str, Any]:
    return {
        "id": n.id,
        "title": n.title,
        "desc": n.description,
        # time_label 是 seed 当天写死的相对时间（"10分钟前"），落库后就是过期文本 ——
        # 空的就回落到真实 created_at（与 artifacts 同一口径）。
        "time": n.time_label or _fmt_dt(n.created_at),
        "read": n.read,
        "icon": n.icon,
        "color": n.color,
        "dataSource": n.data_source,
    }


def _serialize_artifact(a: _Artifact) -> dict[str, Any]:
    return {
        "id": a.id,
        "title": a.title,
        "type": a.type,
        "time": a.time_label or _fmt_dt(a.created_at),
        "icon": a.icon,
        "color": a.color,
        "dataSource": a.data_source,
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


# ── 兼容老通道：若 DB 拿不到数据，回退到 SkillDescriptionService ──
def _fallback_skills(req: SkillsRequest) -> list[dict[str, Any]]:
    # 外部通道要按身份查用户可用技能;身份不全就没法查,直接返回空 ——
    # 不拿编造的身份去换一个编造的技能列表。
    if req.user_id is None or req.group_id is None or req.enterprise_id is None:
        logger.info("Skill fallback skipped: request carries no user/group/enterprise identity")
        return []
    try:
        data = SkillDescriptionService.query_user_skill_descriptions(
            group_id=req.group_id,
            user_id=req.user_id,
            enterprise_id=req.enterprise_id,
            is_farm=req.is_farm,
            conversation_id=req.conversation_id,
        )
        return list(data.values()) if data else []
    except Exception as exc:  # noqa: BLE001
        logger.warning("SkillDescriptionService fallback failed: %s", exc)
        return []


# 注：原 POST /api/v1/skills (list_skills) 已删除，由同路径的 create_skill 替代。
# 前端 SPA 改用 GET /api/v1/skills?group_id=...&user_id=...&enterprise_id=...&is_farm=...（见 list_skills_get）


@app.get("/api/v1/skills")
async def list_skills_get(
    group_id: int | None = Query(None, description="旧 CHATAPI 通道的用户身份；没有就不查外部通道"),
    user_id: int | None = Query(None, description="旧 CHATAPI 通道的用户身份；没有就不查外部通道"),
    enterprise_id: int | None = Query(None, description="旧 CHATAPI 通道的用户身份；没有就不查外部通道"),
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
        # - 显式 ?agent_id=N：只返该 agent 的 skills，每条 agent_id/agent_ids 都填 N
        # - 未传 agent_id：每条 skill 取所有 binding 的 agent_id 填入 agent_ids[]；
        #   多 agent 共享同一 skill 时每个 agent 都能命中。
        skill_ids = [sk.id for sk in rows]
        bindings = (
            s.query(_SkillBinding)
            .filter(_SkillBinding.skill_id.in_(skill_ids))
            .order_by(_SkillBinding.skill_id.asc(), _SkillBinding.id.asc())
            .all()
            if skill_ids else []
        )
        # skill_id → [agent_id, ...]；binding 按 id ASC 排列，命中顺序稳定
        bindings_map: dict[int, list[int]] = {}
        for b in bindings:
            bindings_map.setdefault(b.skill_id, []).append(b.agent_id)
        if agent_id is not None:
            skills = [
                _serialize_skill(sk, agent_id=agent_id,
                                 binding_count=len(bindings_map.get(sk.id, [])))
                for sk in rows
            ]
        else:
            skills = [
                _serialize_skill(sk, agent_ids=[str(a) for a in bindings_map.get(sk.id, [])],
                                 binding_count=len(bindings_map.get(sk.id, [])))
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
        counts = _skill_binding_counts(s, [sk.id])
        return _serialize_skill(sk, binding_count=counts.get(sk.id, 0))


@app.get("/api/v1/skills/{skill_id}/bindings")
async def list_skill_bindings(skill_id: int) -> list[Any]:
    """列出绑定了该 skill 的所有 agent（多对多反向查询）。

    Phase P1-A — shared skill 完整 UI：前端 Skills 页面需要直接渲染
    「共享给 X 个智能体: 销售分析 / 周报生成 / 财报解读」,所以本端点
    返回每个绑定 agent 的完整 serialize 输出,前端无需再调 /api/v1/agents。
    返回按 binding.id ASC 稳定排序(创建顺序),保证 UI 列表可预测。
    """
    with _dev_session() as s:
        if s.query(_Skill).filter_by(id=skill_id).first() is None:
            raise HTTPException(status_code=404, detail=f"skill {skill_id} not found")
        rows = (
            s.query(_Agent)
            .join(_SkillBinding, _SkillBinding.agent_id == _Agent.id)
            .filter(_SkillBinding.skill_id == skill_id, _Agent.status == "active")
            .order_by(_SkillBinding.id.asc())
            .all()
        )
        agents = [_serialize_agent(a) for a in rows]
    logger.info("skill %d: %d agents bound", skill_id, len(agents))
    return agents


@app.get("/api/v1/agents")
async def list_agents(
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


@app.get("/api/v1/agents/{agent_id}/config")
async def get_agent_config(agent_id: int) -> dict[str, Any]:
    """Get draft and published configuration for one Agent."""
    with _dev_session() as s:
        agent = s.query(_Agent).filter_by(id=agent_id).first()
        if agent is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        row = _get_agent_config(s, agent_id, create=True)
        assert row is not None
        return _agent_config_response(s, agent, row)


@app.put("/api/v1/agents/{agent_id}/config", dependencies=[Depends(_require_internal)])
async def update_agent_config(agent_id: int, body: dict[str, Any]) -> dict[str, Any]:
    """Save an Agent draft and synchronize its skill bindings."""
    with _dev_session() as s:
        agent = s.query(_Agent).filter_by(id=agent_id).first()
        if agent is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        row = _get_agent_config(s, agent_id, create=True)
        assert row is not None
        current = _agent_config_value(row.draft_json)
        updated = _config_body(body, current)
        has_skill_ids = "skill_ids" in body or "skillIds" in body
        skill_ids = updated.get("skill_ids") if has_skill_ids else _agent_skill_ids(s, agent_id)
        _replace_agent_skills(s, agent_id, skill_ids)
        updated["skill_ids"] = sorted(set(skill_ids))
        has_knowledge_ids = "knowledge_ids" in body or "knowledgeIds" in body
        knowledge_ids = (
            updated.get("knowledge_ids") if has_knowledge_ids
            else _agent_resource_ids(s, agent_id)
        )
        _replace_agent_resources(s, agent_id, knowledge_ids)
        updated["knowledge_ids"] = sorted(set(knowledge_ids))
        row.draft_json = json.dumps(updated, ensure_ascii=False)
        row.draft_version += 1
        s.flush()
        return _agent_config_response(s, agent, row)


@app.post("/api/v1/agents/{agent_id}/publish", dependencies=[Depends(_require_internal)])
async def publish_agent(agent_id: int) -> dict[str, Any]:
    """Publish the current Agent draft as the runtime configuration."""
    with _dev_session() as s:
        agent = s.query(_Agent).filter_by(id=agent_id).first()
        if agent is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        row = _get_agent_config(s, agent_id, create=True)
        assert row is not None
        config = _agent_config_value(row.draft_json)
        config["skill_ids"] = _agent_skill_ids(s, agent_id)
        config["knowledge_ids"] = _agent_resource_ids(s, agent_id)
        if not config["skill_ids"]:
            raise HTTPException(status_code=400, detail="bind at least one skill before publishing")
        row.published_version += 1
        config["version"] = row.published_version
        row.published_json = json.dumps(config, ensure_ascii=False)
        row.published_at = _utcnow_naive()
        s.flush()
        logger.info("published agent id=%s version=%s", agent_id, row.published_version)
        return _agent_config_response(s, agent, row)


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
        skills = [
            _serialize_skill(sk, agent_id=agent_id, agent_ids=[str(agent_id)],
                             binding_count=_skill_binding_counts(s, [sk.id]).get(sk.id, 0))
            for sk in rows
        ]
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
        "dataSource": r.data_source,
        # ── Console 通用字段（ISO 8601 给 Instant.parse）──
        "name": r.title,
        "created_at": _fmt_iso(r.created_at),
        # resources 表没有 updated_at 列 —— 不拿 created_at 冒充
        "updated_at": None,
    }
    if r.type == "ds":
        # format / version 由 Console 写进 meta（"fmt · ver"），能解析出来就是真值，
        # 解析不出来就是没有 —— 不填占位常量。size_bytes / status 这张表根本没有。
        fmt, ver = _split_ds_meta(r.meta)
        base.update({
            "dataset_id": str(r.id),
            "format": fmt,
            "version": ver,
            "size_bytes": None,
            "status": None,
        })
    elif r.type == "kb":
        # index_config 从 meta 里的 [index]{json} 标记行还原 —— 有标记才是真值,
        # 没标记就是「没配过」,不填默认配置冒充。retrieval 这张表里根本没有来源。
        index_config: dict[str, Any] | None = None
        if r.meta:
            for ln in r.meta.splitlines():
                if ln.startswith("[index]"):
                    try:
                        import json as _json
                        index_config = _json.loads(ln[len("[index]"):])
                    except Exception:
                        index_config = None
                    break
        base.update({
            "knowledge_id": str(r.id),
            # description 就是 meta 里除 [index] 标记行以外的内容(Console 写进去的)
            "description": _kb_meta_description(r.meta),
            "dataset_ids": [],   # 占位：等关联表接入后填
            "index_config": index_config,
            "retrieval": None,
        })
    return base


def _kb_meta_description(meta: str | None) -> str:
    """知识库的描述 = meta 去掉 [index] 标记行后的正文。

    Console 往 resources.meta 写描述,index_config 以 [index]{json} 单独一行附加。
    没有标记行时 meta 整段就是描述。
    """
    if not meta:
        return ""
    lines = [ln for ln in meta.splitlines() if not ln.startswith("[index]")]
    return "\n".join(lines).strip()


def _split_ds_meta(meta: str | None) -> tuple[str | None, str | None]:
    """把 Console 写进 resources.meta 的 "format · version" 拆回来。

    Console 建/改数据集时按这个约定写 meta(见 DatasetService.create/update)。
    拆不出来就返回 (None, None) —— 没有就是没有,不猜。
    """
    if not meta:
        return None, None
    parts = [p.strip() for p in meta.split("·")]
    fmt = parts[0] or None if parts else None
    ver = parts[1] or None if len(parts) > 1 else None
    return fmt, ver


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
        "dataSource": t.data_source,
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
            data_source="REAL",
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
    user_id: str | None = None,
    limit: int = 1000,
    page: int = Query(1, ge=1),
    page_size: int = Query(_PAGE_SIZE_DEFAULT, ge=1, le=_PAGE_SIZE_MAX),
    paginated: bool = Query(False),
) -> list[Any] | dict[str, Any]:
    """会话列表 — DB（unified 自己持久化的）为主，checkpointer 为底。

    DB 里才有 data_source 标记（seed 演示会话 vs 真实会话），所以这里不能只代理
    agent gateway —— 那样库里那批演示会话既显示不出来也没法打标记。
    checkpointer 独有的会话（只在 LangGraph 侧落库的）补在后面。

    user_id 是 checkpointer 侧的用户维度 —— 没有真实 user_id 就不去查它
    （拿 123 这种编造身份去查,查回来的会话归属也是错的）。
    """
    from sqlalchemy import func

    page, page_size = _normalize_pagination(page, page_size)

    merged: dict[str, dict[str, Any]] = {}

    # ── 底：agent gateway checkpointer（带 message_count）──
    data: dict[str, Any] = {}
    if user_id:
        try:
            data = await _agent_get_json(f"/api/sessions?user_id={user_id}&limit={limit}")
        except Exception as exc:
            logger.warning("Agent session list failed: %s", exc)
            data = {}
    for item in (data.get("sessions") or []):
        sid = item.get("session_id")
        if not sid:
            continue
        merged[sid] = {
            "id": sid,
            "title": item.get("title") or "对话",
            "time": "",
            "agent": "SingleAgent",
            "status": "completed",
            "message_count": item.get("message_count", 0),
            "dataSource": "REAL",
        }

    # ── 主：DB 会话（覆盖同名条目，带 dataSource）──
    with _dev_session() as s:
        counts = dict(
            s.query(_Message.session_id, func.count(_Message.id))
            .group_by(_Message.session_id)
            .all()
        )
        rows = (
            s.query(_SessionRow)
            .order_by(_SessionRow.last_message_at.desc())
            .limit(limit)
            .all()
        )
        for row in rows:
            payload = _serialize_session(row)
            payload["message_count"] = int(counts.get(row.id, 0))
            merged[row.id] = payload

    all_sessions = sorted(
        merged.values(),
        key=lambda item: item.get("time") or "",
        reverse=True,
    )
    total = len(all_sessions)
    start = (page - 1) * page_size
    end = start + page_size
    sessions = all_sessions[start:end]
    logger.info(
        "Returning %d/%d sessions (page=%d size=%d, db+checkpointer, paginated=%s)",
        len(sessions), total, page, page_size, paginated,
    )
    return _maybe_paginate(sessions, total, page, page_size, paginated)


@app.get("/api/v1/sessions/{conv_id}")
async def get_session(conv_id: str, user_id: str | None = None) -> dict[str, Any]:
    """Get one session with full message history.

    优先走 agent gateway(LangGraph checkpointer);agent gateway 不可达时回落到
    本库 _SessionRow/_Message —— 生产上 SINGLE_AGENT_URL 指向的 single-agent
    服务没有部署,只代理的话这个端点永远 404,主站的会话历史根本打不开。
    返回 schema 对齐 Console wiremock 期望:{id, title, agent, messages, thread_id}。
    """
    try:
        data = await _agent_get_json(
            f"/api/sessions/detail?session_id={conv_id}" + (f"&user_id={user_id}" if user_id else "")
        )
    except Exception as exc:
        logger.info(
            "Session %s not available via agent gateway (%s); falling back to local DB",
            conv_id, exc,
        )
        data = {}
    if data:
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
            "dataSource": _session_data_source(conv_id),
        }

    with _dev_session() as s:
        row = s.get(_SessionRow, conv_id)
        if row is None:
            raise HTTPException(status_code=404, detail=f"session {conv_id} not found")
        detail = _serialize_session_detail(row)
    detail["thread_id"] = conv_id
    return detail


@app.get("/api/sessions", include_in_schema=False)
async def list_sessions_legacy_alias(
    user_id: str | None = None,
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
    user_id: str | None = None,
) -> dict[str, Any]:
    """`/api/sessions/detail?sessionId=X` legacy alias — Console FipSessionClient.getSessionDetail 调此路径。"""
    return await get_session(conv_id=sessionId, user_id=user_id)


@app.get("/api/sessions/{conv_id}", include_in_schema=False)
async def get_session_legacy_alias(conv_id: str, user_id: str | None = None) -> dict[str, Any]:
    """`/api/sessions/{conv_id}` legacy alias。"""
    return await get_session(conv_id=conv_id, user_id=user_id)


@app.get("/api/v1/sessions/{conv_id}/messages")
async def list_session_messages(
    conv_id: str,
    user_id: str | None = None,
) -> list[dict[str, Any]]:
    """Get message list for one session — proxied to the single agent gateway (LangGraph checkpointer).

    Falls back to the legacy ``_Message`` DB table if the agent gateway is unreachable,
    so historical data from before the rename still loads.
    """
    try:
        data = await _agent_get_json(
            f"/api/sessions/detail?session_id={conv_id}" + (f"&user_id={user_id}" if user_id else "")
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


@app.get("/api/v1/search")
async def search_assets(
    q: str = Query(..., min_length=1, description="搜索关键词"),
    kind: str = Query("all", description="all | agent | skill | resource | task"),
    limit: int = Query(20, ge=1, le=100),
) -> dict[str, Any]:
    """跨资产类型的关键词搜索。

    命中的每一行都带 dataSource —— 演示资产要能被前端认出,不能混进真实结果。
    """
    keyword = q.strip()
    if not keyword:
        raise HTTPException(status_code=400, detail="q is required")
    like = f"%{keyword}%"
    hits: list[dict[str, Any]] = []

    with _dev_session() as s:
        if kind in ("all", "agent"):
            for a in s.query(_Agent).filter(
                _Agent.name.ilike(like) | _Agent.description.ilike(like)
            ).order_by(_Agent.id.asc()).limit(limit).all():
                hits.append({
                    "kind": "agent",
                    "id": str(a.id),
                    "name": a.name,
                    "description": a.description,
                    "dataSource": a.data_source,
                })
        if kind in ("all", "skill"):
            for sk in s.query(_Skill).filter(
                _Skill.name.ilike(like)
                | _Skill.name_cn.ilike(like)
                | _Skill.description.ilike(like)
            ).order_by(_Skill.id.asc()).limit(limit).all():
                hits.append({
                    "kind": "skill",
                    "id": str(sk.id),
                    "name": sk.name_cn or sk.name,
                    "description": sk.description,
                    "dataSource": sk.data_source,
                })
        if kind in ("all", "resource"):
            for r in s.query(_Resource).filter(
                _Resource.title.ilike(like) | _Resource.meta.ilike(like)
            ).order_by(_Resource.id.asc()).limit(limit).all():
                hits.append({
                    "kind": "resource",
                    "id": str(r.id),
                    "name": r.title,
                    "description": r.meta,
                    "resourceType": r.type,
                    "dataSource": r.data_source,
                })
        if kind in ("all", "task"):
            for t in s.query(_Task).filter(
                _Task.name.ilike(like) | _Task.description.ilike(like)
            ).order_by(_Task.id.asc()).limit(limit).all():
                hits.append({
                    "kind": "task",
                    "id": str(t.id),
                    "name": t.name,
                    "description": t.description,
                    "dataSource": t.data_source,
                })

    hits.sort(key=lambda h: (h["kind"], h["id"]))
    total = len(hits)
    return {"query": keyword, "items": hits[:limit], "total": total}


@app.get("/api/v1/tasks/{task_id}")
async def get_task(task_id: int) -> dict[str, Any]:
    """Get task detail by id."""
    with _dev_session() as s:
        t = s.query(_Task).filter_by(id=task_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"task {task_id} not found")
        return _serialize_task(t)


@app.post("/api/v1/tasks", dependencies=[Depends(_require_internal)])
async def create_task(body: dict[str, Any]) -> dict[str, Any]:
    name = (body.get("name") or "").strip()
    if not name:
        raise HTTPException(status_code=400, detail="task name is required")
    with _dev_session() as s:
        t = _Task(
            type=(body.get("type") or "auto").strip()[:16],
            name=name[:128],
            description=(body.get("description") or body.get("desc") or "")[:255],
            schedule=(body.get("schedule") or body.get("time") or "")[:64],
            status=(body.get("status") or "待执行")[:16],
            data_source="REAL",
        )
        s.add(t)
        s.flush()
        s.refresh(t)
        result = _serialize_task(t)
    logger.info("create_task id=%s name=%s", result["id"], name)
    return result


@app.put("/api/v1/tasks/{task_id}", dependencies=[Depends(_require_internal)])
async def update_task(task_id: int, body: dict[str, Any]) -> dict[str, Any]:
    with _dev_session() as s:
        t = s.query(_Task).filter_by(id=task_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"task {task_id} not found")
        if "name" in body and body["name"]:
            t.name = str(body["name"]).strip()[:128]
        for field in ("type", "status", "schedule", "description"):
            if field in body and body[field] is not None:
                value = body[field]
                if field == "description":
                    value = str(value)[:255]
                elif field == "schedule":
                    value = str(value)[:64]
                elif field in ("type", "status"):
                    value = str(value)[:16]
                setattr(t, field, value)
        s.flush()
        s.refresh(t)
        result = _serialize_task(t)
    logger.info("update_task id=%s", task_id)
    return result


@app.delete("/api/v1/tasks/{task_id}", dependencies=[Depends(_require_internal)])
async def delete_task(task_id: int) -> Response:
    with _dev_session() as s:
        t = s.query(_Task).filter_by(id=task_id).first()
        if t is None:
            raise HTTPException(status_code=404, detail=f"task {task_id} not found")
        s.delete(t)
    logger.info("delete_task id=%s", task_id)
    return Response(status_code=204)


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


@app.post("/api/v1/notifications/{notification_id}/read")
async def mark_notification_read(notification_id: int) -> dict[str, Any]:
    """标记单条通知为已读。主站浏览器带 cookie 调用，与列表读端点同级鉴权。"""
    with _dev_session() as s:
        n = s.query(_Notification).filter_by(id=notification_id).first()
        if n is None:
            raise HTTPException(status_code=404, detail=f"notification {notification_id} not found")
        n.read = True
        s.flush()
        s.refresh(n)
        result = _serialize_notification(n)
    logger.info("mark_notification_read id=%s", notification_id)
    return result


@app.post("/api/v1/notifications/read-all")
async def mark_all_notifications_read() -> dict[str, Any]:
    """把全部未读通知标记为已读，返回本次实际更新的条数。"""
    with _dev_session() as s:
        updated = (
            s.query(_Notification)
            .filter(_Notification.read.is_(False))
            .update({_Notification.read: True}, synchronize_session=False)
        )
        s.flush()
    logger.info("mark_all_notifications_read updated=%s", updated)
    return {"updated": updated}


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
            data_source="REAL",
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
            data_source="REAL",
        )
        s.add(sk)
        s.flush()
        s.refresh(sk)
        result = _serialize_skill(sk, binding_count=_skill_binding_counts(s, [sk.id]).get(sk.id, 0))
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
        result = _serialize_skill(sk, binding_count=_skill_binding_counts(s, [sk.id]).get(sk.id, 0))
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
                # 明文 key 不出网关：只回「是否已配置」，避免任何转发方把它带进浏览器。
                "has_api_key": bool(r.api_key),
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
            "has_api_key": bool(m.api_key),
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
        # 空字符串视作"不动该字段"(尤其是 api_key,避免误清空后请求失败)。
        # is_default 是布尔,False 是合法状态,不受此规则影响。
        for field in ("display_name", "base_url", "model_name", "api_key"):
            if field in body and body[field] is not None and body[field] != "":
                setattr(m, field, body[field])
        if "is_default" in body and body["is_default"] is not None:
            setattr(m, "is_default", bool(body["is_default"]))
        s.flush()
        s.refresh(m)
        result = {
            "id": m.id,
            "model_id": m.model_id,
            "display_name": m.display_name,
            "base_url": m.base_url,
            "model_name": m.model_name,
            "has_api_key": bool(m.api_key),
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
        r = _Resource(title=title, meta=body.get("meta", ""), type="ds", data_source="REAL")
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
        r = _Resource(title=title, meta=body.get("meta", ""), type="kb", data_source="REAL")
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
            # meta 里混着 [index]{json} 标记行 —— 改描述时别把它冲掉
            r.meta = _meta_with_index_preserved(r.meta, body["meta"])
        s.flush()
        s.refresh(r)
        result = _serialize_resource(r)
    logger.info("update_knowledge id=%s", kb_id)
    return result


def _meta_with_index_preserved(old_meta: str | None, new_meta: str) -> str:
    """改描述时保留 meta 里原有的 [index]{json} 标记行。

    标记行是 index_config 的唯一存放处(等 ORM 加真列),描述覆盖会把索引配置冲没。
    """
    if not old_meta:
        return new_meta
    index_line = next(
        (ln for ln in old_meta.splitlines() if ln.startswith("[index]")), None
    )
    if index_line is None:
        return new_meta
    if any(ln.startswith("[index]") for ln in (new_meta or "").splitlines()):
        return new_meta
    return f"{new_meta}\n{index_line}" if new_meta.strip() else index_line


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


# ── chat 持久化（P1-4 双 store 同步）───────────────────────────────────
# /api/v1/chat 直接代理到 gateway.chat()，完全不写 _Message 表。
# Console / Cognis / Ops 三端 `/api/v1/sessions/{conv_id}/messages` 走 LangGraph
# checkpointer；fallback 时再读 _Message。
# 如果 _Message 没写，用户在 orcha 里关 tab 再开 Console 看历史就掉消息。
#
# 这里包一层：解析请求体 → 写 user Message → 透传并累加 SSE → 写 assistant Message。


def _apply_published_agent_config(payload: dict[str, Any]) -> dict[str, Any]:
    """Resolve ``agent_id`` into the immutable configuration used by chat."""
    raw_agent_id = payload.get("agent_id") or payload.get("agentId")
    env = payload.get("env")
    if raw_agent_id is None and isinstance(env, dict):
        raw_agent_id = env.get("agent_id") or env.get("agentId")
    if raw_agent_id is None or str(raw_agent_id).strip() == "":
        return payload
    try:
        agent_id = int(raw_agent_id)
    except (TypeError, ValueError) as exc:
        raise HTTPException(status_code=400, detail="agent_id must be an integer") from exc

    with _dev_session() as s:
        agent = s.query(_Agent).filter_by(id=agent_id).first()
        if agent is None:
            raise HTTPException(status_code=404, detail=f"agent {agent_id} not found")
        row = _get_agent_config(s, agent_id, create=True)
        if row is None or row.published_version <= 0:
            raise HTTPException(status_code=409, detail="agent has no published configuration")
        config = _agent_config_value(row.published_json)
        skill_ids = config.get("skill_ids") or []
        skills = (
            s.query(_Skill)
            .filter(_Skill.id.in_(skill_ids), _Skill.status == "active")
            .order_by(_Skill.id.asc())
            .all()
        )
        if not skills:
            raise HTTPException(status_code=409, detail="published agent has no active skills")
        model = s.query(_LlmConfig).filter_by(model_id=config["model_id"]).first()
        model_name = (model.model_name if model is not None else config["model_id"]) or config["model_id"]
        knowledge_ids = config.get("knowledge_ids") or []
        valid_knowledge_ids = {
            int(row[0])
            for row in s.query(_Resource.id)
            .filter(_Resource.type == "kb", _Resource.id.in_(knowledge_ids))
            .all()
        } if knowledge_ids else set()

    resolved = dict(payload)
    resolved_env = dict(env) if isinstance(env, dict) else {}
    resolved_env["agent_id"] = str(agent_id)
    resolved_env["agent_name"] = agent.name
    resolved["agent_id"] = agent_id
    resolved["agent_name"] = agent.name
    resolved["env"] = resolved_env
    current_agent_data = payload.get("agent_data")
    agent_data = dict(current_agent_data) if isinstance(current_agent_data, dict) else {}
    agent_data.update({
        "role_name": agent.name,
        "role_settings": config["system_prompt"],
        "model_type": "1",
        "model_name": model_name,
        "temperature": str(config["temperature"]),
    })
    resolved["agent_data"] = agent_data
    resolved["at_general_skill_info"] = {"name": skills[0].name}
    resolved["general_skills_info"] = [
        {
            "name": skill.name,
            "name_cn": skill.name_cn,
            "owner_type": 1,
            "owner_id": "0",
            "version_type": 2,
        }
        for skill in skills
    ]
    resolved["zsk_knowledge"] = {
        "knowledge_base_ids": [str(resource_id) for resource_id in sorted(valid_knowledge_ids)],
        "knowledge_ids": [],
    }
    return resolved


def _replay_request(request: Request, body: bytes) -> Request:
    """构造一个把缓存 body 喂回 receive() 的 Request，供下游 endpoint 重读。

    FastAPI/Starlette 的 ``Request.body()`` 只能消费一次；这里已经把 body 读了，
    下游 ``gateway.chat`` 还要再读一次，于是重新打包一个 Request。
    """
    sent = False

    async def receive() -> dict[str, Any]:
        nonlocal sent
        if sent:
            return {"type": "http.disconnect"}
        sent = True
        return {"type": "http.request", "body": body, "more_body": False}

    return Request(request.scope, receive=receive)


def _principal_user_id(request: Request) -> int | None:
    """从已认证身份里取用户 id —— 会话归属的真实来源。

    请求体里的 env.user_id 是客户端自述的,可以随便填;真正的身份在 JWT 里
    (auth 中间件放进 request.state.principal)。只有数字型的 subject 能落进
    sessions.user_id(int 外键),拿不到就返回 None,让会话以"未归属"落库。
    """
    principal = getattr(request.state, "principal", None) or {}
    subject = principal.get("subject")
    if subject is None:
        return None
    try:
        return int(str(subject).strip())
    except (TypeError, ValueError):
        return None


def _extract_chat_meta(
    payload: dict[str, Any],
) -> tuple[str | None, int | None, int | None, str | None, str]:
    """从爱思-input-demo / PartnerChatRequest 形态里取出持久化用的元数据。

    返回 (conversation_id, user_id, agent_id, agent_name, last_user_text)。
    缺字段时落兜底 — 任何一项拿不到都跳过持久化（避免静默写脏数据）。
    """
    if not isinstance(payload, dict):
        return None, None, None, None, ""

    conv_id = payload.get("conversation_id") or payload.get("conversationId")
    env = payload.get("env") or {}
    user_id_raw = env.get("user_id") if isinstance(env, dict) else None
    agent_name = (
        env.get("agent_name") if isinstance(env, dict) else None
    ) or payload.get("agent_name") or ""
    agent_id_raw = payload.get("agent_id") or payload.get("agentId")
    if agent_id_raw is None and isinstance(env, dict):
        agent_id_raw = env.get("agent_id") or env.get("agentId")

    last_text = ""
    chats = payload.get("user_chats") or []
    if isinstance(chats, list) and chats:
        last = chats[-1]
        if isinstance(last, dict):
            content = last.get("content")
            if content is not None:
                last_text = str(content)

    try:
        user_id = int(user_id_raw) if user_id_raw is not None and str(user_id_raw).strip() else None
    except (TypeError, ValueError):
        user_id = None

    try:
        agent_id = int(agent_id_raw) if agent_id_raw is not None and str(agent_id_raw).strip() else None
    except (TypeError, ValueError):
        agent_id = None

    conv_id_str = str(conv_id).strip() if conv_id is not None else ""
    return (conv_id_str or None, user_id, agent_id, agent_name, last_text)


def _persist_user_turn(
    conversation_id: str,
    user_id: int | None,
    agent_id: int | None,
    agent_name: str,
    user_text: str,
) -> None:
    """Upsert Session 行 + 写一条 user Message。失败只 log，不抛 — 不能因为审计写
    失败就把主链路 chat 拖死。
    """
    if not conversation_id:
        return
    # FK 容错：Session.user_id -> users.id，dev/test 里 user 行可能不存在。
    # 引用不到时降级到 NULL，避免整次 chat 失败。
    if user_id is not None:
        try:
            with _dev_session() as s:
                if s.get(_User, user_id) is None:
                    user_id = None
        except Exception:
            user_id = None
    if agent_id is not None:
        try:
            with _dev_session() as s:
                if s.get(_Agent, agent_id) is None:
                    agent_id = None
        except Exception:
            agent_id = None
    try:
        with _dev_session() as s:
            row = s.get(_SessionRow, conversation_id)
            if row is None:
                row = _SessionRow(
                    id=conversation_id,
                    title=(user_text[:60].strip() or "新会话"),
                    agent_name=(agent_name or ""),
                    status="active",
                    user_id=user_id,
                    agent_id=agent_id,
                    data_source="REAL",
                )
                s.add(row)
                s.flush()
            else:
                row.last_message_at = _utcnow()
                if user_text and (not row.title or row.title == "新会话"):
                    row.title = user_text[:60].strip()
                if agent_id is not None:
                    row.agent_id = agent_id
            s.add(
                _Message(
                    session_id=conversation_id,
                    role="user",
                    content=user_text or "",
                    content_type="text",
                )
            )
    except Exception:
        logger.exception(
            "Failed to persist user message for conv_id=%s (continuing without raising)",
            conversation_id,
        )


def _persist_assistant_message(
    conversation_id: str,
    content: str,
    *,
    content_type: str = "text",
) -> None:
    """Stream 结束（event=done/error/连接断）时把累积的 assistant 内容落 _Message。"""
    if not conversation_id or not content:
        return
    try:
        with _dev_session() as s:
            row = s.get(_SessionRow, conversation_id)
            if row is None:
                row = _SessionRow(
                    id=conversation_id,
                    title="(streamed)",
                    agent_name="",
                    status="active",
                    data_source="REAL",
                )
                s.add(row)
                s.flush()
            else:
                row.last_message_at = _utcnow()
            s.add(
                _Message(
                    session_id=conversation_id,
                    role="assistant",
                    content=content,
                    content_type=content_type,
                )
            )
    except Exception:
        logger.exception(
            "Failed to persist assistant message for conv_id=%s", conversation_id,
        )


def _utcnow():
    """与 db.models._utcnow 对齐 — 避免循环 import。"""
    from datetime import datetime, timezone

    return datetime.now(timezone.utc)


@app.post("/api/v1/chat")
async def chat(request: Request) -> StreamingResponse:
    """Accept raw JSON (爱思-input-demo schema shape); route inside gateway.chat.

    P1-4: 在代理之前写 user Message，在流结束 (event=done/error) 时写 assistant Message。
    持久化失败只 log，不影响主链路。
    """
    body = await request.body()
    try:
        payload = json.loads(body) if body else {}
    except json.JSONDecodeError:
        payload = {}

    if isinstance(payload, dict):
        payload = _apply_published_agent_config(payload)
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")

    conv_id, user_id, agent_id, agent_name, user_text = _extract_chat_meta(
        payload if isinstance(payload, dict) else {}
    )
    if user_id is None:
        user_id = _principal_user_id(request)
    if conv_id:
        _persist_user_turn(conv_id, user_id, agent_id, agent_name or "", user_text)

    upstream = await gateway.chat(_replay_request(request, body))

    if not conv_id or upstream.status_code >= 400:
        return upstream

    buf: list[str] = []

    async def wrapped_body() -> AsyncIterator[bytes]:
        pending_text: list[str] = []
        try:
            async for chunk in upstream.body_iterator:
                yield chunk
                pending_text.append(chunk.decode("utf-8", errors="replace"))
        finally:
            # 注意：不要 ``await upstream.aclose()`` —— 这里是 Starlette StreamingResponse，
            # 没有 aclose()。底层 httpx 响应关闭由 gateway._proxy_post 自己的 body_iterator
            # finally 负责（unified_gateway.py:317-322）。
            raw = "".join(pending_text)
            assembled = _extract_assistant_text(raw)
            if assembled:
                _persist_assistant_message(conv_id, assembled)
            token_total = _extract_token_total(raw)
            is_mock = _is_mock_token_frame(raw)
            if token_total or is_mock:
                _record_token_usage(
                    conv_id,
                    user_id,
                    agent_name,
                    token_total,
                    tenant=_principal_tenant(request),
                    is_mock=is_mock,
                )

    return StreamingResponse(
        wrapped_body(),
        status_code=upstream.status_code,
        headers=upstream.headers or {},
    )


_SSE_DATA_PREFIX = "data: "
# dev mock 旁路在 end 帧里报 token 计数的 key —— 它是**字符数**，不是 token。
# 认它是为了把这行标成 mock（照收照留痕、阶段 1 不进账），不是把这行当 token。
_MOCK_TOKEN_KEY = "mock_chat_chars"
_SSE_DONE_EVENTS = frozenset({"done", "stop", "complete", "finished"})
_SSE_TEXT_EVENTS = frozenset({"text", "message", "delta"})
# 正文帧：direct_llm 的 generating（分片正文）/ caption（字幕）/ text
_SSE_BODY_TYPES = frozenset({"generating", "caption", "text"})
# 过程帧：占位提示与检索提示，不进回答正文
_SSE_STATUS_TYPES = frozenset({"status", "caption_search"})


def _extract_assistant_text(raw_sse: str) -> str:
    """从 SSE 流里把 assistant 的正文拼回完整字符串。

    上游实际会发三种编码，都得认：
      - data: {"event": "text", "payload": "..."}          (gateway 自家格式)
      - {"type": "generating", "content": "..."}            (direct_llm 裸 JSON 帧，
                                                             没有 "data: " 前缀)
      - data: {"choices": [{"delta": {"content": "..."}}]}  (OpenAI 风格)

    之前只认 "data: " 前缀，direct_llm 的裸 JSON 帧一条都读不出来 ——
    于是网关自己写的 assistant 消息永远是空的，落库只剩用户那句话。
    """
    parts: list[str] = []
    for line in raw_sse.splitlines():
        line = line.strip()
        if not line:
            continue
        if line.startswith(_SSE_DATA_PREFIX):
            line = line[len(_SSE_DATA_PREFIX):].strip()
        if not line or line == "[DONE]":
            continue
        try:
            obj = json.loads(line)
        except json.JSONDecodeError:
            continue
        if not isinstance(obj, dict):
            continue
        # 状态帧（"正在思考/处理中"）与检索提示帧是过程信息，不是回答正文
        if obj.get("type") in _SSE_STATUS_TYPES:
            continue
        ev = obj.get("event")
        if ev in _SSE_TEXT_EVENTS and isinstance(obj.get("payload"), str):
            parts.append(obj["payload"])
            continue
        if ev in _SSE_DONE_EVENTS:
            continue
        if obj.get("type") in _SSE_BODY_TYPES and isinstance(obj.get("content"), str):
            parts.append(obj["content"])
            continue
        for choice in obj.get("choices") or []:
            delta = choice.get("delta") or {}
            content = delta.get("content")
            if isinstance(content, str):
                parts.append(content)
    return "".join(parts)


def _extract_token_total(raw_sse: str) -> dict[str, int]:
    """从 SSE 流里取 end 帧的 token 计数 —— {模型名: 总 token 数}。

    direct_llm 的 token 计数帧是 ``{"<模型名>": <总token数>}``（没有 type 字段），
    chat() 把它们累加进 end 帧的 ``token_total``。这是唯一能拿到用量的地方。

    ``"null"`` / ``"None"`` 这类 key 是模型名缺失时 ``json.dumps({None: n})`` 的产物，
    不是模型 —— 收进来只会让库里多一行叫 "null" 的 provider，直接丢掉。

    ``mock_chat_chars`` 是 dev mock 旁路报的**字符数，单位不是 token**：
    mock 回复根本没调 provider。把它当 token 收进来，库里的 token 总量就掺了
    字符数，后面按 token 计价时这部分是纯亏的。所以这里直接丢掉，
    并用 :func:`_is_mock_token_frame` 把这是 mock 帧这件事标出来。
    """
    for line in raw_sse.splitlines():
        line = line.strip()
        if not line:
            continue
        if line.startswith(_SSE_DATA_PREFIX):
            line = line[len(_SSE_DATA_PREFIX):].strip()
        if not line:
            continue
        try:
            obj = json.loads(line)
        except json.JSONDecodeError:
            continue
        if not isinstance(obj, dict) or obj.get("type") != "end":
            continue
        total = obj.get("token_total")
        if isinstance(total, dict):
            return {
                str(k): int(v)
                for k, v in total.items()
                if isinstance(v, (int, float)) and v > 0
                and str(k).strip().lower() not in ("", "null", "none", "unknown")
                and str(k).strip().lower() != _MOCK_TOKEN_KEY
            }
    return {}


def _is_mock_token_frame(raw_sse: str) -> bool:
    """这一帧是不是 mock 旁路报出来的。

    mock 旁路（``workflow/direct_llm/direct_llm.py``）跳过 provider，压根没有
    token 计数 —— 现在的 end 帧是 ``token_total: {}`` 加一个 ``mock_chars``。
    旧版帧把字符数塞在 ``token_total.mock_chat_chars`` 里，两个都认。

    **这一行仍然要落库** —— mock 照收照留痕，阶段 1 算 credit 时按 ``is_mock``
    排除、不进账；「mock 不进账」不等于「mock 不留痕」。真把 mock 流量抹掉，
    就再也说不清线上有多少消耗是假的。
    """
    for line in raw_sse.splitlines():
        line = line.strip()
        if not line:
            continue
        if line.startswith(_SSE_DATA_PREFIX):
            line = line[len(_SSE_DATA_PREFIX):].strip()
        if not line:
            continue
        try:
            obj = json.loads(line)
        except json.JSONDecodeError:
            continue
        if not isinstance(obj, dict) or obj.get("type") != "end":
            continue
        if obj.get("mock_chars") is not None:
            return True
        total = obj.get("token_total")
        if isinstance(total, dict):
            return any(str(k).strip().lower() == _MOCK_TOKEN_KEY for k in total)
    return False


def _record_token_usage(
    conv_id: str,
    user_id: int | None,
    agent_name: str,
    token_total: dict[str, int],
    tenant: dict[str, Any] | None = None,
    is_mock: bool = False,
) -> None:
    """把一次聊天的 token 用量写进 token_usage 表。

    实际落库在 :mod:`gateway.usage_recorder` —— BizGen 委托的那三个生成端点
    也要往同一张表写，两边共用一个入口才不会写出两套口径。

    direct_llm 的 token 计数帧只带总量，prompt/completion 拆分拿不到 ——
    拆分列留 NULL，Console 的 Token 页据此显示「未接入」，不显示 0。
    """
    from gateway.usage_recorder import record_token_usage

    record_token_usage(
        conv_id,
        user_id,
        agent_name,
        token_total,
        tenant=tenant,
        is_mock=is_mock,
    )


app.add_middleware(RequestIdMiddleware)
app.add_middleware(MetricsMiddleware)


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
