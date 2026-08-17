from __future__ import annotations

import time
from collections import defaultdict, deque
from typing import Deque, Dict, Tuple

from fastapi import Request
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse


class TenantRouteRateLimitMiddleware(BaseHTTPMiddleware):
    """Simple tenant+route window rate limit baseline."""

    def __init__(self, app, requests_per_minute: int = 120):
        super().__init__(app)
        self.requests_per_minute = requests_per_minute
        self.window_seconds = 60
        self._buckets: Dict[Tuple[str, str], Deque[float]] = defaultdict(deque)

    async def dispatch(self, request: Request, call_next):
        path = request.url.path
        if not path.startswith("/api/"):
            return await call_next(request)

        tenant_id = request.headers.get("x-tenant-id", "anonymous")
        key = (tenant_id, path)
        now = time.time()
        bucket = self._buckets[key]
        while bucket and now - bucket[0] > self.window_seconds:
            bucket.popleft()
        if len(bucket) >= self.requests_per_minute:
            return JSONResponse(
                status_code=429,
                content={
                    "error": "rate limit exceeded",
                    "tenant_id": tenant_id,
                    "path": path,
                    "limit_per_minute": self.requests_per_minute,
                },
            )
        bucket.append(now)
        return await call_next(request)
