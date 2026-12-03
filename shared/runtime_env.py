"""运行环境判定 + 鉴权启动自检（unified gateway 与 direct_llm 共用一份）。

两个服务面对的是同一类事故：**配置漏掉 → 默默降级成不鉴权**。
以前两边的判定各写一份、口径还不一样，本模块把它们收成一份：

- **运行环境（prod/dev）由环境变量说了算**。``AGENTICORCHA_RUNTIME_ENV`` 是权威来源，
  命令行参数只作次选。以前只认 ``argv[1] ∈ {prod, dev}``，而生产启动命令是
  ``python -m uvicorn gateway.unified_main:app``（``argv[1] == '-m'``），
  于是永远回落 dev —— 生产那份 ``.env`` 从来没被加载过，
  而 ``AUTH_REQUIRED`` 又恰好只写在 ``.env`` 里 ⇒ 生产跑的是匿名口径。

- **``.env`` 文件不再覆盖操作系统环境变量**。生产的配置来源是
  ``/opt/orcha/runtime.env``（非敏感）+ ``/etc/orcha/secrets.env``（敏感），
  两者都由 launch 脚本 ``source`` 进 OS 环境。以前 ``load_dotenv(override=True)``
  会让 env 文件反过来盖掉 runtime.env —— 一份过期文件就能决定生产配置。

- **``AUTH_REQUIRED`` 必须显式声明**：缺失 / 空 / 不认识的值一律 RuntimeError，
  进程在模块导入期就退出 ⇒ 端口从未打开。

- **生产口径下 ``AUTH_REQUIRED`` 必须是 true**，内部令牌必须配置、
  不是仓库里公开过的弱口令、长度 ≥ 32。
"""

from __future__ import annotations

import logging
import os
from collections.abc import Sequence
from pathlib import Path

from dotenv import load_dotenv

logger = logging.getLogger(__name__)

#: 运行环境的权威声明来源。systemd unit 里直接写死，runtime.env 可覆盖。
RUNTIME_ENV_VAR = "AGENTICORCHA_RUNTIME_ENV"

#: AUTH_REQUIRED 的取值集合。
AUTH_REQUIRED_TRUE = frozenset({"true", "1", "yes", "on"})
AUTH_REQUIRED_FALSE = frozenset({"false", "0", "no", "off"})

#: 这些值进过仓库就不再是秘密 —— 公开源码里任何人都能对生产 gateway 写库。
#: dev-internal-123 真的在生产当过凭据，直到 2026-11-04 才轮换掉。
PUBLISHED_WEAK_INTERNAL_TOKENS = frozenset(
    {
        "dev-internal-123",
        "change-me-internal",
        "your-random-token",
        "your-random-internal-token",
    }
)
MIN_INTERNAL_TOKEN_LENGTH = 32


def parse_auth_required(raw: str | None) -> bool:
    """把 AUTH_REQUIRED 解析成布尔值；**缺失 / 空 / 不认识的值一律报错**。

    以前这里是 ``os.getenv("AUTH_REQUIRED", "false")`` —— 漏配就等于「不鉴权」，
    读接口对全网匿名放行，而日志里只有一行 "AUTH_REQUIRED=False"，没人会去读。
    配置漏掉是运维事故，默默降级是安全事故 —— 所以宁可起不来。
    """
    value = (raw or "").strip().lower()
    if not value:
        raise RuntimeError(
            "AUTH_REQUIRED 未声明：必须显式写成 true（生产）或 false（本地开发）。"
            "不声明就默认放行 = 接口对全网匿名可访问。"
        )
    if value in AUTH_REQUIRED_TRUE:
        return True
    if value in AUTH_REQUIRED_FALSE:
        return False
    raise RuntimeError(
        f"AUTH_REQUIRED 的值 {value!r} 不认识：只接受 true / false"
        f"（也接受 1 / 0、yes / no、on / off）。"
    )


def auth_required() -> bool:
    """每次都重新读环境变量 —— 缓存会被 mock.patch.dict 之类的改值污染。"""
    return parse_auth_required(os.getenv("AUTH_REQUIRED"))


def resolve_runtime_env(
    argv: Sequence[str],
    *,
    legacy_env_var: str | None = None,
) -> str:
    """判定运行环境：环境变量优先，命令行参数次之，都没有则 dev。

    ``legacy_env_var`` 是给 direct_llm 留的旧变量名（``DIRECTLLM_RUNTIME_ENV``），
    保留是为了不打断已经在用的部署脚本。
    """
    declared = (os.getenv(RUNTIME_ENV_VAR) or "").strip().lower()
    if declared in {"prod", "dev"}:
        return declared
    if declared:
        logger.warning("%s=%r 不认识（只接受 prod/dev），忽略", RUNTIME_ENV_VAR, declared)

    if legacy_env_var:
        legacy = (os.getenv(legacy_env_var) or "").strip().lower()
        if legacy in {"prod", "dev"}:
            return legacy
        if legacy:
            logger.warning("%s=%r 不认识（只接受 prod/dev），忽略", legacy_env_var, legacy)

    if len(argv) > 1 and argv[1] in {"prod", "dev"}:
        return argv[1]
    if len(argv) > 1:
        logger.warning("Unsupported runtime environment %s, fallback to dev", argv[1])
    return "dev"


def load_env_files(runtime_env: str, base_dir: Path) -> Path:
    """按运行环境加载 dotenv 文件，返回实际加载的 env 文件路径。

    优先级：**OS 环境变量 > .env.local > .env / .env.dev**。

    实现上全部用 ``override=False``（已存在的键不覆盖），靠**加载顺序**实现优先级：
    先 ``.env.local`` 再 ``.env``/``.env.dev``，于是 .env.local 填掉 OS 环境变量
    之外的空缺后，.env 就不再能覆盖它。

    生产不加载 ``.env.local`` —— 它是开发者本地的私密文件，
    生产的配置只来自 runtime.env + secrets.env。
    """
    env_file_name = ".env" if runtime_env == "prod" else ".env.dev"
    env_file_path = base_dir / env_file_name
    local_env_path = base_dir / ".env.local"

    if runtime_env == "prod" and local_env_path.exists():
        logger.warning(
            "%s 存在，但生产环境不加载它 —— 生产的配置只来自 runtime.env + secrets.env。",
            local_env_path,
        )
    elif local_env_path.exists():
        load_dotenv(local_env_path, override=False)

    if not env_file_path.exists():
        logger.warning("Runtime env file not found: %s", env_file_path)
    load_dotenv(env_file_path, override=False)

    logger.info(
        "Runtime environment: %s | env file: %s | AUTH_REQUIRED=%s",
        runtime_env,
        env_file_path,
        os.getenv("AUTH_REQUIRED", "<未声明>"),
    )
    return env_file_path


def assert_auth_config(
    *,
    runtime_env: str,
    token_env_names: Sequence[str],
    service_label: str,
    log: logging.Logger | None = None,
) -> None:
    """启动自检：鉴权配置不合法 ⇒ RuntimeError ⇒ 进程在绑定端口前退出。

    三个层次，从外到内：

    1. ``AUTH_REQUIRED`` 必须被**显式声明**（缺失 / 非法 ⇒ RuntimeError）。
    2. 生产口径（``runtime_env == 'prod'``）下 ``AUTH_REQUIRED`` 必须是 true ——
       否则服务会以「开发口径」匿名放行，而 prod / dev 判定错误的代价是公网裸奔。
    3. 内部令牌必须配置、不是仓库里公开过的弱口令、长度 ≥ 32。

    与 Console 侧 ``ProdAuthGuard`` 同一口径 —— 宁可在启动时炸掉，
    也不要让一个可猜测的凭据静默守在写接口前面。
    """
    log = log or logger

    required = auth_required()  # 缺失 / 非法 ⇒ RuntimeError（fail-fast）

    if runtime_env == "prod" and not required:
        raise RuntimeError(
            f"[{service_label}] 生产口径（AGENTICORCHA_RUNTIME_ENV=prod）要求 "
            f"AUTH_REQUIRED=true，当前是 false —— 服务会以匿名口径对外放行。"
            f"要么把 AUTH_REQUIRED 改成 true，要么确认这个实例不该跑在生产。"
        )

    if not required:
        log.warning(
            "[%s] AUTH_REQUIRED=false —— 这是**开发口径**：不鉴权，"
            "内部令牌强度也不做检查。生产部署必须是 true。",
            service_label,
        )
        return  # dev 模式：dev-internal-123 是有意为之

    for env_name in token_env_names:
        value = (os.getenv(env_name) or "").strip()
        if not value:
            raise RuntimeError(
                f"[{service_label}] {env_name} 未配置：生产模式不允许内部接口用空凭据。"
                f"生成方式: openssl rand -hex 32"
            )
        if value in PUBLISHED_WEAK_INTERNAL_TOKENS:
            raise RuntimeError(
                f"[{service_label}] {env_name} 是仓库里公开过的弱口令，生产上等于没有凭据。"
                f"生成方式: openssl rand -hex 32"
            )
        if len(value) < MIN_INTERNAL_TOKEN_LENGTH:
            raise RuntimeError(
                f"[{service_label}] {env_name} 长度不足 {MIN_INTERNAL_TOKEN_LENGTH} 字符。"
                f"生成方式: openssl rand -hex 32"
            )
