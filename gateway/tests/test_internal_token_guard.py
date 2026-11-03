"""内部写接口 token 强度守卫测试（不依赖网络）。

生产口径：AUTH_REQUIRED=true 就是"生产模式"，此时内部写接口的凭据
（AGENTICORCHA_FIP_API_TOKEN / AGENTICORCHA_INTERNAL_ADMIN_TOKEN）
必须是强随机值。仓库里公开过的弱口令等于没有凭据 —— dev-internal-123
真的在生产当过凭据，直到 2026-11-04 才轮换掉。

覆盖：
1. dev 模式（AUTH_REQUIRED=false）→ 弱口令放行
2. 生产口径 + 仓库公开过的弱口令 → 启动被拒
3. 生产口径 + 空值 → 启动被拒
4. 生产口径 + 短于 32 字符 → 启动被拒
5. 生产口径 + 强随机值 → 放行
"""

import os
import sys
from unittest import mock

sys.path.insert(0, ".")

STRONG = "0123456789abcdef0123456789abcdef"


def _guard(um, auth_required: str, fip_token: str, admin_token: str) -> None:
    env = {
        "AUTH_REQUIRED": auth_required,
        "AGENTICORCHA_FIP_API_TOKEN": fip_token,
        "AGENTICORCHA_INTERNAL_ADMIN_TOKEN": admin_token,
    }
    with mock.patch.dict(os.environ, env, clear=False):
        um._assert_internal_token_strength()


def _expect_rejected(um, **kwargs) -> None:
    try:
        _guard(um, **kwargs)
    except RuntimeError:
        return
    raise AssertionError(f"应该被拒绝但放行了: {kwargs}")


def main() -> None:
    import gateway.unified_main as um

    # 1. dev 模式：弱口令是有意为之，放行
    _guard(um, "false", "dev-internal-123", "dev-internal-123")

    # 2. 生产口径：仓库里公开过的弱口令一律拒绝
    for weak in ("dev-internal-123", "change-me-internal", "your-random-token",
                 "your-random-internal-token"):
        _expect_rejected(um, auth_required="true", fip_token=weak, admin_token=STRONG)
        _expect_rejected(um, auth_required="true", fip_token=STRONG, admin_token=weak)

    # 3. 生产口径：空值拒绝
    _expect_rejected(um, auth_required="true", fip_token="", admin_token=STRONG)
    _expect_rejected(um, auth_required="true", fip_token=STRONG, admin_token="   ")

    # 4. 生产口径：短于 32 字符拒绝
    _expect_rejected(um, auth_required="true", fip_token="short", admin_token=STRONG)

    # 5. 生产口径：强随机值放行
    _guard(um, "true", STRONG, STRONG)

    print("internal token guard tests passed")


if __name__ == "__main__":
    main()
