"""Load and validate gateway user definitions from config."""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

from gateway.gateway_config import stateless_users_from_environment

# 仓库根 —— 不是 agent/ 目录。config/users.json 与 skills/ 都在根下，
# 解析到 agent/ 会让 try_load_users() 永远找不到文件，resolve_user_registry()
# 于是静默退回 stateless —— 每用户 owned_skills 过滤形同虚设。
PROJECT_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_USERS_PATH = PROJECT_ROOT / "config" / "users.json"
SKILLS_DIR = PROJECT_ROOT / "skills"


@dataclass(frozen=True)
class GatewayUser:
    """A tenant with owned skills for listing and sandbox execution."""

    user_id: str
    display_name: str
    owned_skills: tuple[str, ...]


def _validate_skill_names(skill_names: list[str], skills_dir: Path) -> None:
    if not skills_dir.is_dir():
        # 技能盘不在（仓里就没有 skills/，CI 与单机部署都属此类）——
        # 没有可比对的技能目录，就没什么可校验的。直接抛异常会让网关
        # 起不来，比"少校验一次"糟得多。目录在时下面的校验照旧严格。
        return
    available = {
        path.name
        for path in skills_dir.iterdir()
        if path.is_dir() and not path.name.startswith(".")
    }
    missing = [name for name in skill_names if name not in available]
    if missing:
        msg = (
            f"unknown skill folder(s) in users config: {missing}. "
            f"Available: {sorted(available)}"
        )
        raise ValueError(msg)


def load_users(
    path: Path | None = None,
    *,
    skills_dir: Path | None = None,
    validate_skills: bool = True,
) -> dict[str, GatewayUser]:
    """Load users from JSON and optionally validate skill folder names.

    Raises ``FileNotFoundError`` when the config file does not exist.
    """
    config_path = path or DEFAULT_USERS_PATH
    if not config_path.is_file():
        msg = f"users config not found: {config_path}"
        raise FileNotFoundError(msg)
    raw = json.loads(config_path.read_text(encoding="utf-8"))
    if not isinstance(raw, dict):
        msg = "users.json must be a JSON object keyed by user_id"
        raise ValueError(msg)

    users: dict[str, GatewayUser] = {}
    for user_id, entry in raw.items():
        if not isinstance(entry, dict):
            msg = f"user {user_id!r} must be an object"
            raise ValueError(msg)
        display_name = str(entry.get("display_name", user_id))
        owned_raw = entry.get("owned_skills", [])
        if not isinstance(owned_raw, list) or not owned_raw:
            msg = f"user {user_id!r} must have a non-empty owned_skills list"
            raise ValueError(msg)
        owned_skills = tuple(str(name) for name in owned_raw)
        if validate_skills:
            _validate_skill_names(list(owned_skills), skills_dir or SKILLS_DIR)
        users[user_id] = GatewayUser(
            user_id=user_id,
            display_name=display_name,
            owned_skills=owned_skills,
        )
    return users


def try_load_users(
    path: Path | None = None,
    *,
    skills_dir: Path | None = None,
    validate_skills: bool = True,
) -> dict[str, GatewayUser] | None:
    """Load users when the config file exists; otherwise return ``None``."""
    config_path = path or DEFAULT_USERS_PATH
    if not config_path.is_file():
        return None
    return load_users(
        config_path,
        skills_dir=skills_dir,
        validate_skills=validate_skills,
    )


def resolve_user_registry(
    *,
    users: dict[str, GatewayUser] | None = None,
    stateless_users: bool | None = None,
) -> tuple[dict[str, GatewayUser] | None, bool]:
    """Pick user registry vs stateless mode for gateway startup.

    - ``stateless_users=True`` or ``AGENTICORCHA_STATELESS_USERS``: no registry.
    - ``users=...``: use injected registry (tests).
    - ``stateless_users=False``: require ``users.json`` (tests).
    - Default: load ``users.json`` when present; otherwise stateless.
    """
    if stateless_users is True:
        return None, True
    if users is not None:
        return users, False
    if stateless_users is False:
        return load_users(), False
    if stateless_users_from_environment():
        return None, True
    loaded = try_load_users()
    if loaded is not None:
        return loaded, False
    return None, True


def get_user(user_id: str, users: dict[str, GatewayUser] | None = None) -> GatewayUser:
    """Return a configured user or raise KeyError."""
    registry = users if users is not None else try_load_users()
    if registry is None:
        msg = "user registry is not configured (users.json missing)"
        raise KeyError(msg)
    if user_id not in registry:
        msg = f"unknown user_id: {user_id!r}"
        raise KeyError(msg)
    return registry[user_id]
