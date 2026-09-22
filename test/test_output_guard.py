"""Tests for base64/binary stdout detection in output_guard."""

from __future__ import annotations

import unittest

from output_guard import (
    STDOUT_SCAN_HEAD_CHARS,
    format_intercepted_binary_read_error,
    format_non_text_read_intercepted_error,
    format_non_utf8_text_read_intercepted_error,
    has_binary_magic,
    is_image_read_suffix,
    is_probably_base64_output,
    is_probably_binary_output,
    is_text_read_suffix,
    looks_like_base64_chunk,
    looks_like_binary_chunk,
    sanitize_message_file_parts,
    should_block_binary_read,
    should_intercept_base64_read,
    should_suppress_stdout,
    should_suppress_stdout_buffers,
    should_suppress_stdout_text,
)


def test_short_text_not_base64() -> None:
    assert not looks_like_base64_chunk("Chart saved to /tmp/chart.png\n")
    assert not is_probably_base64_output('{"fileUrl":"https://example.com/a.png"}')
    assert not should_suppress_stdout(
        chunk="Chart saved\n",
        accumulated="Chart saved\n",
    )


def test_png_chunk_detected() -> None:
    chunk = "iVBORw0KGgoAAAANSUhEUg" + ("A" * 80)
    assert looks_like_base64_chunk(chunk)
    assert is_probably_base64_output(chunk * 3)


def test_upload_json_not_detected() -> None:
    sample = (
        '{"key":"claw-skills/2026-05-20/chart.png","hash":"Ft7Iyrxlwph128E6xPSXi5g7hAPs",'
        '"fileUrl":"https://nfs.nxin.com/claw-skills/2026-05-20/chart.png","fsize":"58175"}'
    )
    assert not is_probably_base64_output(sample)
    assert not should_suppress_stdout(chunk=sample, accumulated=sample)


def test_elf_binary_chunk_detected() -> None:
    chunk = "\x7fELF" + ("\x00" * 10) + ("binary\xff\xfe" * 20)
    assert has_binary_magic(chunk)
    assert looks_like_binary_chunk(chunk)
    assert should_suppress_stdout(chunk=chunk, accumulated=chunk)


def test_binary_read_paths_blocked() -> None:
    assert should_block_binary_read("/tmp/chart.png")
    assert should_block_binary_read("/app/skills/upload/upload-bin")
    assert not should_block_binary_read("/skills/generate-charts-skills/SKILL.md")


def test_base64_read_intercept_excludes_images() -> None:
    assert is_image_read_suffix("/tmp/a.PNG")
    assert not is_image_read_suffix("/tmp/response.json")
    assert not should_intercept_base64_read("/tmp/chart.png")
    assert should_intercept_base64_read("/tmp/runtime/response.json")
    assert should_intercept_base64_read("/tmp/data.bin")
    msg = format_non_text_read_intercepted_error("/tmp/data.bin")
    assert "文件类型错误，已拦截请求" in msg
    assert "请勿再次" in msg


def test_text_suffix_non_utf8_uses_encoding_intercept_message() -> None:
    assert is_text_read_suffix("/tmp/runtime/response.json")
    assert is_text_read_suffix("/app/skills/sample/SKILL.md")
    assert not is_text_read_suffix("/tmp/data.bin")
    msg = format_non_utf8_text_read_intercepted_error("/tmp/runtime/response.json")
    assert "文件编码错误，已拦截请求" in msg
    assert "请勿再次" in msg
    assert "/tmp/runtime/response.json" in msg
    assert "文件编码错误" in format_intercepted_binary_read_error("/tmp/a.json")
    assert "文件类型错误" in format_intercepted_binary_read_error("/tmp/a.bin")


def test_sanitize_message_file_parts_replaces_file_block() -> None:
    from langchain_core.messages import ToolMessage

    message = ToolMessage(
        content_blocks=[
            {
                "type": "file",
                "base64": "AAAA",
                "mime_type": "application/json",
            }
        ],
        tool_call_id="call-1",
        name="read_file",
        additional_kwargs={"read_file_path": "/tmp/runtime/response.json"},
    )
    sanitized = sanitize_message_file_parts(message)
    assert isinstance(sanitized, ToolMessage)
    assert sanitized is not message
    assert isinstance(sanitized.content, str)
    assert "文件编码错误，已拦截请求" in sanitized.content
    assert "/tmp/runtime/response.json" in sanitized.content
    assert getattr(sanitized, "status", None) == "error"


def test_suppress_detects_png_magic_in_head_buffer() -> None:
    png_head = "iVBORw0KGgoAAAANSUhEUg" + ("A" * 200)
    tail = "x" * 50_000
    head_buf = png_head[:STDOUT_SCAN_HEAD_CHARS]
    assert not should_suppress_stdout(
        chunk="line\n",
        accumulated=head_buf,
        tail=tail[-100:],
    )
    assert should_suppress_stdout(
        chunk="line\n",
        accumulated=head_buf,
        tail=tail[-100:],
        scan_head=True,
    )
    assert should_suppress_stdout_text(png_head + tail)
    assert should_suppress_stdout_buffers(head_buf, tail[-100:])


def test_suppress_detects_late_base64_in_tail_window() -> None:
    line = '{"level":"info","msg":"tick"}\n'
    prefix = line * 800
    head_buf = prefix[:STDOUT_SCAN_HEAD_CHARS]
    tail_buf = prefix[-4000:]
    assert not should_suppress_stdout(
        chunk=line,
        accumulated=head_buf,
        tail=tail_buf,
    )
    base64_tail = "iVBORw0KGgoAAAANSUhEUg" + ("B" * 200)
    tail_with_blob = (prefix + base64_tail)[-4000:]
    assert should_suppress_stdout(
        chunk=base64_tail,
        accumulated=head_buf,
        tail=tail_with_blob,
    )
    assert should_suppress_stdout_text(prefix + base64_tail)


def test_suppress_skips_middle_of_large_plain_text() -> None:
    line = '{"level":"info","msg":"request done","path":"/api/chat"}\n'
    plain = line * 3000
    assert len(plain) > STDOUT_SCAN_HEAD_CHARS
    head_buf = plain[:STDOUT_SCAN_HEAD_CHARS]
    tail_buf = plain[-4000:]
    assert not should_suppress_stdout(
        chunk=line,
        accumulated=head_buf,
        tail=tail_buf,
    )
    assert not should_suppress_stdout(
        chunk=line,
        accumulated=head_buf,
        tail=tail_buf,
        scan_head=True,
        scan_tail=True,
    )
    assert not should_suppress_stdout_text(plain)


def test_hot_path_does_not_rescan_full_head() -> None:
    line = "AX :: line=00000 -- value=0 !!\n"
    head_buf = (line * 2000)[:STDOUT_SCAN_HEAD_CHARS]
    tail_buf = (line * 200)[-4000:]
    started = __import__("time").monotonic()
    for _ in range(3000):
        assert not should_suppress_stdout(
            chunk=line,
            accumulated=head_buf,
            tail=tail_buf,
        )
    elapsed = __import__("time").monotonic() - started
    assert elapsed < 1.0, f"chunk-only scan too slow: {elapsed:.3f}s"


class TestStdoutWindowScan(unittest.TestCase):
    def test_png_magic_in_head_buffer(self) -> None:
        test_suppress_detects_png_magic_in_head_buffer()

    def test_late_base64_in_tail_window(self) -> None:
        test_suppress_detects_late_base64_in_tail_window()

    def test_skips_middle_of_large_plain_text(self) -> None:
        test_suppress_skips_middle_of_large_plain_text()

    def test_hot_path_does_not_rescan_full_head(self) -> None:
        test_hot_path_does_not_rescan_full_head()


def main() -> int:
    test_short_text_not_base64()
    test_png_chunk_detected()
    test_upload_json_not_detected()
    test_elf_binary_chunk_detected()
    test_binary_read_paths_blocked()
    test_base64_read_intercept_excludes_images()
    test_text_suffix_non_utf8_uses_encoding_intercept_message()
    test_suppress_detects_png_magic_in_head_buffer()
    test_suppress_detects_late_base64_in_tail_window()
    test_suppress_skips_middle_of_large_plain_text()
    test_hot_path_does_not_rescan_full_head()
    test_sanitize_message_file_parts_replaces_file_block()
    print("all output_guard tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
