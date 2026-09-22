"""Tests for PostgreSQL checkpoint parent repair planning."""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

_SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
if str(_SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(_SCRIPTS_DIR))

from checkpoint_parent_repair import (
    CheckpointParentRow,
    ParentRepairUpdate,
    build_repair_plan,
    planned_parent_updates,
    thread_has_self_parent,
)


class TestCheckpointParentRepair(unittest.TestCase):
    def test_planned_parent_updates_fixes_self_parent_chain(self) -> None:
        rows = [
            CheckpointParentRow("t1", "", "cp-1", "cp-1"),
            CheckpointParentRow("t1", "", "cp-2", "cp-2"),
            CheckpointParentRow("t1", "", "cp-3", "cp-3"),
        ]
        self.assertEqual(
            planned_parent_updates(rows),
            [
                ParentRepairUpdate("t1", "", "cp-1", "cp-1", None),
                ParentRepairUpdate("t1", "", "cp-2", "cp-2", "cp-1"),
                ParentRepairUpdate("t1", "", "cp-3", "cp-3", "cp-2"),
            ],
        )

    def test_build_repair_plan_skips_already_correct_threads(self) -> None:
        rows = [
            CheckpointParentRow("t1", "", "cp-1", None),
            CheckpointParentRow("t1", "", "cp-2", "cp-1"),
        ]
        self.assertFalse(thread_has_self_parent(rows))
        self.assertEqual(build_repair_plan(rows), [])

    def test_build_repair_plan_only_targets_self_parent_threads(self) -> None:
        rows = [
            CheckpointParentRow("good", "", "cp-1", None),
            CheckpointParentRow("good", "", "cp-2", "cp-1"),
            CheckpointParentRow("bad", "", "cp-1", "cp-1"),
            CheckpointParentRow("bad", "", "cp-2", "cp-2"),
        ]
        updates = build_repair_plan(rows)
        self.assertEqual({item.thread_id for item in updates}, {"bad"})
        self.assertEqual(len(updates), 2)


if __name__ == "__main__":
    unittest.main()
