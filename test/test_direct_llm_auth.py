"""direct_llm 内部令牌鉴权 + 运行环境判定的测试（不依赖网络、不连数据库）。

被测缺陷：``/fast_direct_llm`` 以前谁都能打 —— 没有令牌、没有租户判断，
公网直连 7998 就能让平台替他调大模型，token 花费记在谁的账上没人管。

同时覆盖另一个连着的坑：运行环境判定只认 ``argv[1]``，而生产启动命令是
``python -m uvicorn workflow.direct_llm.main:app``（argv[1] == '-m'）
⇒ 永远回落 dev ⇒ 生产那份 .env 一直没生效。

覆盖：
1. AUTH_REQUIRED=true + 令牌缺失 / 错误 ⇒ 401
2. AUTH_REQUIRED=true + 令牌正确 ⇒ 放行
3. 服务端没配令牌 ⇒ 503（fail-closed，不放行）
4. AUTH_REQUIRED=false ⇒ 开发口径放行
5. AUTH_REQUIRED 未声明 / 非法 ⇒ 503（不按匿名处理）
6. 启动自检：prod 口径下 AUTH_REQUIRED=false ⇒ 拒绝启动
7. 启动自检：prod 口径下令牌是仓库公开过的弱口令 ⇒ 拒绝启动
8. 运行环境判定：环境变量优先于命令行参数
9. dotenv 语义：OS 环境变量优先于 env 文件（不再被文件覆盖）
"""

from __future__ import annotations

import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, ".")

from fastapi import Depends, FastAPI
from fastapi.testclient import TestClient

from shared.runtime_env import (
    assert_auth_config,
    auth_required,
    load_env_files,
    parse_auth_required,
    resolve_runtime_env,
)
from workflow.direct_llm.auth import (
    INTERNAL_TOKEN_ENV,
    INTERNAL_TOKEN_HEADER,
    enforce_auth,
)

STRONG = "0123456789abcdef0123456789abcdef"


def _client() -> TestClient:
    """一个只挂了鉴权依赖的最小 app —— 不 import direct_llm.main（它 import 期就建 DB 引擎）。"""
    app = FastAPI()

    @app.post("/fast_direct_llm", dependencies=[Depends(enforce_auth)])
    async def _handler() -> dict:
        return {"ok": True}

    return TestClient(app)


class DirectLlmAuthTest(unittest.TestCase):
    def setUp(self) -> None:
        self.client = _client()

    def _call(self, token: str | None) -> int:
        headers = {} if token is None else {INTERNAL_TOKEN_HEADER: token}
        return self.client.post("/fast_direct_llm", json={}, headers=headers).status_code

    def test_missing_token_is_rejected(self) -> None:
        with patch.dict(os.environ, {"AUTH_REQUIRED": "true", INTERNAL_TOKEN_ENV: STRONG}, clear=False):
            self.assertEqual(self._call(None), 401)

    def test_wrong_token_is_rejected(self) -> None:
        with patch.dict(os.environ, {"AUTH_REQUIRED": "true", INTERNAL_TOKEN_ENV: STRONG}, clear=False):
            self.assertEqual(self._call("wrong-token"), 401)

    def test_correct_token_is_accepted(self) -> None:
        with patch.dict(os.environ, {"AUTH_REQUIRED": "true", INTERNAL_TOKEN_ENV: STRONG}, clear=False):
            self.assertEqual(self._call(STRONG), 200)

    def test_unconfigured_server_token_fails_closed(self) -> None:
        """服务端没配令牌 ⇒ 503，不是 401，更不是放行。"""
        with patch.dict(os.environ, {"AUTH_REQUIRED": "true", INTERNAL_TOKEN_ENV: ""}, clear=False):
            self.assertEqual(self._call(STRONG), 503)

    def test_dev_mode_allows_anonymous(self) -> None:
        with patch.dict(os.environ, {"AUTH_REQUIRED": "false"}, clear=False):
            self.assertEqual(self._call(None), 200)

    def test_undeclared_auth_required_is_not_anonymous(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "AUTH_REQUIRED"}
        with patch.dict(os.environ, env, clear=True):
            self.assertEqual(self._call(None), 503)

    def test_invalid_auth_required_is_not_anonymous(self) -> None:
        with patch.dict(os.environ, {"AUTH_REQUIRED": "maybe"}, clear=False):
            self.assertEqual(self._call(None), 503)


class StartupAssertionTest(unittest.TestCase):
    def _assert(self, runtime_env: str, **env: str) -> None:
        with patch.dict(os.environ, env, clear=False):
            assert_auth_config(
                runtime_env=runtime_env,
                token_env_names=(INTERNAL_TOKEN_ENV,),
                service_label="direct_llm",
            )

    def test_prod_requires_auth_required_true(self) -> None:
        with self.assertRaises(RuntimeError):
            self._assert("prod", AUTH_REQUIRED="false", **{INTERNAL_TOKEN_ENV: STRONG})

    def test_prod_rejects_weak_token(self) -> None:
        with self.assertRaises(RuntimeError):
            self._assert("prod", AUTH_REQUIRED="true", **{INTERNAL_TOKEN_ENV: "dev-internal-123"})

    def test_prod_rejects_blank_token(self) -> None:
        with self.assertRaises(RuntimeError):
            self._assert("prod", AUTH_REQUIRED="true", **{INTERNAL_TOKEN_ENV: ""})

    def test_prod_accepts_strong_token(self) -> None:
        self._assert("prod", AUTH_REQUIRED="true", **{INTERNAL_TOKEN_ENV: STRONG})

    def test_undeclared_auth_required_is_rejected(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "AUTH_REQUIRED"}
        with patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                assert_auth_config(
                    runtime_env="dev",
                    token_env_names=(INTERNAL_TOKEN_ENV,),
                    service_label="direct_llm",
                )


class RuntimeEnvTest(unittest.TestCase):
    def test_env_var_wins_over_argv(self) -> None:
        with patch.dict(os.environ, {"AGENTICORCHA_RUNTIME_ENV": "prod"}, clear=False):
            self.assertEqual(resolve_runtime_env(["uvicorn", "dev"]), "prod")

    def test_argv_is_fallback(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "AGENTICORCHA_RUNTIME_ENV"}
        with patch.dict(os.environ, env, clear=True):
            self.assertEqual(resolve_runtime_env(["uvicorn", "prod"]), "prod")
            # 生产启动命令是 `python -m uvicorn ...` —— argv[1] == '-m'，
            # 这种情况下必须靠环境变量，不能回落。
            self.assertEqual(resolve_runtime_env(["uvicorn", "-m", "gateway.unified_main:app"]), "dev")

    def test_legacy_directllm_env_var_still_works(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "AGENTICORCHA_RUNTIME_ENV"}
        with patch.dict(os.environ, env, clear=True):
            with patch.dict(os.environ, {"DIRECTLLM_RUNTIME_ENV": "prod"}, clear=False):
                self.assertEqual(resolve_runtime_env(["uvicorn"], legacy_env_var="DIRECTLLM_RUNTIME_ENV"), "prod")


class DotenvPrecedenceTest(unittest.TestCase):
    def test_os_env_wins_over_env_file(self) -> None:
        """env 文件不再覆盖 OS 环境变量 —— runtime.env 才是生产的配置来源。"""
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            (base / ".env").write_text("SOME_SETTING=from-file\n", encoding="utf-8")
            with patch.dict(os.environ, {"SOME_SETTING": "from-os"}, clear=False):
                load_env_files("prod", base)
                self.assertEqual(os.environ["SOME_SETTING"], "from-os")

    def test_env_file_fills_missing_key(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            (base / ".env").write_text("SOME_MISSING=from-file\n", encoding="utf-8")
            env = {k: v for k, v in os.environ.items() if k != "SOME_MISSING"}
            with patch.dict(os.environ, env, clear=True):
                load_env_files("prod", base)
                self.assertEqual(os.environ["SOME_MISSING"], "from-file")


class AuthRequiredParsingTest(unittest.TestCase):
    def test_missing_is_error(self) -> None:
        with self.assertRaises(RuntimeError):
            parse_auth_required(None)

    def test_empty_is_error(self) -> None:
        with self.assertRaises(RuntimeError):
            parse_auth_required("  ")

    def test_unknown_is_error(self) -> None:
        with self.assertRaises(RuntimeError):
            parse_auth_required("maybe")

    def test_known_values(self) -> None:
        for raw in ("true", "1", "yes", "on", "TRUE"):
            self.assertTrue(parse_auth_required(raw), raw)
        for raw in ("false", "0", "no", "off", "False"):
            self.assertFalse(parse_auth_required(raw), raw)


class UnifiedGatewayTokenInjectionTest(unittest.TestCase):
    """网关代理到 direct_llm 时必须带上内部令牌，且不让客户端覆盖它。"""

    def _proxy(self, client_headers: list[tuple[bytes, bytes]]) -> str | None:
        import asyncio

        import httpx
        from starlette.requests import Request

        from gateway.unified_gateway import UnifiedGateway

        captured: dict[str, str | None] = {}

        def handler(request: httpx.Request) -> httpx.Response:
            captured["token"] = request.headers.get("x-internal-token")
            return httpx.Response(200, content=b"{}", headers={"content-type": "application/json"})

        body = b'{"conversation_id": "c1", "user_chats": [{"role": "user", "content": "hi"}]}'

        async def receive() -> dict:
            return {"type": "http.request", "body": body, "more_body": False}

        scope = {
            "type": "http",
            "method": "POST",
            "path": "/api/v1/chat",
            "query_string": b"",
            "headers": client_headers,
            "client": ("127.0.0.1", 1234),
            "server": ("127.0.0.1", 9998),
        }
        request = Request(scope, receive)

        async def run() -> None:
            gw = UnifiedGateway()
            gw.direct_llm_url = "http://direct_llm:7998"
            gw._client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
            response = await gw.chat(request)
            async for _ in response.body_iterator:
                pass
            await gw._client.aclose()

        with patch.dict(os.environ, {"AGENTICORCHA_FIP_API_TOKEN": STRONG}, clear=False):
            with patch.dict(os.environ, {"UNIFIED_FORCE_ROUTE": "direct_llm"}, clear=False):
                asyncio.run(run())
        return captured["token"]

    def test_gateway_injects_internal_token(self) -> None:
        self.assertEqual(self._proxy([(b"content-type", b"application/json")]), STRONG)

    def test_client_supplied_token_is_overridden(self) -> None:
        """客户端带来的 X-Internal-Token 一律丢掉 —— 注入的那把才是服务端配置的。"""
        self.assertEqual(
            self._proxy([(b"content-type", b"application/json"), (b"x-internal-token", b"attacker")]),
            STRONG,
        )


if __name__ == "__main__":
    unittest.main()
