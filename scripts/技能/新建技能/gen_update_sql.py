#!/usr/bin/env python3
"""根据 out 目录下的 process_desc / instruction 生成按 english_name 更新的 SQL。"""

import argparse
import re
import tarfile
from pathlib import Path

DEFAULT_OUT = Path(__file__).resolve().parent / "技能文件" / "out"


def sql_escape(value: str) -> str:
    return value.replace("\\", "\\\\").replace("'", "''")


def read_skill_md_from_tar(tar_path: Path) -> str:
    with tarfile.open(tar_path, "r") as tar:
        for member in tar.getmembers():
            if member.isfile() and member.name.rstrip("/").endswith("SKILL.md"):
                extracted = tar.extractfile(member)
                if extracted is None:
                    continue
                return extracted.read().decode("utf-8")
    return ""


def extract_skill_md_description(skill_md: str) -> str:
    match = re.search(
        r"^---\s*\n.*?^description:\s*(.+?)\s*$",
        skill_md,
        flags=re.MULTILINE | re.DOTALL,
    )
    if not match:
        return ""
    val = match.group(1).strip()
    if (val.startswith('"') and val.endswith('"')) or (
        val.startswith("'") and val.endswith("'")
    ):
        val = val[1:-1]
    return val


def build_update_sql(english_name: str, process_desc: str, instruction: str, skill_md_desc: str) -> str:
    return f"""UPDATE function_detail
SET instruction = '{sql_escape(instruction)}'
WHERE english_name = '{english_name}';

UPDATE function_property fp
INNER JOIN function_detail fd ON fd.id = fp.function_id
SET fp.process_desc = '{sql_escape(process_desc)}',
    fp.skill_md_description = '{sql_escape(skill_md_desc)}'
WHERE fd.english_name = '{english_name}';
"""


def build_sql(english_name: str, process_desc: str, instruction: str, skill_md_desc: str) -> str:
    return f"""-- [2026-06-30] 按 english_name 更新 {english_name}
-- 更新范围：
--   function_detail.instruction
--   function_property.process_desc
--   function_property.skill_md_description（从 SKILL.md frontmatter 解析）

-- 执行前确认
SELECT fd.id, fd.code, fd.english_name, fd.name, fd.state, fd.create_state,
       CHAR_LENGTH(fd.instruction) AS instruction_len,
       CHAR_LENGTH(fp.process_desc) AS process_desc_len,
       fp.skill_md_description
FROM function_detail fd
LEFT JOIN function_property fp ON fp.function_id = fd.id
WHERE fd.english_name = '{english_name}';

-- 1/2 更新 instruction（function_detail）
UPDATE function_detail
SET instruction = '{sql_escape(instruction)}'
WHERE english_name = '{english_name}';

-- 2/2 更新 process_desc（function_property）
UPDATE function_property fp
INNER JOIN function_detail fd ON fd.id = fp.function_id
SET fp.process_desc = '{sql_escape(process_desc)}',
    fp.skill_md_description = '{sql_escape(skill_md_desc)}'
WHERE fd.english_name = '{english_name}';

-- 执行后校验
SELECT fd.id, fd.english_name,
       CHAR_LENGTH(fd.instruction) AS instruction_len,
       CHAR_LENGTH(fp.process_desc) AS process_desc_len,
       fp.skill_md_description
FROM function_detail fd
INNER JOIN function_property fp ON fp.function_id = fd.id
WHERE fd.english_name = '{english_name}';
"""


def load_skill_data(english_name: str, out_dir: Path, tar_dir: Path) -> tuple[str, str, str, str]:
    process_desc_path = out_dir / f"{english_name}.process_desc.txt"
    instruction_path = out_dir / f"{english_name}.instruction.txt"
    tar_path = tar_dir / f"{english_name}.tar"
    if not process_desc_path.is_file():
        raise SystemExit(f"缺少文件: {process_desc_path}")
    if not instruction_path.is_file():
        raise SystemExit(f"缺少文件: {instruction_path}")

    process_desc = process_desc_path.read_text(encoding="utf-8")
    instruction = instruction_path.read_text(encoding="utf-8")
    skill_md = read_skill_md_from_tar(tar_path) if tar_path.is_file() else ""
    skill_md_desc = extract_skill_md_description(skill_md)
    return process_desc, instruction, skill_md_desc, english_name


def generate_one(
    english_name: str,
    out_dir: Path,
    tar_dir: Path,
) -> Path:
    process_desc, instruction, skill_md_desc, name = load_skill_data(
        english_name, out_dir, tar_dir
    )

    sql_path = out_dir / f"{name}.update.sql"
    sql_path.write_text(
        build_sql(name, process_desc, instruction, skill_md_desc),
        encoding="utf-8",
    )
    print(
        f"{name}: instruction={len(instruction)}, "
        f"process_desc={len(process_desc)} -> {sql_path.name}"
    )
    return sql_path


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "english_name",
        nargs="?",
        help="技能英文名，如 open-knowledge-retrieve；与 --all 二选一",
    )
    parser.add_argument(
        "--all",
        action="store_true",
        help="为 out 目录下全部 *.process_desc.txt 生成 SQL，并合并为 all.update.sql",
    )
    parser.add_argument("-o", "--output-dir", type=Path, default=DEFAULT_OUT)
    parser.add_argument(
        "-t",
        "--tar-dir",
        type=Path,
        default=DEFAULT_OUT.parent,
        help="原始 tar 目录，用于解析 skill_md_description",
    )
    args = parser.parse_args()

    out_dir: Path = args.output_dir
    tar_dir: Path = args.tar_dir

    if args.all:
        names = sorted(
            p.name[: -len(".process_desc.txt")]
            for p in out_dir.glob("*.process_desc.txt")
        )
        if not names:
            raise SystemExit(f"未找到 process_desc 文件: {out_dir}")
        parts: list[str] = []
        for name in names:
            process_desc, instruction, skill_md_desc, _ = load_skill_data(
                name, out_dir, tar_dir
            )
            generate_one(name, out_dir, tar_dir)
            parts.append(
                f"-- {name}\n"
                + build_update_sql(name, process_desc, instruction, skill_md_desc)
            )
        all_path = out_dir / "all.update.sql"
        all_path.write_text("\n\n".join(parts), encoding="utf-8")
        print(f"已合并: {all_path}")
        return

    if not args.english_name:
        raise SystemExit("请指定 english_name，或使用 --all")

    generate_one(args.english_name, out_dir, tar_dir)


if __name__ == "__main__":
    main()
