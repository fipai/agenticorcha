import unittest

from checkpoint_pg_logging import (
    build_aput_extra,
    build_aput_writes_extra,
    merge_pool_timing_extra,
)


class _FakePool:
    def get_stats(self) -> dict[str, int]:
        return {
            "pool_size": 10,
            "pool_available": 7,
            "requests_waiting": 0,
        }


class CheckpointPgLoggingTests(unittest.TestCase):
    def test_build_aput_extra_includes_sizes(self) -> None:
        config = {
            "configurable": {
                "thread_id": "t1",
                "checkpoint_id": "parent-1",
            }
        }
        checkpoint = {
            "id": "cp-1",
            "channel_values": {"messages": [{"content": "hello"}]},
        }
        metadata = {"step": 3, "source": "loop"}

        extra = build_aput_extra(config, checkpoint, metadata)

        self.assertEqual(extra["checkpoint_id"], "cp-1")
        self.assertEqual(extra["parent_checkpoint_id"], "parent-1")
        self.assertEqual(extra["channel_keys"], ["messages"])
        self.assertGreater(extra["approx_checkpoint_bytes"], 0)
        self.assertGreater(extra["approx_channel_values_bytes"], 0)
        self.assertEqual(extra["metadata_step"], 3)
        self.assertEqual(extra["metadata_source"], "loop")

    def test_build_aput_writes_extra_includes_channel_bytes(self) -> None:
        config = {"configurable": {"checkpoint_id": "cp-2"}}
        writes = (("messages", "abc"), ("branch:to:tools", '{"x":1}'))

        extra = build_aput_writes_extra(config, writes, "task-1", "path/a")

        self.assertEqual(extra["write_count"], 2)
        self.assertEqual(extra["channels"], ["messages", "branch:to:tools"])
        self.assertGreater(extra["approx_writes_bytes"], 0)
        self.assertEqual(extra["writes_bytes_by_channel"]["messages"], 3)
        self.assertGreater(extra["writes_bytes_by_channel"]["branch:to:tools"], 0)
        self.assertEqual(extra["task_id"], "task-1")
        self.assertEqual(extra["task_path"], "path/a")

    def test_merge_pool_timing_extra(self) -> None:
        merged = merge_pool_timing_extra(
            {"write_count": 1},
            pool=_FakePool(),
            pool_checkout_waited_ms=12.34,
        )

        self.assertEqual(merged["write_count"], 1)
        self.assertEqual(merged["pool_checkout_waited_ms"], 12.3)
        self.assertEqual(merged["pool_size"], 10)
        self.assertEqual(merged["pool_available"], 7)
        self.assertEqual(merged["requests_waiting"], 0)


if __name__ == "__main__":
    unittest.main()
