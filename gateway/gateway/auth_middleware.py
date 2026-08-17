from __future__ import annotations

import httpx
from fastapi import Request
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse

from gateway.settings import settings
from gateway.logging_config import get_logger

logger = get_logger(__name__)


class JWTAuthMiddleware(BaseHTTPMiddleware):
    """
    JWT 认证中间件

    验证 Authorization header 中的 JWT token，
    并校验 product_scopes 是否包含当前产品。
    """

    # 需要认证的路径前缀
    PROTECTED_PREFIXES = ["/api/v1/"]
    # 公开路径（无需认证）- 精确匹配
    PUBLIC_PATHS = ["/health", "/docs", "/redoc", "/openapi.json"]
    # 公开前缀（无需认证）
    PUBLIC_PREFIXES = ["/api/v1/platform/auth/", "/auth/", "/api/auth/"]

    def __init__(self, app, account_api_url: str = "https://account.fipai.cn"):
        super().__init__(app)
        self.account_api_url = account_api_url.rstrip("/")
        self.verify_url = f"{self.account_api_url}/api/auth/me/"

    async def dispatch(self, request: Request, call_next):
        path = request.url.path
        logger.debug(f"JWT Auth: path={path}")

        if not settings.jwt_auth_middleware_enabled:
            return await call_next(request)

        cookie_token = (request.cookies.get("fip_access_token") or "").strip()
        injected_from_cookie = False
        if cookie_token:
            # Starlette caches `request.headers` after first access; check raw headers
            # and inject Authorization into scope before any downstream reads it.
            raw_headers = list(request.scope.get("headers") or [])
            has_auth = any(k.lower() == b"authorization" for k, _ in raw_headers)
            if not has_auth:
                raw_headers.append((b"authorization", f"Bearer {cookie_token}".encode("utf-8")))
                request.scope["headers"] = raw_headers
                injected_from_cookie = True

        # infra 认证启用时，认证由下游 verify_request_identity 统一处理，避免双重远程验签
        if settings.infra_auth_enabled:
            return await call_next(request)

        # 公开路径直接放行（精确匹配根路径，或者前缀匹配）
        if (
            path == "/"
            or any(path.startswith(p) for p in self.PUBLIC_PATHS)
            or any(path.startswith(p) for p in self.PUBLIC_PREFIXES)
        ):
            logger.debug(f"JWT Auth: public path, allowing")
            return await call_next(request)

        # 需要认证的路径
        if any(path.startswith(p) for p in self.PROTECTED_PREFIXES):
            auth_header = request.headers.get("authorization")
            if auth_header:
                request.state.auth_from = "cookie" if injected_from_cookie else "header"
            else:
                # 向后兼容：无 bearer 时不在中间件提前拦截，交由下游路由自行判定
                return await call_next(request)

            # 提取 Bearer token
            parts = auth_header.split()
            if len(parts) != 2 or parts[0].lower() != "bearer":
                return JSONResponse(
                    status_code=401,
                    content={"detail": "Invalid authorization header format"}
                )

            token = parts[1]

            # 验证 JWT 并获取用户信息
            identity = await self._verify_token(token)
            if not identity:
                return JSONResponse(
                    status_code=401,
                    content={"detail": "Invalid or expired token"}
                )

            # 校验产品权限
            product_scopes = identity.get("product_scopes", [])
            if "agenticorcha" not in product_scopes:
                logger.warning(
                    f"Access denied: 'agenticorcha' not in scopes {product_scopes}",
                    extra={"user_id": identity.get("user_id")}
                )
                return JSONResponse(
                    status_code=403,
                    content={"detail": "Product 'agenticorcha' not in your subscription scopes"}
                )

            # 将身份信息注入 request.state
            request.state.user_id = identity.get("user_id")
            request.state.tenant_id = identity.get("tenant_id")
            request.state.roles = identity.get("roles", [])
            request.state.product_scopes = product_scopes

        return await call_next(request)

    async def _verify_token(self, token: str) -> dict | None:
        """
        调用 account.fipai.cn/api/auth/me/ 验证 token 并获取用户信息
        """
        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                resp = await client.get(
                    self.verify_url,
                    headers={"Authorization": f"Bearer {token}"}
                )

                if resp.status_code == 401:
                    return None

                if resp.status_code != 200:
                    logger.error(f"Auth verify failed: status={resp.status_code}")
                    return None

                return resp.json()

        except httpx.TimeoutException:
            logger.error("Auth verify timeout")
            return None
        except httpx.RequestError as exc:
            logger.error(f"Auth verify request error: {exc}")
            return None
