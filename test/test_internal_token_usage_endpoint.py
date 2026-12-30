"""`POST /api/v1/internal/token_usage` 的落库口径。

这个接口有两个调用方：agent gateway（chat 流结束）与 Console 的任务中心
（direct-llm 跑完一次任务）。它以前自己拼行，缺的字段被 ``int(... or 0)``
写成 0 —— Console 的 Token 页会把 0 渲染成「没消耗 prompt token」这种不存在的结论。
现在统一走 :func:`gateway.usage_recorder.record_token_usage`，口径只有一份。

锁的是：

1. **拆分拿不到就留 NULL**，不写 0；
2. **多模型分布进 per_model**，model 列记 token 最多的那个；
3. **没有数量就不落行** —— 没有数量就没有「消耗」这一事实；
4. 老形状（model + total_tokens）照样落一行，不因为换了入口就丢账。

跑法：``.venv311/bin/python -m unittest test.test_internal_token_usage_endpoint``
"""

from __future__ import annotations

import asyncio
import json
import os
import sqlite3
import sys
import tempfile
import unittest
from contextlib import contextmanager


REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


class InternalTokenUsageEndpointTest(unittest.TestCase):
    """跑在临时 SQLite 上 —— 不碰 data/dev.db。"""

    @classmethod
    def setUpClass(cls) -> None:
        cls._tmpdir = tempfile.TemporaryDirectory()
        cls._db_path = os.path.join(cls._tmpdir.name, "internal_token_usage.db")
        # 网关模块在 import 时做 fail-fast 认证断言，本地跑要显式声明。
        os.environ.setdefault("AUTH_REQUIRED", "false")

        if REPO_ROOT not in sys.path:
            sys.path.insert(0, REPO_ROOT)

        import db.database as _db

        cls._db = _db

        from gateway.unified_main import internal_record_token_usage

        cls._record = staticmethod(internal_record_token_usage)

    @classmethod
    def tearDownClass(cls) -> None:
        cls._tmpdir.cleanup()

    @contextmanager
    def _isolated_db(self):
        """把 db.database 的引擎临时绑到本测试的临时 SQLite，退出时还原。

        ``db.database`` 把 engine / sessionmaker 缓存在 module-global 里，整套一起跑时
        早已被别的测试模块绑到别处，只改环境变量不生效 —— 必须清掉 cache 才会重新读
        ``DATABASE_URL``（同 ``tests/test_judgement.py``）。
        """
        saved_url = os.environ.get("DATABASE_URL")
        saved_engine, saved_factory = self._db._engine, self._db._SessionLocal
        os.environ["DATABASE_URL"] = f"sqlite:///{self._db_path}"
        self._db._engine = None
        self._db._SessionLocal = None
        try:
            self._db.init_db()
            yield
        finally:
            if self._db._engine is not None:
                self._db._engine.dispose()
            self._db._engine, self._db._SessionLocal = saved_engine, saved_factory
            if saved_url is None:
                os.environ.pop("DATABASE_URL", None)
            else:
                os.environ["DATABASE_URL"] = saved_url

    def _post(self, body: dict) -> dict:
        return asyncio.run(self._record(body))

    def _rows(self, conv: str) -> list[tuple]:
        conn = sqlite3.connect(self._db_path)
        try:
            return list(
                conn.execute(
                    "SELECT conversation_id, tenant_id, tenant_uuid, provider, model,"
                    " prompt_tokens, completion_tokens, cache_hit_tokens, cache_miss_tokens,"
                    " total_tokens, is_mock, per_model FROM token_usage"
                    " WHERE conversation_id = ? ORDER BY id",
                    (conv,),
                )
            )
        finally:
            conn.close()

    # ------------------------------------------------------------ Console 形状

    def test_console_shape_keeps_splits_null(self) -> None:
        """direct-llm 只给 {模型名: 总量} —— 拆分列必须是 NULL，不是 0。"""
        with self._isolated_db():
            result = self._post({
                "conversation_id": "test-conv-console",
                "tenant_id": "tenant-1",
                "agent_name": "sales-agent",
                "token_total": {"deepseek-chat": 268},
            })

        self.assertTrue(result["ok"])
        row = self._rows("test-conv-console")[0]
        self.assertEqual("deepseek-chat", row[4])
        self.assertEqual("deepseek", row[3], "vendor 按模型名前缀推，认不出就用前缀本身")
        self.assertIsNone(row[5], "prompt 拿不到就留 NULL —— 0 会被读成「没消耗」")
        self.assertIsNone(row[6])
        self.assertIsNone(row[7])
        self.assertIsNone(row[8])
        self.assertEqual(268, row[9])
        self.assertEqual(0, row[10])
        self.assertIsNone(row[11], "单模型不需要 per_model")

    def test_multi_model_distribution_goes_to_per_model(self) -> None:
        with self._isolated_db():
            self._post({
                "conversation_id": "test-conv-multi",
                "agent_name": "sales-agent",
                "token_total": {"deepseek-chat": 200, "gpt-4o-mini": 300},
            })

        row = self._rows("test-conv-multi")[0]
        self.assertEqual(500, row[9], "总量是各模型之和")
        self.assertEqual("gpt-4o-mini", row[4], "model 列记 token 最多的那个")
        self.assertEqual(
            {"deepseek-chat": 200, "gpt-4o-mini": 300}, json.loads(row[11])
        )

    def test_no_usage_writes_no_row(self) -> None:
        """没有数量就没有「消耗」这一事实 —— 不写 0 行。"""
        with self._isolated_db():
            result = self._post({
                "conversation_id": "test-conv-empty",
                "agent_name": "sales-agent",
                "token_total": {},
            })

        self.assertFalse(result["ok"])
        self.assertEqual([], self._rows("test-conv-empty"))

    # ------------------------------------------------------- agent gateway 形状

    def test_legacy_shape_still_records_with_splits(self) -> None:
        """agent gateway 报的是 model + total + 拆分 —— 三个都要落下来。

        这里不报 user_id：token_usage.user_id 是 users 表的外键，报一个那边不存在的
        id 会让整行落不下来（落库异常被吞成 WARNING，消耗就此消失）。Console 那条
        路上没有可用的同源 id，所以干脆不报 —— 拿不到就留空。
        """
        with self._isolated_db():
            result = self._post({
                "conversation_id": "test-conv-legacy",
                "tenant_id": "42",
                "tenant_uuid": "6daf1ce0-0000-4000-8000-000000000001",
                "agent_name": "销售分析",
                "provider": "openai",
                "model": "gpt-4o-mini",
                "prompt_tokens": 820,
                "completion_tokens": 340,
                "total_tokens": 1160,
            })

        self.assertTrue(result["ok"])
        row = self._rows("test-conv-legacy")[0]
        self.assertEqual("42", row[1])
        self.assertEqual("6daf1ce0-0000-4000-8000-000000000001", row[2])
        self.assertEqual("openai", row[3], "调用方自己知道 vendor 时用它报的")
        self.assertEqual(820, row[5])
        self.assertEqual(340, row[6])
        self.assertEqual(1160, row[9])

    def test_legacy_shape_without_model_still_records(self) -> None:
        """模型名拿不到时记 unknown —— 是「不知道」，但消耗是真的，不能丢。"""
        with self._isolated_db():
            result = self._post({
                "conversation_id": "test-conv-nomodel",
                "agent_name": "销售分析",
                "total_tokens": 120,
            })

        self.assertTrue(result["ok"])
        row = self._rows("test-conv-nomodel")[0]
        self.assertEqual("unknown", row[4])
        self.assertEqual(120, row[9])

    def test_mock_row_is_kept_and_marked(self) -> None:
        """mock 照留痕、不进账：is_mock=1、total=0（mock 路径确实没调 provider）。"""
        with self._isolated_db():
            result = self._post({
                "conversation_id": "test-conv-mock",
                "agent_name": "sales-agent",
                "is_mock": True,
            })

        self.assertTrue(result["ok"])
        row = self._rows("test-conv-mock")[0]
        self.assertEqual("mock", row[3])
        self.assertEqual(0, row[9])
        self.assertEqual(1, row[10])


if __name__ == "__main__":
    unittest.main()
