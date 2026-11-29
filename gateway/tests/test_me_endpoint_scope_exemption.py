"""读自己身份不该被产品权限卡住。

背景:`docs/architecture-product.md` 早就写了「/api/v1/me 放行
(即使 product_scopes 不匹配,也允许已登录用户读自己身份)」,
但实现里漏了这条豁免 —— 生产实测:一个只有 decisionops 权限的账号
打 /api/v1/me 直接 403「No access to AgenticOrcha」,
顶栏连自己的名字都读不到。

豁免只给「读自己身份」这一个端点,业务端点照旧要求 product_scopes。
"""

import asyncio
import os
import sys
from unittest import mock

sys.path.insert(0, ".")

import httpx

# 导入前必须先声明 AUTH_REQUIRED —— 模块导入期就会做这个检查。
os.environ.setdefault("AUTH_REQUIRED", "false")

import unified_main as um


PAYLOAD = {
    "token_type": "access",
    "principal_type": "user",
    "service_name": None,
    "user_id": "23",
    "tenant_id": "1",
    "roles": ["member"],
    "platform_roles": [],
    "product_scopes": ["decisionops"],
    "name": "probe",
    "email": "probe@example.com",
}


async def _fake_verify(token: str):
    return dict(PAYLOAD)


def _get(path: str):
    async def run():
        transport = httpx.ASGITransport(app=um.app)
        async with httpx.AsyncClient(transport=transport, base_url="http://testserver") as client:
            return await client.get(
                path,
                headers={"Authorization": "Bearer test-token", "X-Tenant-Id": "1"},
            )

    env = {"AUTH_REQUIRED": "true"}
    with mock.patch.dict(os.environ, env, clear=False):
        with mock.patch.object(um, "_verify_jwt_token", new=_fake_verify):
            return asyncio.run(run())


def test_me_endpoint_survives_a_token_without_agenticorcha_scope():
    response = _get("/api/v1/me")
    assert response.status_code == 200, response.text
    body = response.json()
    # 身份读得到,scope 也如实报出来 —— 前端靠它显示「你没有这个产品」。
    assert body["product_scopes"] == ["decisionops"]
    assert body["id"] == "23"
    assert body["auth_mode"] == "jwt"


def test_business_endpoint_still_requires_the_product_scope():
    response = _get("/api/v1/tasks")
    assert response.status_code == 403, response.text
    assert "No access to AgenticOrcha" in response.text
