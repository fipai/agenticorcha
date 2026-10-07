"""Integration test for two-user proot isolation.

Validates that {@code wrap_command_in_proot} actually isolates the
``/workspace`` and ``/tmp`` trees between users when run via the real
``proot`` binary — not just that the wrapper produces the expected bind
arguments (which ``test_proot_wrap.py`` already covers).

Covers ``docs/project-roadmap.md`` Phase 1 余量 "两用户隔离集成测试":
并发 ``ls``/``touch`` 验证 alice 看不到 bob 的 ``/workspace`` 与 ``/tmp``。

设计:
- 用 unittest 的 ``tempfile.TemporaryDirectory`` 在 ``$TMPDIR`` 下建一棵树:
  -``{root}/var/node/users/{alice,bob}/files`` 各放一份哨兵 ``AliceSecret`` / ``BobSecret``
  -``{root}/var/node/tmp/{alice,bob}/`` 各放一份哨兵
  -``{root}/var/empty/{users,tmp,proc,skills}`` 空目录(模拟生产 hide mount)
- 把这些路径作为 kwargs 传入 ``wrap_command_in_proot``,避开 prod 真实
  ``/var/node/users`` 需预建目录的依赖。
- 直接 ``subprocess.run`` 调 ``proot``,不走 execd HTTP — 单元测试不依赖容器。
- 本机无 proot(proot binary 一般只在 Linux + 容器内装)→ ``skipUnless`` 优雅跳过,
  CI 跑时(已装 proot 的 Linux runner)会真验证。
"""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import threading
import unittest
from pathlib import Path

THIS_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = THIS_DIR.parent
AGENT_DIR = PROJECT_ROOT / "agent"
if str(AGENT_DIR) not in sys.path:
    sys.path.insert(0, str(AGENT_DIR))

from local_command_sandbox import (  # noqa: E402  (path-adjusted import)
    build_proot_env_prefix,
    wrap_command_in_proot,
)

PROOT_BIN = shutil.which("proot")
SKIP_REASON = (
    "proot binary not on PATH (typical macOS dev); install proot "
    "(apt-get install proot / brew install proot) or run inside the "
    "sandbox container to exercise these isolation integration tests"
)

ALICE = "alice"
BOB = "bob"
SENTINEL_ALICE_WORKSPACE = "alice-workspace-secret.txt"
SENTINEL_BOB_WORKSPACE = "bob-workspace-secret.txt"
SENTINEL_ALICE_TMP = "alice-tmp-secret.txt"
SENTINEL_BOB_TMP = "bob-tmp-secret.txt"
NEW_ALICE_FILE = "alice-wrote.txt"
NEW_BOB_FILE = "bob-wrote.txt"


def _path_for_user(root: Path, leaf: str, user_id: str, sub: str) -> Path:
    return root / leaf / user_id / sub


def _make_empty_dir(path: Path) -> None:
    path.mkdir(parents=True, exist_ok=True)


class TestProotEnvPrefix(unittest.TestCase):
    """Pure-Python checks of ``build_proot_env_prefix`` — no proot binary needed."""

    def test_env_prefix_unsets_sandbox_node_paths(self) -> None:
        """build_proot_env_prefix(user) emits the right env overrides."""
        prefix = build_proot_env_prefix(ALICE, users_root="/tmp/synthetic/users")
        # HOME points inside the user's bind (not the host tree).
        self.assertIn("HOME=/workspace", prefix)
        # The hidden names (-u SANDBOX_USERS_ROOT etc.) appear with -u flag.
        self.assertIn("-u SANDBOX_USERS_ROOT", prefix)
        self.assertIn("-u SANDBOX_NODE_HOME", prefix)


@unittest.skipUnless(PROOT_BIN, SKIP_REASON)
class TestProotUserIsolation(unittest.TestCase):
    """Two-user proot isolation: workspace + tmp trees, sequential + concurrent."""

    def setUp(self) -> None:
        # tempfile.TemporaryDirectory cleans itself up on __exit__ (or .cleanup).
        self._tmp = tempfile.TemporaryDirectory(prefix="proot_iso_")
        self.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name)

        # Build the synthetic host layout:
        self.users_root = self.root / "var/node/users"
        self.user_tmp_root = self.root / "var/node/tmp"
        self.users_hide = self.root / "var/empty/users"
        self.tmp_hide = self.root / "var/empty/tmp"
        self.proc_hide = self.root / "var/empty/proc"
        self.skills_hide = self.root / "var/empty/skills"

        for d in (self.users_hide, self.tmp_hide, self.proc_hide, self.skills_hide):
            _make_empty_dir(d)

        for user in (ALICE, BOB):
            files_dir = _path_for_user(self.root, "var/node/users", user, "files")
            tmp_dir = _path_for_user(self.root, "var/node/tmp", user, "")
            _make_empty_dir(files_dir)
            _make_empty_dir(tmp_dir)
            # write per-user sentinels BEFORE entering proot so the wrapped
            # command's `ls` sees them via bind mounts.
            (files_dir / (
                SENTINEL_ALICE_WORKSPACE if user == ALICE else SENTINEL_BOB_WORKSPACE
            )).write_text(f"sentinel owned by {user}", encoding="utf-8")
            (tmp_dir / (
                SENTINEL_ALICE_TMP if user == ALICE else SENTINEL_BOB_TMP
            )).write_text(f"sentinel owned by {user}", encoding="utf-8")

        # Re-point the server-side defaults to our synthetic layout. The wrapper
        # reads SANDBOX_* env at import time, so set them BEFORE importing —
        # we can't, but we pass all paths explicitly via kwargs.

    def tearDown(self) -> None:
        # setUp wires addCleanup for the tempdir; nothing else to do here.
        pass

    # ---------- helpers ----------

    def _wrap(self, command: str, user_id: str) -> str:
        return wrap_command_in_proot(
            command,
            [],
            user_id=user_id,
            users_root=str(self.users_root),
            user_tmp_root=str(self.user_tmp_root),
            users_hide_mount=str(self.users_hide),
            tmp_hide_mount=str(self.tmp_hide),
            skills_hide_mount=str(self.skills_hide),
        )

    def _run_proot(self, command: str, user_id: str) -> subprocess.CompletedProcess[str]:
        # Replace the leading `proot ...` invocation's hardcoded
        # DEFAULT_PROC_HIDE_MOUNT with our synthetic proc hide, otherwise proot
        # fails on hosts where /var/empty/proc does not exist (macOS dev).
        wrapped = self._wrap(command, user_id)
        wrapped = wrapped.replace(
            "/var/empty/proc", str(self.proc_hide)
        )
        try:
            return subprocess.run(
                wrapped,
                shell=True,
                capture_output=True,
                text=True,
                check=False,
                timeout=15,
            )
        except subprocess.TimeoutExpired as e:
            self.fail(f"proot invocation timed out for user={user_id}: {e}")
        except OSError as e:
            self.skipTest(f"proot failed to spawn (host={os.uname().sysname}): {e}")

    # ---------- tests ----------

    def test_alice_ls_workspace_sees_only_alice_files(self) -> None:
        """alice's /workspace shows AliceSecret, not BobSecret."""
        result = self._run_proot("ls /workspace", ALICE)
        self.assertEqual(
            result.returncode, 0, msg=f"stderr={result.stderr}"
        )
        self.assertIn(SENTINEL_ALICE_WORKSPACE, result.stdout)
        self.assertNotIn(SENTINEL_BOB_WORKSPACE, result.stdout)

    def test_bob_ls_workspace_sees_only_bob_files(self) -> None:
        """bob's /workspace shows BobSecret, not AliceSecret (mirrors above)."""
        result = self._run_proot("ls /workspace", BOB)
        self.assertEqual(
            result.returncode, 0, msg=f"stderr={result.stderr}"
        )
        self.assertIn(SENTINEL_BOB_WORKSPACE, result.stdout)
        self.assertNotIn(SENTINEL_ALICE_WORKSPACE, result.stdout)

    def test_alice_ls_tmp_sees_only_alice_tmp(self) -> None:
        """alice's /tmp shows AliceTmpSecret, not BobTmpSecret."""
        result = self._run_proot("ls /tmp", ALICE)
        self.assertEqual(
            result.returncode, 0, msg=f"stderr={result.stderr}"
        )
        self.assertIn(SENTINEL_ALICE_TMP, result.stdout)
        self.assertNotIn(SENTINEL_BOB_TMP, result.stdout)

    def test_bob_ls_tmp_sees_only_bob_tmp(self) -> None:
        """bob's /tmp shows BobTmpSecret, not AliceTmpSecret."""
        result = self._run_proot("ls /tmp", BOB)
        self.assertEqual(
            result.returncode, 0, msg=f"stderr={result.stderr}"
        )
        self.assertIn(SENTINEL_BOB_TMP, result.stdout)
        self.assertNotIn(SENTINEL_ALICE_TMP, result.stdout)

    def test_concurrent_writes_do_not_leak(self) -> None:
        """P0-B core scenario: alice + bob write concurrently, each ls only sees own.

        Two threads each spawn a proot invocation that:
          (1) creates a sentinel file under /workspace
          (2) lists /workspace
        and returns the ls output. The test asserts each thread sees ONLY its
        own new sentinel (not the other user's), proving no race-condition leak.
        """
        results: dict[str, tuple[int, str, str]] = {}
        barrier = threading.Barrier(2)

        def worker(user_id: str, marker: str) -> None:
            # Wait for both threads so writes happen truly concurrently.
            barrier.wait(timeout=10)
            cmd = (
                f"touch /workspace/{marker} && ls /workspace"
            )
            res = self._run_proot(cmd, user_id)
            results[user_id] = (res.returncode, res.stdout, res.stderr)

        t_alice = threading.Thread(target=worker, args=(ALICE, NEW_ALICE_FILE))
        t_bob = threading.Thread(target=worker, args=(BOB, NEW_BOB_FILE))
        t_alice.start()
        t_bob.start()
        t_alice.join(timeout=20)
        t_bob.join(timeout=20)

        for thread, marker in ((t_alice, ALICE), (t_bob, BOB)):
            self.assertFalse(
                thread.is_alive(), msg=f"{marker}'s worker thread still alive"
            )

        rc_a, out_a, err_a = results[ALICE]
        rc_b, out_b, err_b = results[BOB]
        self.assertEqual(rc_a, 0, msg=f"alice stderr={err_a}")
        self.assertEqual(rc_b, 0, msg=f"bob stderr={err_b}")

        # alice must see her own new file + her own pre-existing sentinel,
        # but never bob's.
        self.assertIn(NEW_ALICE_FILE, out_a)
        self.assertIn(SENTINEL_ALICE_WORKSPACE, out_a)
        self.assertNotIn(NEW_BOB_FILE, out_a)
        self.assertNotIn(SENTINEL_BOB_WORKSPACE, out_a)

        # bob symmetric
        self.assertIn(NEW_BOB_FILE, out_b)
        self.assertIn(SENTINEL_BOB_WORKSPACE, out_b)
        self.assertNotIn(NEW_ALICE_FILE, out_b)
        self.assertNotIn(SENTINEL_ALICE_WORKSPACE, out_b)


if __name__ == "__main__":
    unittest.main()