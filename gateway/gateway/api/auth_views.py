"""
Gateway Unified Auth API Routes
"""
import logging
from typing import Any, Dict, Optional
import httpx
from fastapi import APIRouter, HTTPException, Header, Request
from pydantic import BaseModel

from gateway.settings import settings

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/auth", tags=["auth"])
api_auth_router = APIRouter(prefix="/api/auth", tags=["auth"])


class LoginRequest(BaseModel):
    email: str
    password: str
    tenant_id: str = "1"


class LoginResponse(BaseModel):
    token: str
    user: dict


class UserInfoResponse(BaseModel):
    user: dict


class AccountLoginRequest(BaseModel):
    username: str
    password: str


class PhoneCodeRequest(BaseModel):
    phone: str
    purpose: str = "login"


class PhoneRegisterRequest(BaseModel):
    phone: str
    code: str
    password: str


class PhoneLoginRequest(BaseModel):
    phone: str
    code: str


class TokenRefreshRequest(BaseModel):
    refresh: str


def _infra_base_url() -> str:
    return settings.infra_base_url.rstrip("/")


def _account_base_url() -> str:
    return settings.account_api_url.rstrip("/")


async def _forward_account(
    method: str,
    path: str,
    *,
    body: Optional[Dict[str, Any]] = None,
    authorization: str = "",
) -> Dict[str, Any]:
    url = f"{_account_base_url()}{path}"
    headers = {"Authorization": authorization} if authorization else None
    async with httpx.AsyncClient(timeout=30.0) as client:
        try:
            resp = await client.request(method=method, url=url, json=body, headers=headers)
        except httpx.RequestError as e:
            logger.error("Account service unavailable: %s", e)
            raise HTTPException(status_code=503, detail="Account service unavailable")
    payload = resp.json() if resp.content else {}
    if resp.status_code >= 400:
        detail = payload.get("detail", "Account API error") if isinstance(payload, dict) else "Account API error"
        raise HTTPException(status_code=resp.status_code, detail=detail)
    if not isinstance(payload, dict):
        return {"ok": True}
    return payload


async def _login_impl(body: LoginRequest) -> LoginResponse:
    async with httpx.AsyncClient(timeout=30.0) as client:
        try:
            response = await client.post(
                f"{_infra_base_url()}/api/infra/auth/login",
                json={
                    "email": body.email,
                    "password": body.password,
                    "tenant_id": body.tenant_id,
                },
            )
            if response.status_code != 200:
                error_detail = response.json().get("detail", "Login failed")
                raise HTTPException(status_code=response.status_code, detail=error_detail)
            data = response.json()
            return LoginResponse(
                token=data["token"],
                user=data["user"],
            )
        except httpx.RequestError as e:
            logger.error(f"Infrastructure service unavailable: {e}")
            raise HTTPException(status_code=503, detail="Authentication service unavailable")


async def _logout_impl(authorization: str = "") -> dict:
    async with httpx.AsyncClient(timeout=10.0) as client:
        try:
            await client.post(
                f"{_infra_base_url()}/api/infra/auth/logout",
                headers={"Authorization": authorization} if authorization else {},
            )
        except httpx.RequestError:
            pass  # Best effort
    return {"success": True}


async def _userinfo_impl(authorization: str = "") -> dict:
    if not authorization:
        raise HTTPException(status_code=401, detail="Missing authorization header")

    async with httpx.AsyncClient(timeout=10.0) as client:
        try:
            response = await client.get(
                f"{_infra_base_url()}/api/infra/auth/userinfo",
                headers={"Authorization": authorization},
            )
            if response.status_code != 200:
                raise HTTPException(status_code=response.status_code, detail="Failed to get user info")
            return response.json()
        except httpx.RequestError as e:
            logger.error(f"Infrastructure service unavailable: {e}")
            raise HTTPException(status_code=503, detail="Authentication service unavailable")


@router.post("/login", response_model=LoginResponse)
async def login(body: LoginRequest):
    """Unified login endpoint - proxies to infrastructure service"""
    return await _login_impl(body)


@api_auth_router.post("/send-code/")
async def api_auth_send_code(body: PhoneCodeRequest):
    return await _forward_account("POST", "/api/auth/send-code/", body=body.model_dump())


@api_auth_router.post("/register/phone/")
async def api_auth_register_phone(body: PhoneRegisterRequest):
    return await _forward_account("POST", "/api/auth/register/phone/", body=body.model_dump())


@api_auth_router.post("/login/phone/")
async def api_auth_login_phone(body: PhoneLoginRequest):
    return await _forward_account("POST", "/api/auth/login/phone/", body=body.model_dump())


@api_auth_router.post("/login/")
async def api_auth_login(body: AccountLoginRequest):
    """INTERFACES.md contract route."""
    return await _forward_account("POST", "/api/auth/login/", body=body.model_dump())


@router.post("/logout")
async def logout(authorization: str = Header(default="")):
    """Unified logout endpoint"""
    return await _logout_impl(authorization)


@api_auth_router.post("/logout/")
async def api_auth_logout(authorization: str = Header(default="")):
    return await _forward_account("POST", "/api/auth/logout/", authorization=authorization)


@router.get("/userinfo", response_model=UserInfoResponse)
async def userinfo(authorization: str = Header(default="")):
    """Get current user info"""
    return await _userinfo_impl(authorization)


@api_auth_router.get("/me/")
async def api_auth_me(authorization: str = Header(default="")):
    return await _forward_account("GET", "/api/auth/me/", authorization=authorization)


@api_auth_router.post("/token/refresh/")
async def api_auth_token_refresh(body: TokenRefreshRequest):
    return await _forward_account("POST", "/api/auth/token/refresh/", body=body.model_dump())
