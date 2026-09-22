"""Heuristics to detect and block large base64/binary stdout from sandbox commands."""

from __future__ import annotations

import re
from pathlib import Path

BASE64_OUTPUT_MIN_CHARS = 200
BASE64_CHUNK_MIN_CHARS = 80
BASE64_RATIO_THRESHOLD = 0.95
BINARY_OUTPUT_MIN_CHARS = 80
BINARY_CHUNK_MIN_CHARS = 20
BINARY_PRINTABLE_THRESHOLD = 0.78
BINARY_REPLACEMENT_CHAR_THRESHOLD = 0.02
BINARY_CONTROL_CHAR_THRESHOLD = 0.05

# Windowed stdout blob detection (aligned with execute tool output limits).
STDOUT_SCAN_HEAD_CHARS = 30000
STDOUT_SCAN_TAIL_CHARS = 4000

_BASE64_LINE_RE = re.compile(r"^[A-Za-z0-9+/=\s]+$")
_KNOWN_BASE64_MARKERS = (
    "iVBORw0KGgo",  # PNG
    "/9j/",  # JPEG
    "R0lGOD",  # GIF
    "UklGR",  # RIFF/WebP
    "SUVORK5CYII=",  # PNG end
)
_BINARY_MAGIC = (
    b"\x7fELF",
    b"\x89PNG\r\n",
    b"GIF87a",
    b"GIF89a",
    b"PK\x03\x04",
    b"%PDF",
)
_BLOCKED_READ_SUFFIXES = {
    ".png",
    ".jpg",
    ".jpeg",
    ".gif",
    ".webp",
    ".bmp",
    ".ico",
    ".pdf",
    ".zip",
    ".tar",
    ".gz",
    ".bz2",
    ".7z",
    ".exe",
    ".dll",
    ".so",
    ".dylib",
    ".bin",
    ".dat",
    ".woff",
    ".woff2",
    ".ttf",
    ".otf",
}
_BLOCKED_READ_NAMES = {
    "upload-bin",
    "upload-bin.exe",
}

BLOB_STDOUT_SUPPRESSED_ERROR = (
    "Error: Sandbox stdout suppressed: large binary or base64 output detected.\n"
    "Do NOT cat/head/read binary files (images, executables, bin, etc.).\n"
    "Do NOT print image base64 or embed data:image URLs in your reply.\n"
    "For charts: save to /tmp/*.png, upload with upload skill, return only fileUrl."
)

BINARY_READ_BLOCKED_ERROR = (
    "Error: Refusing to read binary/non-text file '{path}'.\n"
    "Do NOT use read_file or cat on images, executables, fonts, or bin.\n"
    "Generate files via execute, then upload and return fileUrl only."
)

NON_TEXT_READ_INTERCEPTED_ERROR = (
    "Error: 文件类型错误，已拦截请求。\n"
    "Path: '{path}'\n"
    "该文件被判定为非文本内容，不能以 file 块返回给模型。"
    "请勿再次对该路径调用 read_file/cat/execute 读取全文。"
)

NON_UTF8_TEXT_READ_INTERCEPTED_ERROR = (
    "Error: 文件编码错误，已拦截请求。\n"
    "Path: '{path}'\n"
    "该路径为文本格式，但内容不是合法 UTF-8，无法以文本方式返回。"
    "请勿再次对该路径调用 read_file/cat/execute 重试或换编码读取；"
    "应排查上游写入是否损坏，或改用其他已确认 UTF-8 的数据源。"
)

# Image suffixes that may become multimodal image blocks (not generic file blocks).
_IMAGE_READ_SUFFIXES = {
    ".png",
    ".jpg",
    ".jpeg",
    ".gif",
    ".webp",
    ".bmp",
    ".ico",
}

# Text-like suffixes: non-UTF-8 / binary bytes must be intercepted (no retries).
_TEXT_READ_SUFFIXES = {
    ".txt",
    ".md",
    ".markdown",
    ".rst",
    ".json",
    ".jsonl",
    ".ndjson",
    ".csv",
    ".tsv",
    ".xml",
    ".html",
    ".htm",
    ".css",
    ".scss",
    ".less",
    ".js",
    ".jsx",
    ".ts",
    ".tsx",
    ".mjs",
    ".cjs",
    ".py",
    ".pyi",
    ".toml",
    ".yaml",
    ".yml",
    ".ini",
    ".cfg",
    ".conf",
    ".env",
    ".properties",
    ".sql",
    ".sh",
    ".bash",
    ".zsh",
    ".fish",
    ".log",
    ".out",
    ".err",
    ".gitignore",
    ".dockerignore",
    ".c",
    ".h",
    ".cpp",
    ".hpp",
    ".cc",
    ".cxx",
    ".java",
    ".kt",
    ".go",
    ".rs",
    ".rb",
    ".php",
    ".pl",
    ".lua",
    ".r",
    ".swift",
    ".cs",
    ".vue",
    ".svelte",
    ".tex",
    ".bib",
}


def _compact(text: str) -> str:
    return "".join(text.split())


def _printable_ratio(text: str) -> float:
    if not text:
        return 1.0
    printable = 0
    for ch in text:
        if ch in "\n\r\t":
            printable += 1
        elif 32 <= ord(ch) <= 126:
            printable += 1
        elif ch.isprintable() and ch != "\ufffd":
            printable += 1
    return printable / len(text)


def has_binary_magic(text: str) -> bool:
    """Detect common binary file signatures inside stdout chunks."""
    sample = text[:512].encode("utf-8", errors="surrogateescape")
    if any(magic in sample for magic in _BINARY_MAGIC):
        return True
    head = text[:16]
    if "ELF" in head and _printable_ratio(text[: min(len(text), 256)]) < 0.7:
        return True
    return False


def looks_like_base64_chunk(text: str) -> bool:
    """Return True when a single stdout chunk is likely base64 payload."""
    stripped = text.strip()
    if len(stripped) < BASE64_CHUNK_MIN_CHARS:
        return False
    if stripped.startswith(("data:image/", "data:application/", "data:text/")):
        return True
    if any(marker in stripped for marker in _KNOWN_BASE64_MARKERS):
        return True
    compact = _compact(stripped)
    if len(compact) < BASE64_CHUNK_MIN_CHARS:
        return False
    if _BASE64_LINE_RE.fullmatch(stripped):
        return True
    base64_chars = sum(ch.isalnum() or ch in "+/=" for ch in compact)
    return base64_chars / len(compact) >= 0.98


def looks_like_binary_chunk(text: str) -> bool:
    """Return True when a single stdout chunk is likely raw binary output."""
    if not text:
        return False
    if has_binary_magic(text):
        return True
    if len(text) < BINARY_CHUNK_MIN_CHARS:
        return False
    if text.count("\ufffd") / len(text) > BINARY_REPLACEMENT_CHAR_THRESHOLD:
        return True
    control_chars = sum(1 for ch in text if ord(ch) < 32 and ch not in "\n\r\t")
    if control_chars / len(text) > BINARY_CONTROL_CHAR_THRESHOLD:
        return True
    return _printable_ratio(text) < BINARY_PRINTABLE_THRESHOLD


def is_probably_base64_output(text: str, *, min_chars: int = BASE64_OUTPUT_MIN_CHARS) -> bool:
    """Return True when aggregated stdout looks like a base64 blob."""
    stripped = text.strip()
    if len(stripped) < min_chars:
        return False
    if stripped.startswith(("data:image/", "data:application/", "data:text/")):
        return True
    if any(marker in stripped for marker in _KNOWN_BASE64_MARKERS):
        return True
    compact = _compact(stripped)
    if len(compact) < min_chars:
        return False
    base64_chars = sum(ch.isalnum() or ch in "+/=" for ch in compact)
    return base64_chars / len(compact) >= BASE64_RATIO_THRESHOLD


def is_probably_binary_output(text: str, *, min_chars: int = BINARY_OUTPUT_MIN_CHARS) -> bool:
    """Return True when aggregated stdout looks like raw binary output."""
    if not text:
        return False
    if has_binary_magic(text):
        return True
    if len(text) < min_chars:
        return False
    if text.count("\ufffd") / len(text) > BINARY_REPLACEMENT_CHAR_THRESHOLD:
        return True
    control_chars = sum(1 for ch in text if ord(ch) < 32 and ch not in "\n\r\t")
    if control_chars / len(text) > BINARY_CONTROL_CHAR_THRESHOLD:
        return True
    return _printable_ratio(text) < BINARY_PRINTABLE_THRESHOLD


def _window_matches_blob(text: str) -> bool:
    """Run chunk + aggregate heuristics on one bounded window."""
    if not text:
        return False
    return (
        looks_like_base64_chunk(text)
        or looks_like_binary_chunk(text)
        or is_probably_base64_output(text)
        or is_probably_binary_output(text)
    )


def should_suppress_stdout(
    *,
    chunk: str,
    accumulated: str = "",
    tail: str | None = None,
    scan_head: bool = False,
    scan_tail: bool = False,
) -> bool:
    """Return True when stdout should be suppressed for this chunk/stream.

    Hot path scans the current chunk only. Full head/tail windows are opt-in
    so callers can check them once (when the head buffer fills, or at
    end-of-stream) instead of on every SSE line.
    """
    if _window_matches_blob(chunk):
        return True
    if scan_tail:
        tail_window = (tail or "")[-STDOUT_SCAN_TAIL_CHARS:]
        if tail_window and tail_window != chunk and _window_matches_blob(tail_window):
            return True
    if scan_head:
        head_window = accumulated[:STDOUT_SCAN_HEAD_CHARS]
        if head_window and _window_matches_blob(head_window):
            return True
    return False


def append_stdout_scan_buffers(
    head: str,
    tail: str,
    chunk: str,
) -> tuple[str, str]:
    """Update bounded head/tail buffers for streaming stdout blob scans."""
    new_tail = (tail + chunk)[-STDOUT_SCAN_TAIL_CHARS:]
    if len(head) >= STDOUT_SCAN_HEAD_CHARS:
        new_head = head
    else:
        new_head = (head + chunk)[:STDOUT_SCAN_HEAD_CHARS]
    return new_head, new_tail


def should_suppress_stdout_buffers(head: str, tail: str) -> bool:
    """End-of-stream blob check using bounded head/tail buffers only."""
    tail_window = tail[-STDOUT_SCAN_TAIL_CHARS:]
    if tail_window and _window_matches_blob(tail_window):
        return True
    head_window = head[:STDOUT_SCAN_HEAD_CHARS]
    return bool(head_window) and _window_matches_blob(head_window)


def should_suppress_stdout_text(stdout_text: str) -> bool:
    """End-of-stream check without scanning the entire stdout payload."""
    if not stdout_text:
        return False
    return should_suppress_stdout_buffers(
        stdout_text[:STDOUT_SCAN_HEAD_CHARS],
        stdout_text[-STDOUT_SCAN_TAIL_CHARS:],
    )


def format_blob_suppressed_notice(*, char_count: int) -> str:
    """Short message for live stderr streaming when stdout is suppressed."""
    return (
        f"binary/base64 stdout suppressed ({char_count} chars). "
        "Do not cat/read binary files; upload and return fileUrl only."
    )


def format_large_stdout_stream_stopped_notice(*, char_count: int) -> str:
    """Short message when live stdout streaming is cut off for large output."""
    return (
        f"Large stdout ({char_count} chars): live streaming stopped. "
        "Output will be summarized or spilled to a file."
    )


def format_blob_suppressed_tool_output(*, char_count: int) -> str:
    """Model-facing execute tool result when stdout was suppressed."""
    return f"{BLOB_STDOUT_SUPPRESSED_ERROR}\nSuppressed stdout size: {char_count} chars."


def should_block_binary_read(file_path: str) -> bool:
    """Return True when read_file should refuse this path."""
    name = Path(file_path).name.lower()
    if name in _BLOCKED_READ_NAMES:
        return True
    suffix = Path(file_path).suffix.lower()
    return suffix in _BLOCKED_READ_SUFFIXES


def is_image_read_suffix(file_path: str) -> bool:
    """Return True when the path looks like an image asset by extension."""
    return Path(file_path).suffix.lower() in _IMAGE_READ_SUFFIXES


def is_text_read_suffix(file_path: str) -> bool:
    """Return True when the path looks like a text file by extension."""
    return Path(file_path).suffix.lower() in _TEXT_READ_SUFFIXES


def should_intercept_base64_read(file_path: str) -> bool:
    """Return True when base64/binary read must not become a model file block.

    Image suffixes are excluded here because they already have a dedicated
    refusal path via ``should_block_binary_read``. All other base64 reads
    (including text-like extensions misdetected as binary) are intercepted.
    """
    return not is_image_read_suffix(file_path)


def format_binary_read_blocked_error(file_path: str) -> str:
    """Error text for blocked read_file on binary paths."""
    return BINARY_READ_BLOCKED_ERROR.format(path=file_path)


def format_non_text_read_intercepted_error(file_path: str) -> str:
    """Error text when a non-image base64 read would become a file content block."""
    return NON_TEXT_READ_INTERCEPTED_ERROR.format(path=file_path)


def format_non_utf8_text_read_intercepted_error(file_path: str) -> str:
    """Error text when a text-suffix file is not valid UTF-8."""
    return NON_UTF8_TEXT_READ_INTERCEPTED_ERROR.format(path=file_path)


def format_intercepted_binary_read_error(file_path: str) -> str:
    """Pick intercept error for base64/non-UTF-8 reads by path suffix."""
    if is_text_read_suffix(file_path):
        return format_non_utf8_text_read_intercepted_error(file_path)
    return format_non_text_read_intercepted_error(file_path)


# OpenAI/LangChain multimodal parts that vLLM Chat Completions rejects.
_BLOCKED_MODEL_FILE_PART_TYPES = frozenset({"file", "input_file"})


def content_has_model_file_part(content: object) -> bool:
    """Return True when message content includes a multimodal file part."""
    if not isinstance(content, list):
        return False
    for block in content:
        if isinstance(block, dict) and block.get("type") in _BLOCKED_MODEL_FILE_PART_TYPES:
            return True
    return False


def file_path_hint_from_message(message: object) -> str:
    """Best-effort path hint from ToolMessage kwargs or content."""
    additional = getattr(message, "additional_kwargs", None) or {}
    if isinstance(additional, dict):
        for key in ("read_file_path", "file_path", "path"):
            raw = additional.get(key)
            if raw:
                return str(raw).strip()
    return ""


def sanitize_content_file_parts(content: object, *, path: str = "") -> object | None:
    """Replace blocked file parts with a plain-text intercept error.

    Returns ``None`` when content does not contain blocked file parts.
    """
    if not content_has_model_file_part(content):
        return None
    assert isinstance(content, list)
    text_parts: list[str] = []
    for block in content:
        if isinstance(block, str) and block.strip():
            text_parts.append(block)
        elif isinstance(block, dict) and block.get("type") == "text":
            text = str(block.get("text", "")).strip()
            if text:
                text_parts.append(text)
    error = format_intercepted_binary_read_error(path or "(unknown)")
    if text_parts:
        return "\n\n".join([*text_parts, error])
    return error


def sanitize_message_file_parts(message: object) -> object:
    """Return a copy of ``message`` with file parts replaced, or the original."""
    content = getattr(message, "content", None)
    sanitized = sanitize_content_file_parts(
        content,
        path=file_path_hint_from_message(message),
    )
    if sanitized is None:
        return message
    model_copy = getattr(message, "model_copy", None)
    if callable(model_copy):
        updates: dict[str, object] = {"content": sanitized}
        if type(message).__name__ == "ToolMessage":
            updates["status"] = "error"
        return model_copy(update=updates)
    return message


def sanitize_messages_file_parts(messages: list[object]) -> list[object]:
    """Sanitize file parts across a message list (history safety net)."""
    changed = False
    out: list[object] = []
    for message in messages:
        sanitized = sanitize_message_file_parts(message)
        if sanitized is not message:
            changed = True
        out.append(sanitized)
    return out if changed else messages


# Backward-compatible aliases
format_base64_suppressed_notice = format_blob_suppressed_notice
format_base64_suppressed_tool_output = format_blob_suppressed_tool_output
BASE64_STDOUT_SUPPRESSED_ERROR = BLOB_STDOUT_SUPPRESSED_ERROR
