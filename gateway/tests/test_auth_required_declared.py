"""AUTH_REQUIRED 必须显式声明 —— 漏配不许默默降级成匿名放行。

背景（2026-11-11 第 24 轮 · 待办 33）：
旧代码是 `os.getenv("AUTH_REQUIRED", "false")` —— **漏配等于「不鉴权」**，
读接口对全网匿名放行，而启动日志里只有一行 "AUTH_REQUIRED=False"，
没人会去读那行日志。Console 侧的同类问题（`matchIfMissing = true`）
已经是同一个根因。

所以这一条的口径是「**宁可起不来，也不要默默降级**」：
- 没声明 / 声明成不认识的值 ⇒ 中间件一律 503 拒绝放行，绝不按「不鉴权」处理；
- 进程级 ⇒ 模块导入期就抛错，**端口从未打开**。

这些探针刻意只用新旧两版都有的 API（`um._AuthMiddleware`），
因此可以拿到**旧代码树上跑出红**的对照。
"""

import asyncio
import os
import subprocess
import sys
from contextlib import contextmanager
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(ROOT))

# 导入前必须先声明 AUTH_REQUIRED —— 模块导入期就会做这个检查。
os.environ.setdefault("AUTH_REQUIRED", "false")

import httpx  # noqa: E402
from fastapi import FastAPI, Request  # noqa: E402

import gateway.unified_main as um  # noqa: E402


def _probe_app() -> FastAPI:
    app = FastAPI()

    @app.get("/__auth_probe__")
    async def _handler(request: Request):
        principal = getattr(request.state, "principal", None) or {}
        return {"auth_mode": principal.get("auth_mode")}

    app.add_middleware(um._AuthMiddleware)
    return app


def _request(app: FastAPI):
    async def run():
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://probe") as client:
            return await client.get("/__auth_probe__")

    return asyncio.run(run())


@contextmanager
def _auth_env(value: str | None):
    """把 AUTH_REQUIRED 设成 value；value=None 表示「根本没声明」。"""
    saved = os.environ.get("AUTH_REQUIRED")
    os.environ.pop("AUTH_REQUIRED", None)
    try:
        if value is not None:
            os.environ["AUTH_REQUIRED"] = value
        yield
    finally:
        os.environ.pop("AUTH_REQUIRED", None)
        if saved is not None:
            os.environ["AUTH_REQUIRED"] = saved


# ── 探针 ──────────────────────────────────────────────────────────────────────

def probe_undeclared_is_not_anonymous() -> None:
    """AUTH_REQUIRED 没声明 ⇒ 不得被匿名放行（旧代码在这里给 anonymous ⇒ 红）。"""
    app = _probe_app()
    with _auth_env(None):
        response = _request(app)
    body = response.json()
    assert body.get("auth_mode") != "anonymous", (
        "AUTH_REQUIRED 没声明时竟然被匿名放行了 —— 读接口对全网敞开"
    )


def probe_invalid_value_is_not_anonymous() -> None:
    """AUTH_REQUIRED 声明成不认识的值 ⇒ 同样不得匿名放行（旧代码当 false ⇒ 红）。"""
    app = _probe_app()
    with _auth_env("maybe"):
        response = _request(app)
    body = response.json()
    assert body.get("auth_mode") != "anonymous", (
        "AUTH_REQUIRED='maybe' 竟然被匿名放行了 —— 不认识的值必须拒绝，不能当 false"
    )


def probe_process_refuses_to_start_without_declaration() -> None:
    """进程级：没声明 AUTH_REQUIRED 时，模块导入必须失败 ⇒ 端口从未打开。"""
    env = {k: v for k, v in os.environ.items() if k != "AUTH_REQUIRED"}
    proc = subprocess.run(
        [
            sys.executable,
            "-c",
            "import os; os.environ.pop('AUTH_REQUIRED', None); import gateway.unified_main",
        ],
        cwd=str(ROOT),
        capture_output=True,
        text=True,
        env=env,
    )
    assert proc.returncode != 0, (
        "没声明 AUTH_REQUIRED 时进程居然正常导入了 —— 端口会以匿名鉴权打开"
    )
    output = (proc.stderr or "") + (proc.stdout or "")
    assert "AUTH_REQUIRED" in output, (
        "进程退出码非 0，但原因不是 AUTH_REQUIRED —— 探针本身有问题:\n" + output[-2000:]
    )


def probe_explicit_false_still_allows_anonymous() -> None:
    """对照组：AUTH_REQUIRED=false 是**显式声明**的开发口径，仍要能匿名放行。"""
    app = _probe_app()
    with _auth_env("false"):
        response = _request(app)
    assert response.status_code == 200, response.text
    assert response.json().get("auth_mode") == "anonymous", response.text


def probe_explicit_true_rejects_anonymous() -> None:
    """对照组：AUTH_REQUIRED=true 时匿名请求必须 401。"""
    app = _probe_app()
    with _auth_env("true"):
        response = _request(app)
    assert response.status_code == 401, response.text


def probe_value_is_not_cached() -> None:
    """解析结果不许缓存 —— 缓存会被 mock.patch.dict 之类的改值污染。"""
    helper = getattr(um, "_auth_required", None)
    assert helper is not None, "um._auth_required 不存在 —— 没有统一的解析入口"
    with _auth_env("true"):
        assert helper() is True
    with _auth_env("false"):
        assert helper() is False


PROBES = [
    ("未声明 AUTH_REQUIRED 不得匿名放行", probe_undeclared_is_not_anonymous),
    ("非法值 AUTH_REQUIRED 不得匿名放行", probe_invalid_value_is_not_anonymous),
    ("未声明 AUTH_REQUIRED 时进程拒绝启动", probe_process_refuses_to_start_without_declaration),
    ("显式 false 仍是开发口径（对照组）", probe_explicit_false_still_allows_anonymous),
    ("显式 true 时匿名请求 401（对照组）", probe_explicit_true_rejects_anonymous),
    ("解析结果不缓存", probe_value_is_not_cached),
]


# pytest 风格的包装（本地没有 pytest 时用 __main__ 跑）
def test_undeclared_is_not_anonymous() -> None:
    probe_undeclared_is_not_anonymous()


def test_invalid_value_is_not_anonymous() -> None:
    probe_invalid_value_is_not_anonymous()


def test_process_refuses_to_start_without_declaration() -> None:
    probe_process_refuses_to_start_without_declaration()


def test_explicit_false_still_allows_anonymous() -> None:
    probe_explicit_false_still_allows_anonymous()


def test_explicit_true_rejects_anonymous() -> None:
    probe_explicit_true_rejects_anonymous()


def test_value_is_not_cached() -> None:
    probe_value_is_not_cached()


def main() -> None:
    failures = []
    for name, fn in PROBES:
        try:
            fn()
        except AssertionError as exc:
            failures.append(name)
            print(f"FAIL  {name}: {exc}")
        except Exception as exc:  # noqa: BLE001
            failures.append(name)
            print(f"ERROR {name}: {exc!r}")
        else:
            print(f"ok    {name}")
    if failures:
        raise SystemExit(f"{len(failures)}/{len(PROBES)} probes failed: {failures}")
    print(f"all {len(PROBES)} probes passed")


if __name__ == "__main__":
    main()
