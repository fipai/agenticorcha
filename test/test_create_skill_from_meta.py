"""Tests for skill-meta.json driven skill generation."""

from __future__ import annotations

import importlib.util
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

PROJECT_ROOT = Path(__file__).resolve().parents[1]
SCRIPTS_DIR = PROJECT_ROOT / "skills" / "skill-creator" / "scripts"
SKILL_DIR = PROJECT_ROOT / "skills" / "test-skill" / "journal-query"
META_PATH = SKILL_DIR / "skill-meta.json"


def _load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Cannot load module: {path}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


class TestCreateSkillFromMeta(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        if str(SCRIPTS_DIR) not in sys.path:
            sys.path.insert(0, str(SCRIPTS_DIR))
        cls.meta_parser = _load_module("skill_meta_parser", SCRIPTS_DIR / "meta_parser.py")
        cls.param_resolver = _load_module("skill_param_resolver", SCRIPTS_DIR / "param_resolver.py")
        cls.create_skill = _load_module("skill_create", SCRIPTS_DIR / "create_skill.py")

    def test_load_skill_meta_journal_query(self) -> None:
        skill = self.meta_parser.load_skill_meta(META_PATH)
        self.assertEqual(skill.name, "journal-query")
        self.assertEqual(skill.code, "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
        self.assertEqual(len(skill.apis), 1)
        self.assertEqual(skill.apis[0].name, "getBusinessLog")
        self.assertEqual(skill.apis[0].auth_header_name, "Authorization")
        self.assertEqual(skill.apis[0].auth_value_prefix, "Bearer ")

    def test_load_skill_meta_list_uses_auth_header(self) -> None:
        raw_meta = {
            "name": "query-mall-regular-purchases",
            "description": "查询商城常购",
            "instruction": "",
            "skill_meta_list": [
                {
                    "name": "getPurchaseGoods",
                    "summary": "我的常购",
                    "description": "查询我的常购商品",
                    "url": "https://open.t.nxin.com/api/nxin.cxt.goods.yx.buy.list/1.0",
                    "method": "POST",
                    "parameters": {
                        "in_parameters": [
                            {
                                "name": "boId",
                                "type": "String",
                                "display_name": "登录用户ID",
                                "location": "body",
                                "required": True,
                            }
                        ],
                        "out_parameters": [],
                    },
                }
            ],
            "dataset_meta_list": [],
        }
        with tempfile.TemporaryDirectory() as tmp:
            meta_path = Path(tmp) / "skill-meta.json"
            meta_path.write_text(json.dumps(raw_meta), encoding="utf-8")
            skill = self.meta_parser.load_skill_meta(meta_path)

        self.assertEqual(len(skill.apis), 1)
        self.assertEqual(skill.apis[0].auth_header_name, "Auth")
        self.assertEqual(skill.apis[0].auth_value_prefix, "")

        query_script = _load_module(
            "skill_query_script_skill_meta_auth",
            SCRIPTS_DIR / "generators" / "query_script.py",
        )
        source = query_script.generate_query_script(skill, skill.apis[0])
        self.assertIn("AUTH_HEADER_NAME = 'Auth'", source)
        self.assertIn("AUTH_VALUE_PREFIX = ''", source)
        self.assertIn("headers[AUTH_HEADER_NAME]", source)
        self.assertIn("body['boId'] = _require_req(req_data, 'userId')", source)

    def test_classify_boid_maps_to_user_id(self) -> None:
        param = self.meta_parser.InParameter(
            name="boId",
            display_name="登录用户ID",
            param_type="string",
            location="body",
            required=True,
        )
        resolved = self.param_resolver.classify_parameter(param)
        self.assertEqual(resolved.source, self.param_resolver.ParamSource.REQ_JSON)
        self.assertEqual(resolved.req_json_key, "userId")
        self.assertNotIn("boId", self.param_resolver.REQ_JSON_KEYS)

    def test_classify_parameters(self) -> None:
        skill = self.meta_parser.load_skill_meta(META_PATH)
        api = skill.apis[0]
        resolved = self.param_resolver.classify_parameters(api.in_parameters)
        by_name = {item.param.name: item for item in resolved}

        self.assertEqual(
            by_name["rs_user_id"].source,
            self.param_resolver.ParamSource.REQ_JSON,
        )
        self.assertEqual(by_name["rs_user_id"].req_json_key, "userId")
        self.assertEqual(
            by_name["begin_date"].source,
            self.param_resolver.ParamSource.CLI_OPTIONAL,
        )
        self.assertEqual(
            by_name["end_date"].source,
            self.param_resolver.ParamSource.CLI_OPTIONAL,
        )
        self.assertEqual(
            by_name["user_name"].source,
            self.param_resolver.ParamSource.CLI_OPTIONAL,
        )
        self.assertIn("pigFarmId", self.param_resolver.REQ_JSON_KEYS)

    def test_classify_begindate_enddate_as_date_params(self) -> None:
        param = self.meta_parser.InParameter(
            name="begindate",
            display_name="开始日期",
            param_type="string",
            location="body",
            required=False,
            default="2024-05-01",
        )
        resolved = self.param_resolver.classify_parameter(param)
        self.assertEqual(resolved.source, self.param_resolver.ParamSource.CLI_OPTIONAL)
        self.assertTrue(self.param_resolver.is_date_param("begindate", display_name="开始日期"))

    def test_generate_skill_package_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            import shutil

            src = SKILL_DIR
            dest = out / "journal-query"
            shutil.copytree(src, dest)
            skill_dir = self.create_skill.generate_skill_package(dest).skill_dir

            skill_md = skill_dir / "SKILL.md"
            skill_md_backup = skill_dir / "SKILL.md.bak"
            query_py = skill_dir / "scripts" / "query_get_business_log.py"
            self.assertTrue(skill_md.is_file())
            self.assertTrue(skill_md_backup.is_file())
            self.assertTrue(query_py.is_file())

            md_text = skill_md.read_text(encoding="utf-8")
            self.assertIn("name: journal-query", md_text)
            self.assertIn("# journal-query\n", md_text)
            self.assertIn("### 员工业务日记信息-查询方法", md_text)
            self.assertIn("query_get_business_log.py", md_text)
            self.assertNotIn("## 何时使用", md_text)
            self.assertIn("## 操作步骤", md_text)
            self.assertIn("少于 20KB", md_text)
            self.assertIn("## 分析步骤", md_text)
            self.assertIn("## 输出要求", md_text)
            self.assertIn("分析员工日志填写次数和内容长度的趋势", md_text)
            self.assertIn("分析结果以报告形式呈现", md_text)
            self.assertNotIn("**：执行 `python", md_text)
            self.assertNotIn("http://", md_text)
            self.assertNotIn("- 接口：", md_text)

            py_text = query_py.read_text(encoding="utf-8")
            self.assertIn("OUTPUT_DIRECT_MAX_BYTES", py_text)
            self.assertIn("_emit_success_payload", py_text)
            self.assertIn("/tmp/runtime/requests/req.json", py_text)
            self.assertIn("_merge_json", py_text)
            self.assertIn("rs_user_id", py_text)
            self.assertIn("_require_req(req_data, 'userId')", py_text)
            self.assertIn("--begin-date", py_text)
            self.assertIn("--end-date", py_text)
            self.assertIn("_subtract_months", py_text)
            self.assertIn("最近一个月", py_text)
            self.assertNotIn('required=True, help="开始日期"', py_text)
            self.assertIn("metaBase", py_text)
            self.assertIn("_request_params_section", py_text)
            self.assertIn("_append_query_params", py_text)
            self.assertIn("requestParams", py_text)
            self.assertIn("request_url", py_text)
            self.assertIn("application/x-www-form-urlencoded", py_text)
            self.assertIn('"skill-request-proxy"', py_text)
            self.assertIn("_proxy_request", py_text)
            self.assertNotIn("urllib.request.urlopen", py_text)

            compile(py_text, str(query_py), "exec")

    def test_generate_skill_package_no_backup_without_existing_skill_md(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp) / "journal-query"
            shutil.copytree(SKILL_DIR, dest)
            (dest / "SKILL.md").unlink()
            result = self.create_skill.generate_skill_package(dest)
            self.assertIsNone(result.skill_md_backup)
            self.assertFalse((dest / "SKILL.md.bak").exists())
            self.assertTrue((dest / "SKILL.md").is_file())

    def test_generate_skill_package_backs_up_existing_skill_md(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp) / "journal-query"
            shutil.copytree(SKILL_DIR, dest)
            original_text = (dest / "SKILL.md").read_text(encoding="utf-8")
            result = self.create_skill.generate_skill_package(dest)
            self.assertEqual(result.skill_md_backup, dest / "SKILL.md.bak")
            self.assertEqual(
                (dest / "SKILL.md.bak").read_text(encoding="utf-8"),
                original_text,
            )
            self.assertNotEqual(
                (dest / "SKILL.md").read_text(encoding="utf-8"),
                original_text,
            )

    def test_request_params_section_helper(self) -> None:
        req_data = {
            "userId": "1",
            "requestParams": {
                "query": {"mock": 1},
                "body": {"page": 2},
                "form": {},
                "header": {"X-Trace-Id": "abc"},
            },
        }
        self.assertEqual(
            self.param_resolver.request_params_section(req_data, "query"),
            {"mock": 1},
        )
        self.assertEqual(
            self.param_resolver.request_params_section(req_data, "body"),
            {"page": 2},
        )
        self.assertEqual(self.param_resolver.request_params_section(req_data, "form"), {})
        self.assertEqual(
            self.param_resolver.request_params_section(req_data, "header"),
            {"X-Trace-Id": "abc"},
        )
        self.assertEqual(self.param_resolver.request_params_section(req_data, "invalid"), {})

    def test_generate_query_script_includes_request_params_merge(self) -> None:
        query_script = _load_module(
            "skill_query_script",
            SCRIPTS_DIR / "generators" / "query_script.py",
        )
        skill = self.meta_parser.load_skill_meta(META_PATH)
        source = query_script.generate_query_script(skill, skill.apis[0])
        self.assertIn('body_overlay = _request_params_section(req_data, "body")', source)
        self.assertIn('query_overlay = _request_params_section(req_data, "query")', source)
        self.assertIn('form_overlay = _request_params_section(req_data, "form")', source)
        self.assertIn('header_overlay = _request_params_section(req_data, "header")', source)
        self.assertIn("request_url = _append_query_params(API_URL, query_overlay)", source)
        self.assertIn("headers.update({str(key): str(value) for key, value in header_overlay.items()})", source)
        self.assertIn('elif form_overlay:', source)

    def test_parse_instruction_sections(self) -> None:
        skill = self.meta_parser.load_skill_meta(META_PATH)
        sections = self.meta_parser.parse_instruction_sections(skill.instruction)
        self.assertIn("员工业务日记", sections.execute_steps)
        self.assertIn("分析员工日志填写次数和内容长度的趋势", sections.analysis_steps)
        self.assertIn("分析结果以报告形式呈现", sections.output_requirements)

    def test_query_script_name_snake_case(self) -> None:
        self.assertEqual(
            self.meta_parser.query_script_name("getBusinessLog"),
            "query_get_business_log.py",
        )

    def test_skill_md_title_uses_name_cn(self) -> None:
        skill_md = _load_module(
            "skill_md_title",
            SCRIPTS_DIR / "generators" / "skill_md.py",
        )
        skill = self.meta_parser.SkillMeta(
            name="work-log",
            name_cn="工作日志",
            description="desc",
            instruction="",
            apis=[
                self.meta_parser.ApiMeta(
                    name="getLog",
                    summary="业务日记明细",
                    description="demo",
                    url="https://example.com/api",
                    method="POST",
                    in_parameters=[],
                    out_parameters=[],
                )
            ],
        )
        md_text = skill_md.generate_skill_md(skill)
        self.assertIn("# 工作日志\n", md_text)
        self.assertIn("### 业务日记明细-查询方法", md_text)
        # 无业务注解时不生成查询要求
        self.assertNotIn("#### 查询要求", md_text)

    def test_skill_md_keeps_business_query_requirements(self) -> None:
        skill_md = _load_module(
            "skill_md_query_req",
            SCRIPTS_DIR / "generators" / "skill_md.py",
        )
        skill = self.meta_parser.SkillMeta(
            name="query-mall-regular-purchases",
            description="查询商城常购",
            instruction=(
                "## 执行步骤\n"
                "@{我的常购}：调用此工具，关联字段是常购\n\n"
                "## 输出要求\n- 以表格呈现"
            ),
            apis=[
                self.meta_parser.ApiMeta(
                    name="getPurchaseGoods",
                    summary="我的常购",
                    description="查询我的常购商品",
                    url="https://example.com/api/purchase",
                    method="POST",
                    in_parameters=[],
                    out_parameters=[],
                )
            ],
        )
        md_text = skill_md.generate_skill_md(skill)
        self.assertIn("#### 查询要求", md_text)
        self.assertIn("- 调用此工具，关联字段是常购", md_text)
        script_pos = md_text.index("- 脚本：`scripts/")
        req_pos = md_text.index("#### 查询要求")
        example_pos = md_text.index("调用示例：")
        self.assertLess(script_pos, req_pos)
        self.assertLess(req_pos, example_pos)
        operation = md_text.split("### 我的常购-查询方法", 1)[0]
        self.assertNotIn("关联字段是常购", operation)

    def test_skill_md_skips_default_query_annotations(self) -> None:
        skill_md = _load_module(
            "skill_md_default_anno",
            SCRIPTS_DIR / "generators" / "skill_md.py",
        )
        skill = self.meta_parser.SkillMeta(
            name="work-log",
            description="desc",
            instruction="## 执行步骤\n@{业务日记明细}：查询数据\n",
            apis=[
                self.meta_parser.ApiMeta(
                    name="getLog",
                    summary="业务日记明细",
                    description="demo",
                    url="https://example.com/api",
                    method="POST",
                    in_parameters=[],
                    out_parameters=[],
                )
            ],
        )
        md_text = skill_md.generate_skill_md(skill)
        self.assertNotIn("#### 查询要求", md_text)
        self.assertNotIn("查询数据", md_text.split("### 业务日记明细-查询方法", 1)[0])

    def test_callback_complete_sends_status_3_when_not_ready(self) -> None:
        callback_complete = _load_module(
            "callback_skill_complete_mod",
            SCRIPTS_DIR / "callback_skill_complete.py",
        )
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp) / "journal-query"
            shutil.copytree(SKILL_DIR, dest)
            skill_md = dest / "SKILL.md"
            skill_md.write_text(
                skill_md.read_text(encoding="utf-8") + "\n待补充：用户权限说明\n",
                encoding="utf-8",
            )
            argv = ["callback_skill_complete.py", "--skill-dir", str(dest)]
            with (
                patch.object(
                    callback_complete,
                    "notify_skill_not_ready",
                    return_value=True,
                ) as mock_status3,
                patch.object(sys, "argv", argv),
            ):
                rc = callback_complete.main()
            self.assertEqual(rc, 1)
            mock_status3.assert_called_once()
            self.assertIn("待补充", mock_status3.call_args[0][1])

    def test_create_skill_sends_status_4_on_validate_failure(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp) / "journal-query"
            shutil.copytree(SKILL_DIR, dest)
            argv = ["create_skill.py", "--skill-dir", str(dest)]
            with (
                patch.object(self.create_skill, "validate_skill", return_value=1),
                patch.object(
                    self.create_skill,
                    "notify_skill_creation_failed",
                    return_value=True,
                ) as mock_failed,
                patch.object(sys, "argv", argv),
            ):
                rc = self.create_skill.main()
            self.assertEqual(rc, 1)
            mock_failed.assert_called_once_with(dest, "技能包校验未通过")

    def test_required_pig_farm_id_generates_custom_error(self) -> None:
        query_script = _load_module(
            "skill_query_script_gen",
            SCRIPTS_DIR / "generators" / "query_script.py",
        )
        skill = self.meta_parser.SkillMeta(
            name="pig-farm-demo",
            description="demo",
            instruction="",
            apis=[],
            code="",
        )
        api = self.meta_parser.ApiMeta(
            name="getPigData",
            summary="猪场数据",
            description="demo",
            url="https://example.com/api",
            method="POST",
            in_parameters=[
                self.meta_parser.InParameter(
                    name="pigFarmId",
                    display_name="猪场ID",
                    param_type="String",
                    location="body",
                    required=True,
                )
            ],
            out_parameters=[],
        )
        py_text = query_script.generate_query_script(skill, api)
        self.assertIn("_require_pig_farm_id", py_text)
        self.assertIn("猪场id为空，请在页面上切换到对应猪场进行查询", py_text)
        compile(py_text, "query_get_pig_data.py", "exec")


if __name__ == "__main__":
    unittest.main()
