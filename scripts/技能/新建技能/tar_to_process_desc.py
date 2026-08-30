#!/usr/bin/env python3
"""将技能 tar 包转为 process_desc（Base64）与 instruction（截取 tar 前部 SKILL.md 正文）。"""

import argparse
import base64
from pathlib import Path

DEFAULT_INPUT = Path(__file__).resolve().parent / "技能文件"
DEFAULT_OUTPUT = DEFAULT_INPUT / "out"
PAX_HEADER_MARKER = "././@PaxHeader"


def convert_tar(tar_path: Path) -> str:
    return base64.b64encode(tar_path.read_bytes()).decode("ascii")


def extract_instruction(tar_bytes: bytes) -> str:
    """从 tar 原始字节前部截取 SKILL.md 文本（与后端 PaxHeader 分界逻辑一致）。"""
    raw = tar_bytes.decode("utf-8", errors="replace")
    start = raw.find("---\nname:")
    if start < 0:
        start = raw.find("---\r\nname:")
    if start < 0:
        start = raw.find("---")
    if start < 0:
        return ""

    end = len(raw)
    pax = raw.find(PAX_HEADER_MARKER, start)
    if pax >= 0:
        end = min(end, pax)
    nul = raw.find("\0", start)
    if nul >= 0:
        end = min(end, nul)

    return raw[start:end].strip()


def strip_frontmatter(skill_md: str) -> str:
    text = skill_md.strip()
    if not text.startswith("---"):
        return text
    second = text.find("---", 3)
    if second < 0:
        return text
    return text[second + 3 :].strip()


def main() -> None:
    parser = argparse.ArgumentParser(description="tar -> process_desc + instruction")
    parser.add_argument(
        "-i",
        "--input",
        type=Path,
        default=DEFAULT_INPUT,
        help=f"tar 目录，默认 {DEFAULT_INPUT}",
    )
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=DEFAULT_OUTPUT,
        help=f"输出目录，默认 {DEFAULT_OUTPUT}",
    )
    parser.add_argument(
        "--keep-frontmatter",
        action="store_true",
        help="instruction 保留 YAML frontmatter，默认只输出正文",
    )
    args = parser.parse_args()

    input_dir: Path = args.input
    output_dir: Path = args.output
    if not input_dir.is_dir():
        raise SystemExit(f"输入目录不存在: {input_dir}")

    output_dir.mkdir(parents=True, exist_ok=True)
    tar_files = sorted(input_dir.glob("*.tar"))
    if not tar_files:
        raise SystemExit(f"未找到 tar 文件: {input_dir}")

    for tar_path in tar_files:
        tar_bytes = tar_path.read_bytes()
        stem = tar_path.stem

        process_desc = convert_tar(tar_path)
        process_desc_path = output_dir / f"{stem}.process_desc.txt"
        process_desc_path.write_text(process_desc, encoding="utf-8")

        skill_md = extract_instruction(tar_bytes)
        instruction = skill_md if args.keep_frontmatter else strip_frontmatter(skill_md)
        instruction_path = output_dir / f"{stem}.instruction.txt"
        instruction_path.write_text(instruction, encoding="utf-8")

        print(
            f"{tar_path.name} -> {process_desc_path.name} ({len(process_desc)} chars), "
            f"{instruction_path.name} ({len(instruction)} chars)"
        )


if __name__ == "__main__":
    main()
