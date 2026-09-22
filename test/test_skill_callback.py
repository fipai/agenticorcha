"""Tests for skill creation status callbacks."""

from __future__ import annotations

import base64
import importlib.util
import io
import json
import shutil
import sys
import tarfile
import tempfile
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch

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


class TestSkillCallback(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        if str(SCRIPTS_DIR) not in sys.path:
            sys.path.insert(0, str(SCRIPTS_DIR))
        cls.skill_callback = _load_module(
            "skill_callback_mod",
            SCRIPTS_DIR / "skill_callback.py",
        )

    def test_load_callback_code(self) -> None:
        code = self.skill_callback.load_callback_code(META_PATH)
        self.assertEqual(code, "a1b2c3d4-e5f6-7890-abcd-ef1234567890")

    def test_build_skill_tarball_base64(self) -> None:
        skill_dir = SKILL_DIR
        encoded = self.skill_callback.build_skill_tarball_base64(skill_dir)
        raw = base64.b64decode(encoded.encode("ascii"))
        with tarfile.open(fileobj=io.BytesIO(raw), mode="r:") as archive:
            names = archive.getnames()
        self.assertIn("SKILL.md", names)
        self.assertTrue(any(name.startswith("scripts/") for name in names))

    @patch("urllib.request.urlopen")
    def test_callback_skill_created_payload(self, mock_urlopen: MagicMock) -> None:
        mock_resp = MagicMock()
        mock_resp.status = 200
        mock_resp.read.return_value = b'{"ok":true}'
        mock_resp.__enter__.return_value = mock_resp
        mock_urlopen.return_value = mock_resp

        result = self.skill_callback.callback_skill_created("test-code")
        self.assertEqual(result, {"ok": True})

        request = mock_urlopen.call_args[0][0]
        payload = json.loads(request.data.decode("utf-8"))
        self.assertEqual(
            payload,
            {"code": "test-code", "status": "1", "processDesc": ""},
        )

    def test_assess_skill_readiness_ok(self) -> None:
        readiness = _load_module(
            "skill_readiness_mod",
            SCRIPTS_DIR / "skill_readiness.py",
        )
        ready, reason = readiness.assess_skill_readiness(SKILL_DIR)
        self.assertTrue(ready, reason)

    def test_assess_skill_readiness_allows_todo_marker(self) -> None:
        readiness = _load_module(
            "skill_readiness_mod2",
            SCRIPTS_DIR / "skill_readiness.py",
        )
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "doc-skill"
            skill_dir.mkdir()
            (skill_dir / "skill-meta.json").write_text(
                json.dumps({"name": "doc-skill", "code": "x", "description": "test"}),
                encoding="utf-8",
            )
            (skill_dir / "SKILL.md").write_text(
                "---\n"
                "name: doc-skill\n"
                "description: 含待补充标记但仍可通过 frontmatter 校验\n"
                "---\n\n"
                "待补充：用户信息\n",
                encoding="utf-8",
            )
            ready, reason = readiness.assess_skill_readiness(skill_dir)
        self.assertTrue(ready, reason)

    def test_assess_skill_readiness_ok_without_api_metadata(self) -> None:
        readiness = _load_module(
            "skill_readiness_mod3",
            SCRIPTS_DIR / "skill_readiness.py",
        )
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "doc-only-skill"
            skill_dir.mkdir()
            (skill_dir / "skill-meta.json").write_text(
                json.dumps(
                    {
                        "name": "doc-only-skill",
                        "code": "doc-only-code",
                        "description": "纯文档技能",
                    }
                ),
                encoding="utf-8",
            )
            (skill_dir / "SKILL.md").write_text(
                "---\n"
                "name: doc-only-skill\n"
                "description: 纯文档技能，无 API 接口元数据\n"
                "---\n\n"
                "# 纯文档技能\n",
                encoding="utf-8",
            )
            ready, reason = readiness.assess_skill_readiness(skill_dir)
        self.assertTrue(ready, reason)

    def test_assess_skill_readiness_rejects_todo_marker_with_api_metadata(self) -> None:
        readiness = _load_module(
            "skill_readiness_mod4",
            SCRIPTS_DIR / "skill_readiness.py",
        )
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "api-skill"
            skill_dir.mkdir()
            scripts = skill_dir / "scripts"
            scripts.mkdir()
            (scripts / "query_test.py").write_text("print('ok')\n", encoding="utf-8")
            (skill_dir / "skill-meta.json").write_text(
                json.dumps(
                    {
                        "name": "api-skill",
                        "code": "api-code",
                        "description": "含 API 元数据",
                        "dataset_meta_list": [
                            {
                                "name": "getTest",
                                "summary": "test",
                                "description": "test api",
                                "url": "https://example.com/api",
                                "method": "GET",
                                "parameters": {"in_parameters": [], "out_parameters": []},
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            (skill_dir / "SKILL.md").write_text(
                "---\n"
                "name: api-skill\n"
                "description: 含 API 元数据的技能包校验示例\n"
                "---\n\n"
                "## 操作步骤\n"
                "python scripts/query_test.py\n"
                "待补充：用户信息\n",
                encoding="utf-8",
            )
            ready, reason = readiness.assess_skill_readiness(skill_dir)
        self.assertFalse(ready)
        self.assertIn("待补充", reason)

    def test_build_skill_tarball_base64_without_scripts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "doc-only-skill"
            skill_dir.mkdir()
            (skill_dir / "SKILL.md").write_text("# doc only\n", encoding="utf-8")
            encoded = self.skill_callback.build_skill_tarball_base64(skill_dir)
        raw = base64.b64decode(encoded.encode("ascii"))
        with tarfile.open(fileobj=io.BytesIO(raw), mode="r:") as archive:
            names = archive.getnames()
        self.assertEqual(names, ["SKILL.md"])

    def test_build_skill_tarball_packs_full_dir_without_api_metadata(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "custom-skill"
            skill_dir.mkdir()
            (skill_dir / "skill-meta.json").write_text(
                json.dumps(
                    {
                        "name": "custom-skill",
                        "code": "custom-code",
                        "description": "无 API 元数据",
                    }
                ),
                encoding="utf-8",
            )
            (skill_dir / "SKILL.md").write_text(
                "---\nname: custom-skill\ndescription: custom\n---\n",
                encoding="utf-8",
            )
            (skill_dir / "config.yaml").write_text("key: value\n", encoding="utf-8")
            refs = skill_dir / "references"
            refs.mkdir()
            (refs / "guide.md").write_text("# guide\n", encoding="utf-8")
            (skill_dir / "SKILL.md.bak").write_text("backup\n", encoding="utf-8")
            (skill_dir / "req.json").write_text("{}\n", encoding="utf-8")
            cache = skill_dir / "__pycache__"
            cache.mkdir()
            (cache / "x.pyc").write_bytes(b"\0")

            encoded = self.skill_callback.build_skill_tarball_base64(skill_dir)

        raw = base64.b64decode(encoded.encode("ascii"))
        with tarfile.open(fileobj=io.BytesIO(raw), mode="r:") as archive:
            names = set(archive.getnames())
        self.assertEqual(
            names,
            {"SKILL.md", "config.yaml", "references/guide.md"},
        )
        self.assertNotIn("skill-meta.json", names)
        self.assertNotIn("SKILL.md.bak", names)
        self.assertNotIn("req.json", names)

    def test_build_skill_tarball_api_metadata_excludes_extra_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp) / "api-skill"
            skill_dir.mkdir()
            scripts = skill_dir / "scripts"
            scripts.mkdir()
            (scripts / "query_test.py").write_text("print('ok')\n", encoding="utf-8")
            (skill_dir / "skill-meta.json").write_text(
                json.dumps(
                    {
                        "name": "api-skill",
                        "code": "api-code",
                        "description": "含 API",
                        "dataset_meta_list": [
                            {
                                "name": "getTest",
                                "summary": "test",
                                "description": "test",
                                "url": "https://example.com/api",
                                "method": "GET",
                                "parameters": {"in_parameters": [], "out_parameters": []},
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            (skill_dir / "SKILL.md").write_text(
                "---\nname: api-skill\ndescription: api skill\n---\n",
                encoding="utf-8",
            )
            (skill_dir / "config.yaml").write_text("ignored: true\n", encoding="utf-8")

            encoded = self.skill_callback.build_skill_tarball_base64(skill_dir)

        raw = base64.b64decode(encoded.encode("ascii"))
        with tarfile.open(fileobj=io.BytesIO(raw), mode="r:") as archive:
            names = set(archive.getnames())
        self.assertEqual(names, {"SKILL.md", "scripts/query_test.py"})
        self.assertNotIn("config.yaml", names)

    @patch("urllib.request.urlopen")
    def test_callback_skill_incomplete_payload(self, mock_urlopen: MagicMock) -> None:
        mock_resp = MagicMock()
        mock_resp.status = 200
        mock_resp.read.return_value = b"{}"
        mock_resp.__enter__.return_value = mock_resp
        mock_urlopen.return_value = mock_resp

        self.skill_callback.callback_skill_incomplete("partial-code", "缺少操作步骤")

        request = mock_urlopen.call_args[0][0]
        payload = json.loads(request.data.decode("utf-8"))
        self.assertEqual(
            payload,
            {
                "code": "partial-code",
                "status": "3",
                "processDesc": "缺少操作步骤",
            },
        )

    @patch("urllib.request.urlopen")
    def test_callback_skill_failed_payload(self, mock_urlopen: MagicMock) -> None:
        mock_resp = MagicMock()
        mock_resp.status = 200
        mock_resp.read.return_value = b"{}"
        mock_resp.__enter__.return_value = mock_resp
        mock_urlopen.return_value = mock_resp

        self.skill_callback.callback_skill_failed("fail-code", "生成失败")

        request = mock_urlopen.call_args[0][0]
        payload = json.loads(request.data.decode("utf-8"))
        self.assertEqual(
            payload,
            {"code": "fail-code", "status": "4", "processDesc": "生成失败"},
        )

    @patch("urllib.request.urlopen")
    def test_callback_skill_complete_payload(self, mock_urlopen: MagicMock) -> None:
        mock_resp = MagicMock()
        mock_resp.status = 200
        mock_resp.read.return_value = b"{}"
        mock_resp.__enter__.return_value = mock_resp
        mock_urlopen.return_value = mock_resp

        with tempfile.TemporaryDirectory() as tmp:
            skill_dir = Path(tmp)
            (skill_dir / "SKILL.md").write_text("# test\n", encoding="utf-8")
            scripts = skill_dir / "scripts"
            scripts.mkdir()
            (scripts / "run.py").write_text("print('ok')\n", encoding="utf-8")

            self.skill_callback.callback_skill_complete("done-code", skill_dir)

        request = mock_urlopen.call_args[0][0]
        payload = json.loads(request.data.decode("utf-8"))
        self.assertEqual(payload["code"], "done-code")
        self.assertEqual(payload["status"], "2")
        self.assertTrue(payload["processDesc"])
        raw = base64.b64decode(payload["processDesc"].encode("ascii"))
        with tarfile.open(fileobj=io.BytesIO(raw), mode="r:") as archive:
            self.assertIn("SKILL.md", archive.getnames())


if __name__ == "__main__":
    unittest.main()
