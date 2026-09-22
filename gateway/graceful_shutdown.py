"""Small in-process drain manager used by the agent service."""

from __future__ import annotations

import asyncio
from contextlib import asynccontextmanager
from dataclasses import dataclass
from typing import AsyncIterator


@dataclass(frozen=True)
class DrainStatus:
    draining: bool
    inflight_count: int

    @property
    def ready(self) -> bool:
        return not self.draining

    def as_dict(self) -> dict[str, bool | int]:
        return {
            "draining": self.draining,
            "inflight_count": self.inflight_count,
            "ready": self.ready,
        }


class DrainRejectedError(RuntimeError):
    """Raised when a new business request arrives while draining."""


class DrainTicket:
    """One in-flight request reservation."""

    def __init__(self, manager: DrainManager) -> None:
        self._manager = manager
        self._released = False

    async def release(self) -> None:
        if self._released:
            return
        self._released = True
        await self._manager.release()

    async def __aenter__(self) -> DrainTicket:
        return self

    async def __aexit__(self, exc_type, exc, tb) -> None:  # type: ignore[no-untyped-def]
        del exc_type, exc, tb
        await self.release()


class DrainManager:
    """Track in-flight business requests and expose drain state."""

    def __init__(self) -> None:
        self._draining = False
        self._inflight_count = 0
        self._condition = asyncio.Condition()

    async def start_draining(self) -> DrainStatus:
        async with self._condition:
            self._draining = True
            self._condition.notify_all()
            return self.status_unlocked()

    async def stop_draining(self) -> DrainStatus:
        async with self._condition:
            self._draining = False
            self._condition.notify_all()
            return self.status_unlocked()

    async def status(self) -> DrainStatus:
        async with self._condition:
            return self.status_unlocked()

    def status_unlocked(self) -> DrainStatus:
        return DrainStatus(
            draining=self._draining,
            inflight_count=self._inflight_count,
        )

    async def reserve(self, *, reject_if_draining: bool = True) -> DrainTicket:
        async with self._condition:
            if reject_if_draining and self._draining:
                raise DrainRejectedError("service is draining")
            self._inflight_count += 1
            return DrainTicket(self)

    @asynccontextmanager
    async def track(self, *, reject_if_draining: bool = True) -> AsyncIterator[None]:
        ticket = await self.reserve(reject_if_draining=reject_if_draining)
        try:
            yield
        finally:
            await ticket.release()

    async def release(self) -> None:
        async with self._condition:
            if self._inflight_count <= 0:
                return
            self._inflight_count -= 1
            if self._inflight_count == 0:
                self._condition.notify_all()

    async def wait_for_zero(self, timeout: float | None = None) -> bool:
        async def _wait() -> None:
            async with self._condition:
                await self._condition.wait_for(lambda: self._inflight_count == 0)

        try:
            if timeout is None:
                await _wait()
            else:
                await asyncio.wait_for(_wait(), timeout=timeout)
        except TimeoutError:
            return False
        return True
