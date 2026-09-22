"""Tests for DataHub skill-meta.json driven skill generation."""

from __future__ import annotations

import importlib.util
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[1]
SCRIPTS_DIR = PROJECT_ROOT / "skills" / "skill-datahub-creator" / "scripts"

SAMPLE_META = {
    "code": "datahub-test-code-001",
    "description": "获取场生产班组",
    "ownerType": 2,
    "name": "get-farm-production-team",
    "userId": 1787394,
    "instruction": (
        "## 技能信息\n@{技能描述}：查询生产班组\n@{技能触发词}：查询生产班组\n\n"
        "## 执行步骤\n@{获取生产班组}：查询数据\n\n"
        "## 分析步骤\n查询数据并回答\n\n"
        "## 输出要求\n- 分析结果以报告形式呈现"
    ),
    "dataset_meta_list": [
        {
            "type": 1,
            "external_id": "62c9235525863d0ebe04b629",
            "name": "获取生产班组",
            "caption": "",
            "description": "",
            "summary": "获取生产班组",
            "is_async": 0,
            "parameters": {
                "in_parameters": [],
                "out_parameters": [
                    {
                        "name": "marketID",
                        "display_name": "班组ID",
                        "type": "string",
                        "description": "",
                    },
                ],
            },
            "url": "https://ed.t.nxin.com/proxy/62c9235525863d0ebe04b629",
            "method": "POST",
            "content_type": "application/json",
        },
    ],
    "skill_meta_list": [],
}


def _load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Cannot load module: {path}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


class TestCreateSkillDatahub(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        if str(SCRIPTS_DIR) not in sys.path:
            sys.path.insert(0, str(SCRIPTS_DIR))
        cls.meta_parser = _load_module(
            "datahub_meta_parser",
            SCRIPTS_DIR / "meta_parser.py",
        )
        cls.create_skill = _load_module(
            "datahub_create_skill",
            SCRIPTS_DIR / "create_skill.py",
        )
        cls.query_script_gen = _load_module(
            "datahub_query_script",
            SCRIPTS_DIR / "generators" / "query_script.py",
        )
        cls.skill_md_gen = _load_module(
            "datahub_skill_md",
            SCRIPTS_DIR / "generators" / "skill_md.py",
        )

    def _write_meta(self, directory: Path, **overrides: object) -> Path:
        payload = {**SAMPLE_META, **overrides}
        meta_path = directory / "skill-meta.json"
        meta_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
        return meta_path

    def test_load_skill_meta_requires_external_id(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(
                Path(tmp),
                dataset_meta_list=[
                    {
                        "name": "missing-id",
                        "summary": "test",
                    },
                ],
            )
            with self.assertRaisesRegex(ValueError, "external_id"):
                self.meta_parser.load_skill_meta(meta_path)

    def test_load_skill_meta_maps_external_id(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(Path(tmp))
            skill = self.meta_parser.load_skill_meta(meta_path)
            self.assertEqual(skill.name, "get-farm-production-team")
            self.assertEqual(skill.code, "datahub-test-code-001")
            self.assertEqual(len(skill.datasets), 1)
            self.assertEqual(skill.datasets[0].external_id, "62c9235525863d0ebe04b629")
            self.assertEqual(skill.datasets[0].name, "获取生产班组")

    def test_generate_query_script_contains_datahub_fields(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(Path(tmp))
            skill = self.meta_parser.load_skill_meta(meta_path)
            source = self.query_script_gen.generate_query_script(skill, skill.datasets[0])

        self.assertIn("62c9235525863d0ebe04b629", source)
        self.assertIn("DATASET_ID", source)
        self.assertIn("conversation_id", source)
        self.assertIn('"session_id": session_id', source)
        self.assertIn("--query", source)
        self.assertIn("BooleanOptionalAction", source)
        self.assertIn("--explain-fields", source)
        self.assertIn("DEFAULT_DATAHUB_QUERY_URL", source)
        self.assertIn("DATAHUB_QUERY_URL", source)
        self.assertIn("https://ed.nxin.com/datahub/query", source)
        self.assertIn('"skill-request-proxy"', source)
        self.assertIn("OUTPUT_DIRECT_MAX_BYTES", source)
        self.assertIn("_format_field_lines", source)
        self.assertIn('import csv', source)
        self.assertIn("_build_csv_meta", source)
        self.assertIn("_cell_has_data", source)
        self.assertIn("_column_has_data", source)
        self.assertIn("_csv_columns", source)
        self.assertIn("_write_result_csv", source)
        self.assertIn("_upload_csv", source)
        self.assertIn("/app/skills/upload/upload-bin", source)
        self.assertIn('"local_path": str(csv_path)', source)
        self.assertIn('"csv_path": csv_rel_path', source)
        self.assertNotIn('"data": rows', source)
        self.assertNotIn('"pageInfo": page_info', source)
        self.assertIn('_emit_success_payload(result, output_file)', source)
        self.assertIn('inner.get("value")', source)
        self.assertNotIn('rows = inner.get("data")', source)
        self.assertNotIn("out_parameters", source)

    def test_csv_columns_keeps_only_columns_with_data(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(Path(tmp))
            skill = self.meta_parser.load_skill_meta(meta_path)
            source = self.query_script_gen.generate_query_script(skill, skill.datasets[0])

        start = source.index("def _cell_has_data")
        end = source.index("def _format_cell_value")
        namespace: dict = {}
        exec(source[start:end], namespace)  # noqa: S102

        fields = [
            {"name": "skuId", "text": "商品ID"},
            {"name": "emptyCol", "text": "空列"},
            {"name": "blankCol", "text": "空白列"},
            {"name": "name", "text": "名称"},
        ]
        rows = [
            {"skuId": "1001", "emptyCol": None, "blankCol": "", "name": "常购A", "extra": ""},
            {"skuId": "1002", "emptyCol": None, "blankCol": "  ", "name": "常购B", "extra": "有值"},
        ]
        columns = namespace["_csv_columns"](fields, rows)
        self.assertEqual(
            columns,
            [
                ("skuId", "商品ID"),
                ("name", "名称"),
                ("extra", "extra"),
            ],
        )
        self.assertEqual(namespace["_csv_columns"](fields, []), [])

    def test_generate_skill_md_has_no_return_fields_table(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(Path(tmp))
            skill = self.meta_parser.load_skill_meta(meta_path)
            md_text = self.skill_md_gen.generate_skill_md(skill)

        self.assertIn("name: get-farm-production-team", md_text)
        self.assertIn("## 操作步骤", md_text)
        self.assertIn("--query", md_text)
        self.assertIn("conversation_id", md_text)
        self.assertIn("62c9235525863d0ebe04b629", md_text)
        self.assertIn("--no-explain-fields", md_text)
        self.assertIn("csv_path", md_text)
        self.assertIn("local_path", md_text)
        self.assertIn("须按「CSV 读法」读取", md_text)
        self.assertIn("## CSV 读法", md_text)
        self.assertIn("跳过第 1 行", md_text)
        self.assertIn("pageInfo", md_text)
        self.assertIn("数据日期,场区,存栏数", md_text)
        self.assertIn("禁止 `csv.DictReader`", md_text)
        self.assertIn("data_trace", md_text)
        self.assertIn(
            "月末 vs 月初变动<data_trace>2026-05-14/report-a1b2c3d4.csv,0.2.3.4</data_trace>",
            md_text,
        )
        self.assertIn("col_indices", md_text)
        self.assertIn("禁止", md_text)
        self.assertIn("不要增加额外的推断信息", md_text)
        self.assertNotIn("#### 返回字段", md_text)
        self.assertNotIn("marketID", md_text)
        self.assertIn("运行时响应 `fields`", md_text)
        # 默认「查询数据」且 in_parameters 无 display_name 时不写入查询要求
        self.assertNotIn("#### 查询要求", md_text)

    def test_generate_skill_md_default_annotation_lists_in_param_display_names(
        self,
    ) -> None:
        dataset = {
            **SAMPLE_META["dataset_meta_list"][0],
            "parameters": {
                "in_parameters": [
                    {
                        "name": "boId",
                        "display_name": "登录用户ID",
                        "type": "String",
                        "location": "body",
                        "required": True,
                    },
                    {
                        "name": "beginDate",
                        "display_name": "开始日期",
                        "type": "String",
                        "location": "body",
                        "required": False,
                    },
                    {
                        "name": "skipMe",
                        "display_name": "",
                        "type": "String",
                        "location": "body",
                        "required": False,
                    },
                ],
                "out_parameters": [],
            },
        }
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(
                Path(tmp),
                dataset_meta_list=[dataset],
            )
            skill = self.meta_parser.load_skill_meta(meta_path)
            self.assertEqual(
                skill.datasets[0].in_parameter_display_names,
                ["登录用户ID", "开始日期"],
            )
            md_text = self.skill_md_gen.generate_skill_md(skill)

        self.assertIn("#### 查询要求", md_text)
        self.assertIn("- 查询参数：登录用户ID、开始日期", md_text)
        self.assertNotIn("skipMe", md_text)

    def test_generate_skill_md_keeps_business_query_requirements(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = self._write_meta(
                Path(tmp),
                instruction=(
                    "## 执行步骤\n"
                    "@{获取生产班组}：调用此工具，关联字段是常购\n\n"
                    "## 分析步骤\n查询数据并回答\n\n"
                    "## 输出要求\n- 分析结果以报告形式呈现"
                ),
            )
            skill = self.meta_parser.load_skill_meta(meta_path)
            md_text = self.skill_md_gen.generate_skill_md(skill)

        self.assertIn("#### 查询要求", md_text)
        self.assertIn("- 调用此工具，关联字段是常购", md_text)
        script_pos = md_text.index("- 脚本：`scripts/")
        req_pos = md_text.index("#### 查询要求")
        example_pos = md_text.index("调用示例：")
        self.assertLess(script_pos, req_pos)
        self.assertLess(req_pos, example_pos)
        # 业务注解不应再出现在操作步骤的通用列表中
        operation = md_text.split("### 获取生产班组-查询方法", 1)[0]
        self.assertNotIn("关联字段是常购", operation)

    def test_generate_skill_package_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "get-farm-production-team"
            skill_dir.mkdir()
            self._write_meta(skill_dir)

            result = self.create_skill.generate_skill_package(skill_dir)
            skill_md = result.skill_dir / "SKILL.md"
            query_py = result.skill_dir / "scripts" / "query_获取生产班组.py"

            self.assertTrue(skill_md.is_file())
            self.assertTrue(query_py.is_file())

            md_text = skill_md.read_text(encoding="utf-8")
            self.assertNotIn("#### 返回字段", md_text)

            py_text = query_py.read_text(encoding="utf-8")
            self.assertIn("62c9235525863d0ebe04b629", py_text)
            compile(py_text, str(query_py), "exec")

    def test_query_script_default_url_constant(self) -> None:
        from generators.query_script import DEFAULT_DATAHUB_QUERY_URL

        self.assertEqual(DEFAULT_DATAHUB_QUERY_URL, "https://ed.nxin.com/datahub/query")

    def test_skill_has_api_metadata(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "get-farm-production-team"
            skill_dir.mkdir()
            self._write_meta(skill_dir)
            self.assertTrue(self.meta_parser.skill_has_api_metadata(skill_dir))


if __name__ == "__main__":
    unittest.main()
