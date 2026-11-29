"""Tests for 用量计量埋点 —— token_usage 的租户归属与 mock 识别。

锁的是三件事：

1. **mock 的字符数不是 token** —— mock 旁路报的是回复字符数，混进 token 计数
   就是单位错了。帧里出现 mock 标记时，token 计数必须是空的。
2. **mock 照留痕、不进账** —— 这一行仍然要落库并标 ``is_mock=1``；
   真把 mock 流量抹掉，就再也说不清线上有多少消耗是假的。
3. **租户键拿不到就留空** —— 没有依据的键比空键更糟。

跑法：``.venv311/bin/python -m unittest test.test_usage_token_recording``
"""

from __future__ import annotations

import json
import os
import sqlite3
import tempfile
import unittest


REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def _frame(payload: dict) -> str:
    return "data: " + json.dumps(payload, ensure_ascii=False) + "\n\n"


class UsageTokenRecordingTest(unittest.TestCase):
    """跑在临时 SQLite 上 —— 不碰 data/dev.db。"""

    @classmethod
    def setUpClass(cls) -> None:
        cls._tmpdir = tempfile.TemporaryDirectory()
        cls._db_path = os.path.join(cls._tmpdir.name, "usage_check.db")
        os.environ["DATABASE_URL"] = f"sqlite:///{cls._db_path}"
        # 网关模块在 import 时做 fail-fast 认证断言，本地跑要显式声明。
        os.environ.setdefault("AUTH_REQUIRED", "false")

        import sys

        if REPO_ROOT not in sys.path:
            sys.path.insert(0, REPO_ROOT)

        from db import init_db

        init_db()  # 迁移到 head

        from gateway.unified_main import (
            _extract_token_total,
            _is_mock_token_frame,
            _record_token_usage,
        )

        cls._extract_token_total = staticmethod(_extract_token_total)
        cls._is_mock_token_frame = staticmethod(_is_mock_token_frame)
        cls._record_token_usage = staticmethod(_record_token_usage)

    @classmethod
    def tearDownClass(cls) -> None:
        cls._tmpdir.cleanup()

    def _rows(self) -> list[tuple]:
        conn = sqlite3.connect(self._db_path)
        try:
            return list(
                conn.execute(
                    "SELECT conversation_id, tenant_id, tenant_uuid, provider, model,"
                    " total_tokens, is_mock, per_model FROM token_usage"
                    " WHERE conversation_id LIKE 'test-conv-%' ORDER BY id"
                )
            )
        finally:
            conn.close()

    # ---------------------------------------------------------------- 帧解析

    def test_mock_frame_yields_no_token_count(self) -> None:
        """新 mock 帧：token_total 空 + mock_chars —— 没有 token 计数。"""
        raw = _frame({"type": "end", "token_total": {}, "mock_chars": 480})
        self.assertEqual(self._extract_token_total(raw), {})
        self.assertTrue(self._is_mock_token_frame(raw))

    def test_legacy_mock_frame_yields_no_token_count(self) -> None:
        """旧 mock 帧把字符数塞在 token_total 里 —— 也不能当 token 收。"""
        raw = _frame({"type": "end", "token_total": {"mock_chat_chars": 480}})
        self.assertEqual(self._extract_token_total(raw), {})
        self.assertTrue(self._is_mock_token_frame(raw))

    def test_real_frame_keeps_token_counts(self) -> None:
        raw = _frame(
            {"type": "end", "token_total": {"deepseek-chat": 1200, "qwen-plus": 300}}
        )
        self.assertEqual(
            self._extract_token_total(raw), {"deepseek-chat": 1200, "qwen-plus": 300}
        )
        self.assertFalse(self._is_mock_token_frame(raw))

    # ---------------------------------------------------------------- 落库

    def test_mock_row_is_recorded_and_marked(self) -> None:
        """mock 行照收照留痕：is_mock=1、total_tokens=0（mock 确实没调 provider）。"""
        self._record_token_usage(
            "test-conv-mock",
            None,
            "agent-a",
            {},
            tenant={"tenant_id": 42, "tenant_uuid": "6daf1ce0-0000-4000-8000-000000000001"},
            is_mock=True,
        )
        row = [r for r in self._rows() if r[0] == "test-conv-mock"][0]
        self.assertEqual(row[3], "mock")
        self.assertEqual(row[5], 0)
        self.assertEqual(row[6], 1)
        # 字符数不是消耗量，不进表
        self.assertIsNone(row[7])

    def test_real_row_records_tenant_and_model_distribution(self) -> None:
        self._record_token_usage(
            "test-conv-real",
            None,
            "agent-a",
            {"deepseek-chat": 1200, "qwen-plus": 300},
            tenant={"tenant_id": 42, "tenant_uuid": "6daf1ce0-0000-4000-8000-000000000001"},
        )
        row = [r for r in self._rows() if r[0] == "test-conv-real"][0]
        self.assertEqual(row[1], "42")
        self.assertEqual(row[2], "6daf1ce0-0000-4000-8000-000000000001")
        self.assertEqual(row[5], 1500)
        self.assertEqual(row[6], 0)
        # 完整模型分布留着，阶段 1 按 model 计价时用
        self.assertEqual(
            json.loads(row[7]), {"deepseek-chat": 1200, "qwen-plus": 300}
        )

    def test_missing_tenant_stays_empty(self) -> None:
        """租户拿不到就留空 —— 猜出来的键会把两家公司的消耗混到一起。"""
        self._record_token_usage(
            "test-conv-notenant", None, "agent-a", {"deepseek-chat": 10}, tenant=None
        )
        row = [r for r in self._rows() if r[0] == "test-conv-notenant"][0]
        self.assertIsNone(row[1])
        self.assertIsNone(row[2])

    def test_malformed_tenant_does_not_raise(self) -> None:
        """计量失败不让业务失败 —— 传进来的东西形状不对也不能把异常抛回业务。

        tenant 不是 dict 时 ``.get`` 会抛 AttributeError，而它发生在落库之前；
        只把落库包在 try 里不算数 —— 那样异常照样一路抛回 chat 请求。
        """
        self._record_token_usage(
            "test-conv-badtenant", None, "agent-a", {"deepseek-chat": 10}, tenant="not-a-dict"
        )
        row = [r for r in self._rows() if r[0] == "test-conv-badtenant"][0]
        # 拿不到就留空，不猜
        self.assertIsNone(row[1])
        self.assertIsNone(row[2])

    # ------------------------------------------------- BizGen 委托调用这一跳

    def _bb_rows(self, endpoint: str) -> list[tuple]:
        conn = sqlite3.connect(self._db_path)
        try:
            return list(
                conn.execute(
                    "SELECT conversation_id, tenant_id, tenant_uuid, provider, model,"
                    " prompt_tokens, completion_tokens, total_tokens, is_mock"
                    " FROM token_usage WHERE conversation_id = ? ORDER BY id",
                    (f"bizgen:{endpoint}",),
                )
            )
        finally:
            conn.close()

    def _principal(self) -> dict:
        return {
            "auth_mode": "jwt",
            "subject": "user-77",
            "tenant_id": 42,
            "raw": {"tenant_uuid": "6daf1ce0-0000-4000-8000-000000000001"},
        }

    def test_businessbuilder_call_records_full_split(self) -> None:
        """BizGen 委托调用这一跳以前完全没被计量 —— usage 被整段丢掉。

        provider 报了 prompt/completion/total，就该三个都落下来：
        阶段 1 按 model 计价时缺拆分就只能按总量粗算。
        """
        from gateway.businessbuilder_integration import _record_integration_usage

        before = len(self._bb_rows("layout"))
        _record_integration_usage(
            self._principal(),
            "layout",
            {
                "model": "deepseek-chat",
                "prompt_tokens": 820,
                "completion_tokens": 340,
                "total_tokens": 1160,
            },
        )
        rows = self._bb_rows("layout")
        self.assertEqual(len(rows), before + 1)
        row = rows[-1]
        self.assertEqual(row[0], "bizgen:layout")
        self.assertEqual(row[1], "42")
        self.assertEqual(row[2], "6daf1ce0-0000-4000-8000-000000000001")
        self.assertEqual(row[3], "deepseek")
        self.assertEqual(row[4], "deepseek-chat")
        self.assertEqual(row[5], 820)
        self.assertEqual(row[6], 340)
        self.assertEqual(row[7], 1160)
        self.assertEqual(row[8], 0)

    def test_businessbuilder_call_without_provider_usage_writes_no_row(self) -> None:
        """provider 没报用量就不写这一行 —— 写 0 等于断言「没消耗」。"""
        from gateway.businessbuilder_integration import _record_integration_usage

        before = len(self._bb_rows("content"))
        _record_integration_usage(
            self._principal(),
            "content",
            {"model": "deepseek-chat", "prompt_tokens": None, "completion_tokens": None,
             "total_tokens": None},
        )
        self.assertEqual(len(self._bb_rows("content")), before)

    def test_businessbuilder_call_derives_total_from_split(self) -> None:
        """provider 只报拆分没报 total 时，total = prompt + completion。"""
        from gateway.businessbuilder_integration import _record_integration_usage

        before = len(self._bb_rows("suggestions"))
        _record_integration_usage(
            self._principal(),
            "suggestions",
            {
                "model": "deepseek-chat",
                "prompt_tokens": 100,
                "completion_tokens": 20,
                "total_tokens": None,
            },
        )
        rows = self._bb_rows("suggestions")
        self.assertEqual(len(rows), before + 1)
        row = rows[-1]
        self.assertEqual(row[5], 100)
        self.assertEqual(row[6], 20)
        self.assertEqual(row[7], 120)

    def test_businessbuilder_call_missing_tenant_uuid_stays_empty(self) -> None:
        """tenant_uuid 拿不到就留空 —— 不拿 tenant_id 顶替。"""
        from gateway.businessbuilder_integration import _record_integration_usage

        principal = self._principal()
        principal["raw"] = {}
        before = len(self._bb_rows("suggestions"))
        _record_integration_usage(
            principal,
            "suggestions",
            {"model": "deepseek-chat", "prompt_tokens": 10, "completion_tokens": 5,
             "total_tokens": 15},
        )
        rows = self._bb_rows("suggestions")
        self.assertEqual(len(rows), before + 1)
        self.assertEqual(rows[-1][1], "42")
        self.assertIsNone(rows[-1][2])


if __name__ == "__main__":
    unittest.main()
