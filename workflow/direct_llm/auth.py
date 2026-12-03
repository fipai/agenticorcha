"""direct_llm 的内部令牌鉴权。

``/fast_direct_llm`` 直连模型 API，没有租户 / 用户概念 —— 它的调用方都是服务端：

- unified gateway（:9998）代理转发；
- Console 的 Java 客户端（``DirectLlmChatClient``）。

以前这个端点谁都能打：不需要任何凭据就能让平台替他调大模型，
token 花费记在谁的账上没人管，公网直连 7998 更是完全裸奔。

口径与统一网关一致（``gateway/unified_main.py``）：

- ``AUTH_REQUIRED=true`` ⇒ 强制 ``X-Internal-Token``，
  比对 ``AGENTICORCHA_FIP_API_TOKEN``（与 Console / unified 共用同一把共享密钥）；
- 令牌没配置 ⇒ 503（fail-closed，不放行）；
- 令牌不匹配 ⇒ 401；
- ``AUTH_REQUIRED=false`` ⇒ 开发口径，不拦（启动自检会打醒目日志）。

这个模块**没有导入副作用** —— ``main.py`` 在模块导入期就会建 DB 引擎，
测试没法直接 import 它，所以鉴权逻辑单独放在这里。
"""

from __future__ import annotations

import os
import secrets

from fastapi import HTTPException, Request

from shared.runtime_env import auth_required

#: 内部令牌头 —— 与 unified gateway / Console 完全同名。
INTERNAL_TOKEN_HEADER = "X-Internal-Token"

#: 共享密钥的环境变量名 —— 与 Console 侧 agenticorcha.fip.api-token 同一个值。
INTERNAL_TOKEN_ENV = "AGENTICORCHA_FIP_API_TOKEN"


def internal_token() -> str:
    """当前配置的内部令牌（未配置时是空串）。"""
    return (os.getenv(INTERNAL_TOKEN_ENV) or "").strip()


def require_internal_token(request: Request) -> None:
    """校验 ``X-Internal-Token``；不通过就抛 HTTPException。

    用 ``secrets.compare_digest`` 做常量时间比较 —— 逐字符比较会泄露前缀长度。
    """
    expected = internal_token()
    if not expected:
        raise HTTPException(
            status_code=503,
            detail=f"{INTERNAL_TOKEN_ENV} not configured on direct_llm",
        )
    provided = request.headers.get(INTERNAL_TOKEN_HEADER, "")
    if not provided or not secrets.compare_digest(provided, expected):
        raise HTTPException(
            status_code=401,
            detail="missing or invalid X-Internal-Token",
            headers={"WWW-Authenticate": "Internal"},
        )


def enforce_auth(request: Request) -> None:
    """FastAPI 依赖：按 AUTH_REQUIRED 决定要不要内部令牌。

    ``AUTH_REQUIRED`` 缺失 / 非法时返回 503 而不是放行 ——
    跟 unified gateway 的中间件同一个口径：鉴权配置非法 ≠ 匿名放行。
    """
    try:
        required = auth_required()
    except RuntimeError as exc:
        raise HTTPException(
            status_code=503,
            detail=f"鉴权配置非法，服务拒绝以匿名身份放行请求: {exc}",
        ) from exc
    if not required:
        return
    require_internal_token(request)
