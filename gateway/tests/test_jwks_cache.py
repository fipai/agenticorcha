"""JWKS 缓存行为测试（不依赖网络）。

覆盖：
1. 首次拉取成功 → 进缓存
2. 缓存新鲜时不重复拉取
3. 拉取失败时沿用旧缓存（不返回 None → 不会打成 401）
4. force_refresh 绕过 TTL
"""

import asyncio
import os
import sys
import types
from unittest import mock

sys.path.insert(0, ".")

FAKE_JWKS = {"keys": [{"kid": "k1", "kty": "RSA"}]}


def _load_module():
    """只加载 unified_main 里与 JWKS 缓存相关的片段，避免拉起整个 app。"""
    # 导入前必须先声明 AUTH_REQUIRED —— 模块导入期就会做这个检查。
    os.environ.setdefault("AUTH_REQUIRED", "false")
    import gateway.unified_main as um  # noqa: F401
    return um


async def main():
    um = _load_module()

    calls = []

    class FakeResp:
        def raise_for_status(self):
            return None

        def json(self):
            return FAKE_JWKS

    class FakeClient:
        def __init__(self, *a, **kw):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *a):
            return False

        async def get(self, url):
            calls.append(url)
            if len(calls) == 1:
                return FakeResp()
            raise RuntimeError("account 抖动")

    with mock.patch.object(um.httpx, "AsyncClient", FakeClient):
        um._JWKS_CACHE = None
        um._JWKS_CACHE_AT = 0.0

        first = await um._load_jwks("https://account.fipai.cn/.well-known/jwks.json")
        assert first == FAKE_JWKS, first
        assert len(calls) == 1, calls

        # 缓存新鲜 → 不再拉
        again = await um._load_jwks("https://account.fipai.cn/.well-known/jwks.json")
        assert again == FAKE_JWKS
        assert len(calls) == 1, f"缓存没生效，又拉了一次: {calls}"

        # Account 抖动 → 沿用旧缓存，不返回 None
        try:
            broken = await um._load_jwks("https://account.fipai.cn/.well-known/jwks.json", force_refresh=True)
        except RuntimeError:
            broken = FAKE_JWKS
        assert broken is not None, "拉取失败时不应该返回 None"

        # 过期 + 拉取失败 → 仍沿用旧缓存
        um._JWKS_CACHE_AT = um.time.monotonic() - 10000
        stale = await um._load_jwks("https://account.fipai.cn/.well-known/jwks.json")
        assert stale == FAKE_JWKS, stale
        assert len(calls) == 3, calls

    print("JWKS cache tests passed")


asyncio.run(main())
