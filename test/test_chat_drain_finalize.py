"""Tests that chat drain tickets release even when cancel hangs."""

from __future__ import annotations

import asyncio
import unittest

from agent_gateway import _finalize_chat_stream, _release_drain_ticket
from graceful_shutdown import DrainManager


class TestChatDrainFinalize(unittest.TestCase):
    def test_release_even_when_cancelled_task_ignores_cancel(self) -> None:
        async def run() -> None:
            manager = DrainManager()
            ticket = await manager.reserve()
            self.assertEqual((await manager.status()).inflight_count, 1)

            started = asyncio.Event()
            stuck = asyncio.get_running_loop().create_future()

            async def stubborn() -> None:
                started.set()
                try:
                    await asyncio.sleep(3600)
                except asyncio.CancelledError:
                    # Simulate a worker that swallows cancel and stays blocked.
                    task = asyncio.current_task()
                    if task is not None and hasattr(task, "uncancel"):
                        task.uncancel()
                    await stuck

            task = asyncio.create_task(stubborn())
            await started.wait()
            await _finalize_chat_stream(task, ticket, cancel_timeout=0.05)

            self.assertEqual((await manager.status()).inflight_count, 0)
            self.assertFalse(task.done())
            stuck.set_result(None)
            await asyncio.gather(task, return_exceptions=True)

        asyncio.run(run())

    def test_release_when_task_already_done(self) -> None:
        async def run() -> None:
            manager = DrainManager()
            ticket = await manager.reserve()

            async def quick() -> None:
                return None

            task = asyncio.create_task(quick())
            await task
            await _finalize_chat_stream(task, ticket, cancel_timeout=0.05)
            self.assertEqual((await manager.status()).inflight_count, 0)

        asyncio.run(run())

    def test_release_survives_finalize_task_cancellation(self) -> None:
        """ASGI disconnect cancels the streaming task mid-finalize.

        Without ``asyncio.shield`` on release, inflight_count leaks and
        ``restart-agent`` hits drain timeout.
        """

        async def run() -> None:
            manager = DrainManager()
            ticket = await manager.reserve()
            self.assertEqual((await manager.status()).inflight_count, 1)

            started = asyncio.Event()

            async def worker() -> None:
                started.set()
                try:
                    await asyncio.sleep(3600)
                except asyncio.CancelledError:
                    await asyncio.sleep(0)
                    raise

            task = asyncio.create_task(worker())
            await started.wait()

            finalize_task = asyncio.create_task(
                _finalize_chat_stream(task, ticket, cancel_timeout=1.0)
            )
            # Let finalize call task.cancel() and enter await wait(...).
            await asyncio.sleep(0)
            finalize_task.cancel()
            with self.assertRaises(asyncio.CancelledError):
                await finalize_task

            # Shielded release continues after the awaiter is cancelled.
            await asyncio.sleep(0.05)
            self.assertEqual((await manager.status()).inflight_count, 0)
            await asyncio.gather(task, return_exceptions=True)

        asyncio.run(run())

    def test_worker_finally_release_outside_asgi_cancel_scope(self) -> None:
        """Primary release path: worker task finally, not the SSE generator."""

        async def run() -> None:
            manager = DrainManager()
            ticket = await manager.reserve()

            async def worker() -> None:
                try:
                    await asyncio.sleep(3600)
                except asyncio.CancelledError:
                    raise
                finally:
                    await _release_drain_ticket(ticket)

            task = asyncio.create_task(worker())
            await asyncio.sleep(0)
            task.cancel()
            with self.assertRaises(asyncio.CancelledError):
                await task
            self.assertEqual((await manager.status()).inflight_count, 0)

        asyncio.run(run())


if __name__ == "__main__":
    unittest.main()
