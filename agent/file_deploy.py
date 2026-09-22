"""Deploy .md / .json text files and .tar packages into the exec sandbox."""

from __future__ import annotations

import base64
import binascii
import io
import os
import re
import shlex
import tarfile

from agent.local_command_sandbox import LocalCommandSandbox

_ALLOWED_SUFFIXES = (".md", ".json")
_SKILL_TAR_APP_DIR = "/app/skills"
_MD5_HEX_RE = re.compile(r"^[0-9a-fA-F]{32}$")
DEFAULT_SKILLS_DEPLOY_PATH_PREFIXES: tuple[str, ...] = ("/app/skills",)


class SandboxFileDeployError(Exception):
    """Sandbox write or tar extract failed after validation passed."""


def _normalize_path_prefix(prefix: str) -> str:
    value = prefix.strip()
    if not value:
        return ""
    if not value.startswith("/"):
        value = f"/{value}"
    if len(value) > 1:
        value = value.rstrip("/")
    return value


def load_skills_deploy_path_prefixes_from_environment() -> tuple[str, ...]:
    """Load ``POST /files`` path prefixes routed to the skills-deploy execd.

    Comma-separated ``SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES``; default ``/app/skills``.
    """
    raw = os.environ.get("SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES", "").strip()
    if not raw:
        return DEFAULT_SKILLS_DEPLOY_PATH_PREFIXES
    prefixes: list[str] = []
    for part in raw.split(","):
        normalized = _normalize_path_prefix(part)
        if normalized and normalized not in prefixes:
            prefixes.append(normalized)
    return tuple(prefixes) if prefixes else DEFAULT_SKILLS_DEPLOY_PATH_PREFIXES


def is_skills_deploy_path(
    path: str,
    prefixes: tuple[str, ...] | None = None,
) -> bool:
    """Return True when ``path`` is under a skills-deploy root prefix."""
    roots = (
        prefixes
        if prefixes is not None
        else load_skills_deploy_path_prefixes_from_environment()
    )
    for root in roots:
        if path == root or path.startswith(f"{root}/"):
            return True
    return False


def is_app_skills_path(path: str) -> bool:
    """Return True when ``path`` is under the platform skills root ``/app/skills``."""
    return is_skills_deploy_path(path, ("/app/skills",))


def _validate_package_name(package_name: str) -> None:
    if not package_name or package_name in {".", ".."}:
        msg = "invalid package name in path"
        raise ValueError(msg)
    if "/" in package_name or ".." in package_name or " " in package_name:
        msg = "invalid package name in path"
        raise ValueError(msg)


def _tar_location(path: str) -> tuple[str, str] | None:
    """Return ``(parent_dir, package_name)`` for an absolute ``*.tar`` path."""
    if not path.startswith("/") or not path.endswith(".tar"):
        return None
    if path == "/.tar" or path.endswith("/.tar"):
        return None
    parent = path.rsplit("/", 1)[0] or "/"
    package_name = path[len(parent) :].lstrip("/")[:-4]
    if not package_name:
        return None
    return parent, package_name


def _looks_like_tar(path: str) -> bool:
    return path.endswith(".tar")


def validate_skill_tar_path(path: str) -> tuple[str, str]:
    """Require an absolute ``*.tar`` path with a safe package folder name.

    Returns ``(parent_dir, package_name)``. The archive is extracted to
    ``<parent_dir>/<package_name>/``.
    """
    if not path.startswith("/"):
        msg = "tar package path must be an absolute path ending with .tar"
        raise ValueError(msg)
    location = _tar_location(path)
    if location is None:
        msg = "tar package path must be an absolute path ending with .tar"
        raise ValueError(msg)
    parent_dir, package_name = location
    _validate_package_name(package_name)
    return parent_dir, package_name


def validate_deploy_path(path: str) -> None:
    """Require absolute path with .md or .json suffix."""
    if not path.startswith("/"):
        msg = "path must be an absolute path"
        raise ValueError(msg)
    lower = path.lower()
    if not lower.endswith(_ALLOWED_SUFFIXES):
        msg = "path must end with .md or .json"
        raise ValueError(msg)


def _bak_path(path: str) -> str:
    return f"{path}.bak"


def _normalize_md5(md5: str) -> str:
    value = md5.strip()
    if not _MD5_HEX_RE.fullmatch(value):
        msg = "md5 must be a 32-character hexadecimal string"
        raise ValueError(msg)
    return value.lower()


def _upload_bytes(sandbox: LocalCommandSandbox, path: str, raw: bytes) -> None:
    responses = sandbox.upload_files([(path, raw)])
    if not responses:
        raise SandboxFileDeployError(f"failed to write file '{path}': no response")
    if responses[0].error:
        raise SandboxFileDeployError(f"failed to write file '{path}': {responses[0].error}")


def _remove_bak_file(sandbox: LocalCommandSandbox, bak_path: str) -> None:
    sandbox.execute(f"rm -f {shlex.quote(bak_path)}", stream=False)


def _verify_bak_and_promote(
    sandbox: LocalCommandSandbox,
    bak_path: str,
    target_path: str,
    expected_md5: str,
) -> None:
    """Verify sandbox ``bak_path`` MD5, then move it to ``target_path``."""
    expected = _normalize_md5(expected_md5)
    md5_cmd = f"md5sum {shlex.quote(bak_path)}"
    md5_result = sandbox.execute(md5_cmd, stream=False)
    if md5_result.exit_code != 0:
        _remove_bak_file(sandbox, bak_path)
        detail = (md5_result.output or "").strip() or "md5sum failed"
        raise SandboxFileDeployError(f"md5 check failed: {detail}")

    output = (md5_result.output or "").strip()
    if not output:
        _remove_bak_file(sandbox, bak_path)
        raise SandboxFileDeployError("md5 check failed: empty md5sum output")
    actual = output.split()[0].lower()
    if actual != expected:
        _remove_bak_file(sandbox, bak_path)
        raise SandboxFileDeployError(
            f"md5 mismatch: expected {expected}, got {actual}"
        )

    mv_cmd = f"mv -f {shlex.quote(bak_path)} {shlex.quote(target_path)}"
    mv_result = sandbox.execute(mv_cmd, stream=False)
    if mv_result.exit_code != 0:
        _remove_bak_file(sandbox, bak_path)
        detail = (mv_result.output or "").strip() or "move failed"
        raise SandboxFileDeployError(f"md5 verify ok but promote failed: {detail}")


def _write_verified_file(
    sandbox: LocalCommandSandbox,
    path: str,
    raw: bytes,
    md5: str | None,
) -> None:
    if md5 is None:
        _upload_bytes(sandbox, path, raw)
        return
    bak_path = _bak_path(path)
    _upload_bytes(sandbox, bak_path, raw)
    _verify_bak_and_promote(sandbox, bak_path, path, md5)


def _normalize_tar_member_name(name: str) -> str:
    """Strip leading ``./`` and ignore pax/global headers."""
    normalized = name.lstrip("./")
    if not normalized:
        return ""
    if normalized == "@PaxHeader" or normalized.endswith("/@PaxHeader"):
        return ""
    if normalized.startswith("PaxHeader/") or normalized.startswith("GlobalHead/"):
        return ""
    return normalized


def tar_has_package_root(raw: bytes, package_name: str) -> bool:
    """Return True when every member lives under a single ``package_name/`` root.

    Such archives should be extracted into the parent directory; extracting into
    ``<parent>/<package_name>/`` would create a redundant nested folder.
    """
    try:
        archive = tarfile.open(fileobj=io.BytesIO(raw), mode="r:*")
    except tarfile.TarError:
        return False
    with archive:
        tops: set[str] = set()
        saw_member = False
        for member in archive.getmembers():
            name = _normalize_tar_member_name(member.name)
            if not name:
                continue
            saw_member = True
            tops.add(name.split("/", 1)[0])
            if len(tops) > 1:
                return False
        return saw_member and tops == {package_name}


def deploy_skill_tar(
    sandbox: LocalCommandSandbox,
    path: str,
    content_b64: str,
    md5: str | None = None,
) -> str:
    """Write a base64-encoded tar to ``path``, extract under ``<dir>/<name>``, remove tar.

    Flat archives (``SKILL.md`` at root) extract into ``<dir>/<name>/``.
    Archives whose members are all under ``<name>/`` extract into ``<dir>/`` so
    the package root is not doubled.
    """
    parent_dir, package_name = validate_skill_tar_path(path)
    extract_dir = f"{parent_dir}/{package_name}" if parent_dir != "/" else f"/{package_name}"
    try:
        raw = base64.b64decode(content_b64, validate=True)
    except (binascii.Error, ValueError) as exc:
        msg = f"invalid base64 content: {exc}"
        raise ValueError(msg) from exc
    if not raw:
        msg = "content is empty after base64 decode"
        raise ValueError(msg)

    _write_verified_file(sandbox, path, raw, md5)

    extract_parent = parent_dir if tar_has_package_root(raw, package_name) else extract_dir
    extract_cmd = (
        f"mkdir -p {shlex.quote(extract_dir)}"
        f" && tar -xf {shlex.quote(path)} -C {shlex.quote(extract_parent)}"
    )
    extract_result = sandbox.execute(extract_cmd, stream=False)
    if extract_result.exit_code != 0:
        detail = (extract_result.output or "").strip() or "tar extract failed"
        raise SandboxFileDeployError(f"extract failed: {detail}")

    rm_cmd = f"rm -f {shlex.quote(path)}"
    rm_result = sandbox.execute(rm_cmd, stream=False)
    if rm_result.exit_code != 0:
        detail = (rm_result.output or "").strip() or "remove tar failed"
        raise SandboxFileDeployError(f"cleanup failed: {detail}")

    return extract_dir


def deploy_file(
    sandbox: LocalCommandSandbox,
    path: str,
    content: str,
    md5: str | None = None,
) -> str:
    """Deploy a text file or tar package into the sandbox."""
    if _looks_like_tar(path):
        return deploy_skill_tar(sandbox, path, content, md5=md5)

    validate_deploy_path(path)
    if md5 is None:
        result = sandbox.write(path, content)
        if result.error:
            raise SandboxFileDeployError(result.error)
        return result.path or path

    _write_verified_file(sandbox, path, content.encode("utf-8"), md5)
    return path
