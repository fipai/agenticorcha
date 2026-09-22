"""Upload validated data files through MCP and Qiniu without Go."""

from __future__ import annotations

import csv
import io
import json
import logging
import mimetypes
import os
import secrets
import tempfile
import zipfile
from datetime import date
from itertools import count
from pathlib import Path
from typing import Any, BinaryIO, TextIO
from config import env_config

import httpx
from PIL import Image, UnidentifiedImageError
from qiniu import put_file


DEFAULT_MCP_ENDPOINT = "http://10.212.70.23:8080/mcp-servers/upload"
DEFAULT_TIMEOUT_SECONDS = 5 * 60
MAX_UPLOAD_SIZE = 3 * 1024 * 1024
MAX_PPTX_UPLOAD_SIZE = 10 * 1024 * 1024
MAX_PDF_UPLOAD_SIZE = 10 * 1024 * 1024
NFS_FILE_URL_PREFIX = "https://nfs.nxin.com/claw-skills/"
_RPC_IDS = count(1)
logger = logging.getLogger(__name__)

FORBIDDEN_EXTENSIONS = frozenset(
    {
        ".js", ".mjs", ".py", ".sh", ".htm", ".shtml", ".xht", ".xhtml",
        ".svg", ".mhtml", ".maff", ".php", ".jsp", ".asp", ".aspx",
    }
)
FORBIDDEN_CONTENT_TYPES = frozenset(
    {
        "application/javascript", "text/javascript", "application/x-javascript",
        "application/ecmascript", "text/x-python", "application/x-python",
        "application/x-python-code", "text/x-sh", "application/x-sh",
        "image/svg+xml", "application/xhtml+xml", "application/php",
        "application/x-httpd-php", "text/x-php",
    }
)


class DataFileUploadError(RuntimeError):
    """Raised when file validation, MCP, or Qiniu upload fails."""


def upload_csv_rows(
    csv_rows: list[list[Any] | tuple[Any, ...] | str],
    csv_file_name: str,
) -> tuple[str | None, str | None]:
    """Write CSV rows in memory and return the NFS prefix and relative path.

    ``csv_rows`` contains every row to write, including the header row when
    required. A string is written as one CSV cell, while each nested list or
    tuple represents one CSV row. ``csv_file_name`` determines the uploaded
    CSV object's filename.
    """
    file_name = Path(csv_file_name).name

    csv_buffer = io.StringIO(newline="")
    writer = csv.writer(csv_buffer)
    for row in csv_rows:
        writer.writerow([row] if isinstance(row, str) else row)

    csv_bytes = csv_buffer.getvalue().encode("utf-8-sig")
    nfs_file_path = upload_data_file(
        csv_bytes,
        api_key=env_config.FILE_MCP_API_KEY,
        file_name=file_name,
    )
    if nfs_file_path is None:
        return None, None

    if not nfs_file_path.startswith(NFS_FILE_URL_PREFIX):
        logger.error("Unexpected NFS file URL: %s", nfs_file_path)
        return None, None

    variable_path = nfs_file_path.removeprefix(NFS_FILE_URL_PREFIX)
    return NFS_FILE_URL_PREFIX, variable_path

def upload_data_file(
    csv_file: bytes | os.PathLike[str] | str | BinaryIO | TextIO,
    *,
    api_key: str | None = None,
    file_name: str | None = None,
    timeout_seconds: int = DEFAULT_TIMEOUT_SECONDS,
    mcp_endpoint: str = DEFAULT_MCP_ENDPOINT,
) -> str | None:
    """Upload a CSV file and return its remote ``fileUrl`` or ``None``.

    ``csv_file`` can be a local ``.csv`` path, CSV bytes, or an in-memory
    text/binary stream. All upload failures are logged and converted to
    ``None`` so callers' primary workflows are not interrupted.
    """
    try:
        return _upload_data_file(
            csv_file,
            api_key=api_key,
            file_name=file_name,
            timeout_seconds=timeout_seconds,
            mcp_endpoint=mcp_endpoint,
        )
    except Exception:
        logger.exception("Data file upload failed")
        return None

def _upload_data_file(
    csv_file: bytes | os.PathLike[str] | str | BinaryIO | TextIO,
    *,
    api_key: str | None,
    file_name: str | None,
    timeout_seconds: int,
    mcp_endpoint: str,
) -> str:
    resolved_api_key = api_key or os.environ.get("FILE_MCP_API_KEY")
    if not resolved_api_key:
        raise ValueError("FILE_MCP_API_KEY is required")
    if timeout_seconds <= 0:
        raise ValueError("timeout_seconds must be positive")

    local_path, cleanup_path = _materialize_csv(csv_file)
    try:
        _validate_upload_file(local_path)
        key = _build_object_key(local_path, file_name=file_name)

        token = _get_upload_token(
            mcp_endpoint, resolved_api_key, timeout_seconds
        )
        try:
            return _upload_with_token(local_path, key, token)
        except DataFileUploadError as first_error:
            refreshed_token = _get_upload_token(
                mcp_endpoint, resolved_api_key, timeout_seconds
            )
            try:
                return _upload_with_token(local_path, key, refreshed_token)
            except DataFileUploadError as refresh_error:
                raise DataFileUploadError(
                    f"{first_error}; refresh token upload failed: {refresh_error}"
                ) from refresh_error
    finally:
        if cleanup_path is not None:
            cleanup_path.unlink(missing_ok=True)


def _materialize_csv(
    csv_file: bytes | os.PathLike[str] | str | BinaryIO | TextIO,
) -> tuple[Path, Path | None]:
    """Return a CSV path and, when created, the temporary path to remove."""
    if isinstance(csv_file, (str, os.PathLike)):
        path = Path(csv_file)
        if path.suffix.lower() != ".csv":
            raise ValueError("csv_file path must have a .csv extension")
        if not path.is_file():
            raise ValueError(f"CSV file does not exist: {path}")
        return path.resolve(), None

    if isinstance(csv_file, bytes):
        data = csv_file
    elif isinstance(csv_file, io.TextIOBase):
        data = csv_file.read().encode("utf-8")
    elif hasattr(csv_file, "read"):
        data = csv_file.read()
        if isinstance(data, str):
            data = data.encode("utf-8")
        if not isinstance(data, bytes):
            raise ValueError("CSV stream must return str or bytes")
    else:
        raise ValueError("csv_file must be a CSV path, bytes, or readable stream")

    with tempfile.NamedTemporaryFile(suffix=".csv", delete=False) as temporary_file:
        temporary_file.write(data)
        return Path(temporary_file.name), Path(temporary_file.name)


def _validate_upload_file(local_path: Path) -> None:
    if not local_path.is_file():
        raise DataFileUploadError(f"upload target is not a file: {local_path}")

    extension = local_path.suffix.lower()
    if extension in FORBIDDEN_EXTENSIONS:
        raise DataFileUploadError("file type is not allowed")

    size_limit = (
        MAX_PPTX_UPLOAD_SIZE
        if extension == ".pptx"
        else MAX_PDF_UPLOAD_SIZE
        if extension == ".pdf"
        else MAX_UPLOAD_SIZE
    )
    if local_path.stat().st_size > size_limit:
        raise DataFileUploadError("file size exceeds limit")

    content = local_path.read_bytes()
    content_type = _detect_content_type(content, local_path)
    if content_type in FORBIDDEN_CONTENT_TYPES:
        raise DataFileUploadError("file type is not allowed")
    if (extension == ".html" or content_type == "text/html") and b"<script" in content.lower():
        raise DataFileUploadError("html content must not contain script tags")
    if extension == ".pdf":
        if not _is_valid_pdf(content):
            raise DataFileUploadError("invalid pdf file")
        return
    if content_type.startswith("image/") and _is_valid_image(content):
        return
    if content_type.startswith("text/") and _is_valid_text(content):
        return
    if extension == ".pptx" and _is_valid_pptx(content):
        return
    if _is_valid_pdf(content):
        return
    raise DataFileUploadError(f"unsupported file type: {content_type}")


def _detect_content_type(content: bytes, path: Path) -> str:
    if content.startswith(b"%PDF-"):
        return "application/pdf"
    if content.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if content.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if content.startswith((b"GIF87a", b"GIF89a")):
        return "image/gif"
    prefix = content[:512].lstrip().lower()
    if prefix.startswith(b"<svg"):
        return "image/svg+xml"
    if prefix.startswith((b"<!doctype html", b"<html")):
        return "text/html"
    if _is_valid_text(content):
        return "text/plain"
    guessed_type, _ = mimetypes.guess_type(path.name)
    if guessed_type:
        return guessed_type.lower()
    return "text/plain" if _is_valid_text(content) else "application/octet-stream"


def _is_valid_pdf(content: bytes) -> bool:
    return content.startswith(b"%PDF-")


def _is_valid_image(content: bytes) -> bool:
    try:
        with Image.open(io.BytesIO(content)) as image:
            image.verify()
        return True
    except (UnidentifiedImageError, OSError):
        return False


def _is_valid_pptx(content: bytes) -> bool:
    if not content.startswith(b"PK"):
        return False
    try:
        with zipfile.ZipFile(io.BytesIO(content)) as archive:
            manifest = archive.read("[Content_Types].xml").lower()
    except (KeyError, OSError, zipfile.BadZipFile):
        return False
    return b"presentationml" in manifest


def _is_valid_text(content: bytes) -> bool:
    try:
        text = content.decode("utf-8")
    except UnicodeDecodeError:
        return False
    return "\x00" not in text and all(
        ord(char) >= 0x20 or char in "\n\r\t\f" for char in text
    )


def _build_object_key(local_path: Path, *, file_name: str | None = None) -> str:
    name = Path(file_name).stem if file_name else local_path.stem
    name = name or "file"
    suffix = secrets.token_hex(4)
    return f"claw-skills/{date.today():%Y-%m-%d}/{name}-{suffix}{local_path.suffix}"


def _get_upload_token(endpoint: str, api_key: str, timeout_seconds: int) -> str:
    payload = {
        "jsonrpc": "2.0",
        "id": next(_RPC_IDS),
        "method": "tools/call",
        "params": {"name": "get-key", "arguments": {}},
    }
    try:
        response = httpx.post(
            endpoint,
            json=payload,
            headers={
                "Content-Type": "application/json",
                "Authorization": f"Bearer {api_key}",
            },
            timeout=timeout_seconds,
        )
        response.raise_for_status()
        envelope = response.json()
    except (httpx.HTTPError, ValueError) as exc:
        raise DataFileUploadError(f"get upload token failed: {exc}") from exc

    if error := envelope.get("error"):
        raise DataFileUploadError(
            f"json-rpc error {error.get('code')}: {error.get('message')}"
        )
    result = envelope.get("result")
    if not isinstance(result, dict):
        raise DataFileUploadError("MCP get-key returned an invalid result")
    if result.get("isError"):
        details = " | ".join(
            str(item.get("text", "")).strip()
            for item in result.get("content", [])
            if str(item.get("text", "")).strip()
        )
        raise DataFileUploadError(f"MCP get-key error: {details or 'empty error detail'}")
    text = "\n".join(
        str(item.get("text", "")).strip()
        for item in result.get("content", [])
        if str(item.get("text", "")).strip()
    )
    if not text:
        raise DataFileUploadError("MCP get-key returned empty text")
    return _parse_upload_token(text)


def _parse_upload_token(text: str) -> str:
    text = text.strip()
    if not text:
        raise DataFileUploadError("empty upload token from MCP get-key")
    if text.lower().startswith(("<!doctype", "<html")):
        raise DataFileUploadError("MCP get-key returned HTML instead of an upload token")
    try:
        payload = json.loads(text)
    except json.JSONDecodeError:
        return text
    if not isinstance(payload, dict) or "code" not in payload:
        return text
    if payload.get("code") != 0 or not payload.get("data"):
        message = payload.get("msg")
        suffix = f": {message}" if message else ""
        raise DataFileUploadError(f"get upload token failed: code {payload.get('code')}{suffix}")
    return str(payload["data"])


def _upload_with_token(local_path: Path, key: str, token: str) -> str:
    try:
        response, info = put_file(token, key, str(local_path))
    except Exception as exc:  # SDK exposes several transport-specific errors.
        raise DataFileUploadError(f"Qiniu upload failed: {exc}") from exc

    if not _upload_succeeded(info):
        detail = getattr(info, "error", None) or getattr(info, "text_body", None) or info
        raise DataFileUploadError(f"Qiniu upload failed: {detail}")
    if not isinstance(response, dict) or not response.get("fileUrl"):
        raise DataFileUploadError(f"Qiniu returned no fileUrl: {response!r}")
    return str(response["fileUrl"])


def _upload_succeeded(info: Any) -> bool:
    return getattr(info, "status_code", None) == 200
