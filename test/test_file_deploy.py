"""Tests for demo file deploy helper and gateway ``POST /files``."""

from __future__ import annotations

import base64
import hashlib
import io
import json
import os
import tarfile
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

from file_deploy import (
    SandboxFileDeployError,
    DEFAULT_SKILLS_DEPLOY_PATH_PREFIXES,
    deploy_file,
    deploy_skill_tar,
    is_app_skills_path,
    is_skills_deploy_path,
    load_skills_deploy_path_prefixes_from_environment,
    tar_has_package_root,
    validate_deploy_path,
    validate_skill_tar_path,
)
from local_command_sandbox import ExecuteResponse
from agent_gateway import create_app, _resolve_file_deploy_sandbox
from model_config import load_models
from agent.user_registry import load_users
from langgraph.checkpoint.memory import MemorySaver


class TestValidateDeployPath(unittest.TestCase):
    def test_rejects_relative_path(self) -> None:
        with self.assertRaises(ValueError):
            validate_deploy_path("skills/foo.md")

    def test_rejects_non_md_json(self) -> None:
        with self.assertRaises(ValueError):
            validate_deploy_path("/tmp/readme.txt")

    def test_accepts_md_and_json(self) -> None:
        validate_deploy_path("/app/skills/demo/SKILL.md")
        validate_deploy_path("/workspace/config.json")


class TestValidateSkillTarPath(unittest.TestCase):
    def test_accepts_skill_tar(self) -> None:
        self.assertEqual(
            validate_skill_tar_path("/app/skills/sample-skill.tar"),
            ("/app/skills", "sample-skill"),
        )

    def test_accepts_user_skill_tar(self) -> None:
        self.assertEqual(
            validate_skill_tar_path("/var/node/users/alice/files/skills/sample-skill.tar"),
            ("/var/node/users/alice/files/skills", "sample-skill"),
        )

    def test_accepts_any_absolute_tar_path(self) -> None:
        self.assertEqual(
            validate_skill_tar_path("/tmp/sample-skill.tar"),
            ("/tmp", "sample-skill"),
        )
        self.assertEqual(
            validate_skill_tar_path("/workspace/skills/sample-skill.tar"),
            ("/workspace/skills", "sample-skill"),
        )
        self.assertEqual(
            validate_skill_tar_path("/app/skills/foo/bar.tar"),
            ("/app/skills/foo", "bar"),
        )

    def test_rejects_relative_or_invalid_name(self) -> None:
        with self.assertRaises(ValueError):
            validate_skill_tar_path("sample-skill.tar")
        with self.assertRaises(ValueError):
            validate_skill_tar_path("/tmp/bad name.tar")
        with self.assertRaises(ValueError):
            validate_skill_tar_path("/tmp/..tar")


class TestDeployFile(unittest.TestCase):
    def test_write_success(self) -> None:
        sandbox = MagicMock()
        sandbox.write.return_value = SimpleNamespace(path="/app/skills/x/SKILL.md", error=None)
        path = deploy_file(sandbox, "/app/skills/x/SKILL.md", "# hi")
        self.assertEqual(path, "/app/skills/x/SKILL.md")
        sandbox.write.assert_called_once_with("/app/skills/x/SKILL.md", "# hi")

    def test_write_failure(self) -> None:
        sandbox = MagicMock()
        sandbox.write.return_value = SimpleNamespace(path=None, error="permission_denied")
        with self.assertRaises(SandboxFileDeployError):
            deploy_file(sandbox, "/app/skills/x/SKILL.md", "x")

    def test_skill_tar_routes_to_tar_deploy(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [SimpleNamespace(path="/app/skills/x.tar", error=None)]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(b"tar-bytes").decode("ascii")
        path = deploy_file(sandbox, "/app/skills/x.tar", payload)
        self.assertEqual(path, "/app/skills/x")
        sandbox.write.assert_not_called()
        sandbox.upload_files.assert_called_once()
        self.assertEqual(sandbox.execute.call_count, 2)


def _make_tar_bytes(members: dict[str, bytes]) -> bytes:
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w") as archive:
        for name, content in members.items():
            info = tarfile.TarInfo(name=name)
            info.size = len(content)
            archive.addfile(info, io.BytesIO(content))
    return buffer.getvalue()


class TestTarHasPackageRoot(unittest.TestCase):
    def test_detects_package_named_root(self) -> None:
        raw = _make_tar_bytes(
            {
                "demo/SKILL.md": b"---\nname: demo\n---\n",
                "demo/scripts/run.py": b"print(1)\n",
            }
        )
        self.assertTrue(tar_has_package_root(raw, "demo"))

    def test_rejects_flat_archive(self) -> None:
        raw = _make_tar_bytes({"SKILL.md": b"# skill\n", "scripts/run.py": b"print(1)\n"})
        self.assertFalse(tar_has_package_root(raw, "demo"))

    def test_rejects_mismatched_root_name(self) -> None:
        raw = _make_tar_bytes({"other/SKILL.md": b"# skill\n"})
        self.assertFalse(tar_has_package_root(raw, "demo"))


class TestDeploySkillTar(unittest.TestCase):
    def test_extract_and_cleanup_success(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/demo.tar", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(b"fake-tar").decode("ascii")
        path = deploy_skill_tar(sandbox, "/app/skills/demo.tar", payload)
        self.assertEqual(path, "/app/skills/demo")
        sandbox.upload_files.assert_called_once_with(
            [("/app/skills/demo.tar", b"fake-tar")]
        )
        extract_cmd = sandbox.execute.call_args_list[0].args[0]
        rm_cmd = sandbox.execute.call_args_list[1].args[0]
        self.assertIn("mkdir -p", extract_cmd)
        self.assertIn("/app/skills/demo", extract_cmd)
        self.assertIn("tar -xf", extract_cmd)
        self.assertIn("/app/skills/demo.tar", extract_cmd)
        self.assertIn("-C /app/skills/demo", extract_cmd)
        self.assertIn("rm -f", rm_cmd)

    def test_extract_prefixed_tar_into_parent(self) -> None:
        sandbox = MagicMock()
        raw = _make_tar_bytes(
            {
                "demo/SKILL.md": b"---\nname: demo\n---\n",
                "demo/config.json": b"{}\n",
            }
        )
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/demo.tar", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(raw).decode("ascii")
        path = deploy_skill_tar(sandbox, "/app/skills/demo.tar", payload)
        self.assertEqual(path, "/app/skills/demo")
        extract_cmd = sandbox.execute.call_args_list[0].args[0]
        self.assertIn("mkdir -p /app/skills/demo", extract_cmd)
        self.assertIn("-C /app/skills", extract_cmd)
        self.assertNotIn("-C /app/skills/demo", extract_cmd)

    def test_extract_flat_tar_into_package_dir(self) -> None:
        sandbox = MagicMock()
        raw = _make_tar_bytes(
            {
                "SKILL.md": b"---\nname: demo\n---\n",
                "config.json": b"{}\n",
            }
        )
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/demo.tar", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(raw).decode("ascii")
        path = deploy_skill_tar(sandbox, "/app/skills/demo.tar", payload)
        self.assertEqual(path, "/app/skills/demo")
        extract_cmd = sandbox.execute.call_args_list[0].args[0]
        self.assertIn("-C /app/skills/demo", extract_cmd)

    def test_invalid_base64_400(self) -> None:
        sandbox = MagicMock()
        with self.assertRaises(ValueError):
            deploy_skill_tar(sandbox, "/app/skills/demo.tar", "not-base64!!")

    def test_extract_failure(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/demo.tar", error=None)
        ]
        sandbox.execute.return_value = ExecuteResponse(
            output="tar: invalid archive",
            exit_code=2,
            truncated=False,
        )
        payload = base64.b64encode(b"bad").decode("ascii")
        with self.assertRaises(SandboxFileDeployError) as ctx:
            deploy_skill_tar(sandbox, "/app/skills/demo.tar", payload)
        self.assertIn("extract failed", str(ctx.exception))
        self.assertIn("invalid archive", str(ctx.exception))

    def test_user_skill_tar_extract_and_cleanup_success(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/var/node/users/alice/files/skills/demo.tar", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(b"fake-tar").decode("ascii")
        path = deploy_skill_tar(
            sandbox,
            "/var/node/users/alice/files/skills/demo.tar",
            payload,
        )
        self.assertEqual(path, "/var/node/users/alice/files/skills/demo")
        extract_cmd = sandbox.execute.call_args_list[0].args[0]
        self.assertIn("/var/node/users/alice/files/skills/demo", extract_cmd)
        self.assertIn("/var/node/users/alice/files/skills/demo.tar", extract_cmd)

    def test_arbitrary_dir_tar_extract_and_cleanup_success(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/workspace/bundles/pkg.tar", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(b"fake-tar").decode("ascii")
        path = deploy_skill_tar(sandbox, "/workspace/bundles/pkg.tar", payload)
        self.assertEqual(path, "/workspace/bundles/pkg")
        extract_cmd = sandbox.execute.call_args_list[0].args[0]
        self.assertIn("mkdir -p /workspace/bundles/pkg", extract_cmd)
        self.assertIn("tar -xf /workspace/bundles/pkg.tar", extract_cmd)
        self.assertIn("-C /workspace/bundles/pkg", extract_cmd)


class TestDeployFileMd5(unittest.TestCase):
    def test_text_file_skips_md5_when_omitted(self) -> None:
        sandbox = MagicMock()
        sandbox.write.return_value = SimpleNamespace(path="/app/skills/x/SKILL.md", error=None)
        path = deploy_file(sandbox, "/app/skills/x/SKILL.md", "# hi")
        self.assertEqual(path, "/app/skills/x/SKILL.md")
        sandbox.write.assert_called_once()
        sandbox.upload_files.assert_not_called()

    def test_text_file_verifies_bak_and_promotes(self) -> None:
        sandbox = MagicMock()
        content = "# hi"
        expected_md5 = hashlib.md5(content.encode("utf-8")).hexdigest()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/x/SKILL.md.bak", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(
                output=f"{expected_md5}  /app/skills/x/SKILL.md.bak\n",
                exit_code=0,
                truncated=False,
            ),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        path = deploy_file(
            sandbox,
            "/app/skills/x/SKILL.md",
            content,
            md5=expected_md5,
        )
        self.assertEqual(path, "/app/skills/x/SKILL.md")
        sandbox.write.assert_not_called()
        sandbox.upload_files.assert_called_once_with(
            [("/app/skills/x/SKILL.md.bak", content.encode("utf-8"))]
        )
        mv_cmd = sandbox.execute.call_args_list[1].args[0]
        self.assertIn("mv -f", mv_cmd)
        self.assertIn("/app/skills/x/SKILL.md.bak", mv_cmd)
        self.assertIn("/app/skills/x/SKILL.md", mv_cmd)

    def test_text_file_md5_mismatch_removes_bak(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/x/SKILL.md.bak", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(
                output="deadbeef" * 4 + "  /app/skills/x/SKILL.md.bak\n",
                exit_code=0,
                truncated=False,
            ),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        with self.assertRaises(SandboxFileDeployError) as ctx:
            deploy_file(
                sandbox,
                "/app/skills/x/SKILL.md",
                "# hi",
                md5="a" * 32,
            )
        self.assertIn("md5 mismatch", str(ctx.exception))
        rm_cmd = sandbox.execute.call_args_list[1].args[0]
        self.assertIn("rm -f", rm_cmd)
        self.assertIn("/app/skills/x/SKILL.md.bak", rm_cmd)

    def test_skill_tar_verifies_decoded_file_md5(self) -> None:
        sandbox = MagicMock()
        raw = b"fake-tar"
        expected_md5 = hashlib.md5(raw).hexdigest()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/demo.tar.bak", error=None)
        ]
        sandbox.execute.side_effect = [
            ExecuteResponse(
                output=f"{expected_md5}  /app/skills/demo.tar.bak\n",
                exit_code=0,
                truncated=False,
            ),
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]
        payload = base64.b64encode(raw).decode("ascii")
        path = deploy_skill_tar(
            sandbox,
            "/app/skills/demo.tar",
            payload,
            md5=expected_md5,
        )
        self.assertEqual(path, "/app/skills/demo")
        sandbox.upload_files.assert_called_once_with(
            [("/app/skills/demo.tar.bak", raw)]
        )
        extract_cmd = sandbox.execute.call_args_list[2].args[0]
        self.assertIn("tar -xf", extract_cmd)
        self.assertIn("/app/skills/demo.tar", extract_cmd)

    def test_invalid_md5_format(self) -> None:
        sandbox = MagicMock()
        sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/x/SKILL.md.bak", error=None)
        ]
        with self.assertRaises(ValueError):
            deploy_file(
                sandbox,
                "/app/skills/x/SKILL.md",
                "# hi",
                md5="not-a-valid-md5",
            )


class TestIsAppSkillsPath(unittest.TestCase):
    def test_app_skills_prefix(self) -> None:
        self.assertTrue(is_app_skills_path("/app/skills"))
        self.assertTrue(is_app_skills_path("/app/skills/demo/SKILL.md"))
        self.assertTrue(is_app_skills_path("/app/skills/sample-skill.tar"))

    def test_non_app_skills_paths(self) -> None:
        self.assertFalse(is_app_skills_path("/app/skill/test/test1.tar"))
        self.assertFalse(is_app_skills_path("/var/node/users/alice/files/skills/x.tar"))
        self.assertFalse(is_app_skills_path("/workspace/foo.md"))


class TestIsSkillsDeployPath(unittest.TestCase):
    def test_default_prefixes(self) -> None:
        self.assertEqual(
            DEFAULT_SKILLS_DEPLOY_PATH_PREFIXES,
            ("/app/skills",),
        )
        self.assertTrue(is_skills_deploy_path("/app/skills/demo.tar"))
        self.assertFalse(is_skills_deploy_path("/app/skill/test/test1.tar"))

    def test_custom_prefixes(self) -> None:
        custom = ("/app/custom", "/app/skill")
        self.assertTrue(is_skills_deploy_path("/app/custom/foo.tar", custom))
        self.assertTrue(is_skills_deploy_path("/app/skill/test/test1.tar", custom))
        self.assertFalse(is_skills_deploy_path("/app/skills/foo.tar", custom))

    def test_load_prefixes_from_environment(self) -> None:
        with patch.dict(
            os.environ,
            {"SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES": "/app/foo, /app/bar"},
        ):
            self.assertEqual(
                load_skills_deploy_path_prefixes_from_environment(),
                ("/app/foo", "/app/bar"),
            )


class TestDeployFileRouting(unittest.TestCase):
    def test_resolve_app_skills_to_skills_deploy_sandbox(self) -> None:
        request = MagicMock()
        skills_mock = MagicMock()
        user_mock = MagicMock()
        request.app.state.skills_deploy_sandbox = skills_mock
        request.app.state.user_file_deploy_sandbox = user_mock
        self.assertIs(
            _resolve_file_deploy_sandbox(request, "/app/skills/demo/SKILL.md"),
            skills_mock,
        )

    def test_resolve_custom_prefix_to_skills_deploy_sandbox(self) -> None:
        request = MagicMock()
        skills_mock = MagicMock()
        user_mock = MagicMock()
        request.app.state.skills_deploy_sandbox = skills_mock
        request.app.state.user_file_deploy_sandbox = user_mock
        with patch.dict(
            os.environ,
            {"SANDBOX_SKILLS_DEPLOY_PATH_PREFIXES": "/app/skills,/app/custom"},
        ):
            self.assertIs(
                _resolve_file_deploy_sandbox(request, "/app/custom/test/test1.tar"),
                skills_mock,
            )

    def test_resolve_user_skill_path_to_user_deploy_sandbox(self) -> None:
        request = MagicMock()
        skills_mock = MagicMock()
        user_mock = MagicMock()
        request.app.state.skills_deploy_sandbox = skills_mock
        request.app.state.user_file_deploy_sandbox = user_mock
        path = "/var/node/users/alice/files/skills/sample-skill.tar"
        self.assertIs(_resolve_file_deploy_sandbox(request, path), user_mock)


class TestDemoGatewayFilesEndpoint(unittest.TestCase):
    def setUp(self) -> None:
        self.app = create_app(
            users=load_users(),
            models=load_models(),
            checkpointer=MemorySaver(),
        )

    def test_deploy_files_writes_debug_log_when_enabled(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        mock_sandbox = MagicMock()
        mock_sandbox.write.return_value = SimpleNamespace(
            path="/app/skills/sample-skill/SKILL.md",
            error=None,
        )

        with tempfile.TemporaryDirectory() as tmp:
            with patch.dict(
                os.environ,
                {
                    "AGENTICORCHA_DEBUG_REQUEST_LOG": "1",
                    "AGENTICORCHA_DEBUG_REQUEST_LOG_DIR": tmp,
                },
            ):
                with (
                    patch("agent_gateway._create_skills_deploy_sandbox", return_value=mock_sandbox),
                    patch("agent_gateway._create_user_file_deploy_sandbox", return_value=MagicMock()),
                ):
                    with TestClient(self.app) as client:
                        response = client.post(
                            "/files",
                            json={
                                "path": "/app/skills/sample-skill/SKILL.md",
                                "content": "# skill",
                            },
                        )

            self.assertEqual(response.status_code, 200)
            log_files = list(Path(tmp).rglob("*.json"))
            self.assertEqual(len(log_files), 1)
            data = json.loads(log_files[0].read_text(encoding="utf-8"))
            self.assertEqual(data["endpoint"], "/files")
            self.assertEqual(data["body"]["content"], "# skill")

    def test_deploy_files_success(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        mock_sandbox = MagicMock()
        mock_sandbox.write.return_value = SimpleNamespace(
            path="/app/skills/sample-skill/SKILL.md",
            error=None,
        )

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=mock_sandbox),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=MagicMock()),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "userId": "user-init02",
                        "path": "/app/skills/sample-skill/SKILL.md",
                        "content": "---\nname: demo\n---\n",
                    },
                )

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data["ok"])
        self.assertEqual(data["path"], "/app/skills/sample-skill/SKILL.md")
        mock_sandbox.write.assert_called_once()

    def test_deploy_files_bad_path_400(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        with TestClient(self.app) as client:
            response = client.post(
                "/files",
                json={
                    "path": "relative.md",
                    "content": "x",
                },
            )
        self.assertEqual(response.status_code, 400)

    def test_deploy_files_sandbox_error_502(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        mock_sandbox = MagicMock()
        mock_sandbox.write.return_value = SimpleNamespace(path=None, error="upload failed")

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=mock_sandbox),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=MagicMock()),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "path": "/app/skills/sample-skill/SKILL.md",
                        "content": "body",
                    },
                )

        self.assertEqual(response.status_code, 502)

    def test_deploy_user_skill_tar_uses_user_sandbox(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        skills_mock = MagicMock()
        user_mock = MagicMock()
        user_mock.upload_files.return_value = [
            SimpleNamespace(
                path="/var/node/users/alice/files/skills/sample-skill.tar",
                error=None,
            )
        ]
        user_mock.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=skills_mock),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=user_mock),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "path": "/var/node/users/alice/files/skills/sample-skill.tar",
                        "content": base64.b64encode(b"tar").decode("ascii"),
                    },
                )

        self.assertEqual(response.status_code, 200)
        user_mock.upload_files.assert_called_once()
        skills_mock.upload_files.assert_not_called()
        skills_mock.write.assert_not_called()

    def test_deploy_skill_tar_success(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        mock_sandbox = MagicMock()
        mock_sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/sample-skill.tar", error=None)
        ]
        mock_sandbox.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=mock_sandbox),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=MagicMock()),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "path": "/app/skills/sample-skill.tar",
                        "content": base64.b64encode(b"tar").decode("ascii"),
                    },
                )

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data["ok"])
        self.assertEqual(data["path"], "/app/skills/sample-skill")

    def test_deploy_skill_tar_extract_error_502(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        mock_sandbox = MagicMock()
        mock_sandbox.upload_files.return_value = [
            SimpleNamespace(path="/app/skills/sample-skill.tar", error=None)
        ]
        mock_sandbox.execute.return_value = ExecuteResponse(
            output="tar: Error is not recoverable",
            exit_code=2,
            truncated=False,
        )

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=mock_sandbox),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=MagicMock()),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "path": "/app/skills/sample-skill.tar",
                        "content": base64.b64encode(b"tar").decode("ascii"),
                    },
                )

        self.assertEqual(response.status_code, 502)
        self.assertIn("extract failed", response.json()["detail"])

    def test_deploy_arbitrary_dir_tar_success(self) -> None:
        try:
            from fastapi.testclient import TestClient
        except ImportError:
            self.skipTest("fastapi not installed")

        skills_mock = MagicMock()
        user_mock = MagicMock()
        user_mock.upload_files.return_value = [
            SimpleNamespace(path="/workspace/bundles/pkg.tar", error=None)
        ]
        user_mock.execute.side_effect = [
            ExecuteResponse(output="", exit_code=0, truncated=False),
            ExecuteResponse(output="", exit_code=0, truncated=False),
        ]

        with (
            patch("agent_gateway._create_skills_deploy_sandbox", return_value=skills_mock),
            patch("agent_gateway._create_user_file_deploy_sandbox", return_value=user_mock),
        ):
            with TestClient(self.app) as client:
                response = client.post(
                    "/files",
                    json={
                        "path": "/workspace/bundles/pkg.tar",
                        "content": base64.b64encode(b"tar").decode("ascii"),
                    },
                )

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertTrue(data["ok"])
        self.assertEqual(data["path"], "/workspace/bundles/pkg")
        user_mock.upload_files.assert_called_once()
        skills_mock.upload_files.assert_not_called()


if __name__ == "__main__":
    unittest.main()
