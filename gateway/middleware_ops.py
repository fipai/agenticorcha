"""
Ops middlewares: request-id propagation + in-process Prometheus-style metrics.

设计目标:
  - 零新增依赖 (无 prometheus_client, 无 opentelemetry)
  - 中间件无状态、线程安全 (用 threading.Lock 保护写, 读时拷快照)
  - /metrics 输出标准 Prometheus text format (compatible w/ Prom/Grafana/VM)

Request-id 流程:
  1. 客户端可发 X-Request-ID (≤128 字符, 仅 [a-zA-Z0-9._-])
  2. 否则生成 uuid4
  3. 写入 request.state.request_id + 响应头
  4. 同时挂到 contextvars (供下游 logger / LLM tool_call 关联)

Metrics 维度 (低基数, 安全给 Prometheus):
  - http_requests_total{path,method,status}      Counter
  - http_request_duration_seconds{path,method}  Histogram (5 buckets)
  - http_in_flight_requests                     Gauge
  - http_requests_errors_total{path,method,status_class}  Counter (5xx)

`path` 走 Starlette route template (e.g. "/api/v1/skills/{skill_id}"),不是真实 URL,
避免高基数 (否则 /api/v1/sessions/<uuid> 会撑爆 label set)。

P3-2 范围 (Phase 4 运维 + trace).
"""

from __future__ import annotations

import re
import threading
import time
import uuid
from collections import defaultdict
from contextvars import ContextVar
from typing import Awaitable, Callable, Iterable

from starlette.middleware.base import BaseHTTPMiddleware
from starlette.requests import Request
from starlette.responses import Response
from starlette.routing import Match
from starlette.types import ASGIApp

_REQUEST_ID_HEADER = "X-Request-ID"
_REQUEST_ID_VAR: ContextVar[str | None] = ContextVar("request_id", default=None)
_ALLOWED_ID = re.compile(r"^[A-Za-z0-9._\-]{1,128}$")


def current_request_id() -> str | None:
    """下游 logger / LLM tool_call 调用, 拿当前请求的 request_id."""
    return _REQUEST_ID_VAR.get()


def _safe_request_id(raw: str | None) -> str:
    """校验客户端送来的 X-Request-ID; 不合法就生成新 uuid4."""
    if raw and _ALLOWED_ID.match(raw):
        return raw
    return uuid.uuid4().hex


def _route_template(request: Request) -> str:
    """返回 Starlette route 模板路径, 例如 '/api/v1/skills/{skill_id}'."""
    router = request.app.router
    for route in router.routes:
        match, _ = route.matches(request.scope)
        if match == Match.FULL:
            return getattr(route, "path", request.url.path)
    # 没匹配到 (404 路由), 用真实路径, label 高基数被接受 (Prometheus 也会拒)
    return request.url.path


# ──────────────────────────────────────────────────────────────────────────
#  Metrics registry (in-process, thread-safe)
# ──────────────────────────────────────────────────────────────────────────

class _Counter:
    __slots__ = ("_value", "_lock")

    def __init__(self) -> None:
        self._value = 0.0
        self._lock = threading.Lock()

    def inc(self, n: float = 1.0) -> None:
        with self._lock:
            self._value += n

    @property
    def value(self) -> float:
        with self._lock:
            return self._value


class _Gauge:
    __slots__ = ("_value", "_lock")

    def __init__(self) -> None:
        self._value = 0.0
        self._lock = threading.Lock()

    def inc(self, n: float = 1.0) -> None:
        with self._lock:
            self._value += n

    def dec(self, n: float = 1.0) -> None:
        with self._lock:
            self._value -= n

    @property
    def value(self) -> float:
        with self._lock:
            return self._value


class _Histogram:
    """Fixed-bucket histogram. 不预先分桶 (避免大 label),buckets 由 _le 字符串固化。"""

    # 5 buckets, 覆盖 ms 级到 30s: 0.05 / 0.1 / 0.5 / 2 / +Inf
    DEFAULT_BUCKETS: tuple[float, ...] = (0.05, 0.1, 0.5, 2.0, 5.0)

    def __init__(self, buckets: Iterable[float] = DEFAULT_BUCKETS) -> None:
        b = sorted(set(buckets))
        # 兜底: 至少 1 个 bucket, 不然 +Inf 桶的位置计算会乱
        if not b:
            b = [0.05, 0.5, 5.0]
        self._buckets: tuple[float, ...] = tuple(b)
        self._lock = threading.Lock()
        # 各 label 维度的桶计数 + sum + count
        # 存成 dict-of-dicts: _data[(path, method)] = {"buckets": [...], "sum": 0.0, "count": 0}
        self._data: dict[tuple[str, str], dict[str, float]] = {}

    def observe(self, value: float, label: tuple[str, str]) -> None:
        key = label
        with self._lock:
            d = self._data.get(key)
            if d is None:
                d = {
                    **{f"le_{b}": 0.0 for b in self._buckets},
                    "le_inf": 0.0,
                    "sum": 0.0,
                    "count": 0.0,
                }
                self._data[key] = d
            for b in self._buckets:
                if value <= b:
                    d[f"le_{b}"] += 1.0
            d["le_inf"] += 1.0
            d["sum"] += value
            d["count"] += 1.0

    def snapshot(self) -> dict[tuple[str, str], dict[str, float]]:
        with self._lock:
            # 浅拷, 返回 label -> bucket dict
            return {k: dict(v) for k, v in self._data.items()}

    def observe(self, value: float, label: tuple[str, str]) -> None:
        key = label
        with self._lock:
            d = self._data.get(key)
            if d is None:
                d = {
                    **{f"le_{b}": 0.0 for b in self._buckets},
                    "le_inf": 0.0,
                    "sum": 0.0,
                    "count": 0.0,
                }
                self._data[key] = d
            for b in self._buckets:
                if value <= b:
                    d[f"le_{b}"] += 1.0
            d["le_inf"] += 1.0
            d["sum"] += value
            d["count"] += 1.0

    def snapshot(self) -> dict[tuple[str, str], dict[str, float]]:
        with self._lock:
            # 浅拷, 返回 label -> bucket dict
            return {k: dict(v) for k, v in self._data.items()}


# ── 全局单例 ──

class MetricsRegistry:
    """进程级 metrics 注册表。读多写少, lock 只保护 write;读快照不需要 lock."""

    http_requests_total: dict[tuple[str, str, str], _Counter] = defaultdict(_Counter)
    http_request_errors_total: dict[tuple[str, str, str], _Counter] = defaultdict(_Counter)
    http_in_flight_requests: _Gauge = _Gauge()
    http_request_duration_seconds: _Histogram = _Histogram()


# ──────────────────────────────────────────────────────────────────────────
#  Middleware: RequestId
# ──────────────────────────────────────────────────────────────────────────

class RequestIdMiddleware(BaseHTTPMiddleware):
    """注入 / 透传 X-Request-ID, 并挂到 contextvars."""

    async def dispatch(self, request: Request, call_next: Callable[[Request], Awaitable[Response]]) -> Response:
        rid = _safe_request_id(request.headers.get(_REQUEST_ID_HEADER))
        request.state.request_id = rid
        token = _REQUEST_ID_VAR.set(rid)
        try:
            response = await call_next(request)
        finally:
            _REQUEST_ID_VAR.reset(token)
        response.headers[_REQUEST_ID_HEADER] = rid
        return response


# ──────────────────────────────────────────────────────────────────────────
#  Middleware: Metrics
# ──────────────────────────────────────────────────────────────────────────

_STATUS_CLASS = lambda c: f"{c // 100}xx"  # noqa: E731


class MetricsMiddleware(BaseHTTPMiddleware):
    """记录每个请求的 count / duration / in-flight. 跳过 /metrics 自身避免递归."""

    SKIP_PATHS = frozenset({"/metrics", "/health", "/openapi.json"})

    async def dispatch(self, request: Request, call_next: Callable[[Request], Awaitable[Response]]) -> Response:
        if request.url.path in self.SKIP_PATHS:
            return await call_next(request)

        path = _route_template(request)
        method = request.method
        reg = MetricsRegistry
        reg.http_in_flight_requests.inc()
        t0 = time.perf_counter()
        try:
            response = await call_next(request)
        finally:
            elapsed = time.perf_counter() - t0
            reg.http_in_flight_requests.dec()

        status = response.status_code
        reg.http_requests_total[(path, method, str(status))].inc()
        if status >= 500:
            reg.http_request_errors_total[(path, method, _STATUS_CLASS(status))].inc()
        reg.http_request_duration_seconds.observe(elapsed, (path, method))

        return response


# ──────────────────────────────────────────────────────────────────────────
#  Prometheus text format 渲染
# ──────────────────────────────────────────────────────────────────────────

_PROM_HELP = """\
# HELP http_requests_total Total HTTP requests processed.
# TYPE http_requests_total counter
"""
_PROM_HELP_ERRORS = """\
# HELP http_request_errors_total HTTP responses with status >= 500.
# TYPE http_request_errors_total counter
"""
_PROM_HELP_INFLIGHT = """\
# HELP http_in_flight_requests In-flight HTTP requests.
# TYPE http_in_flight_requests gauge
"""
_PROM_HELP_DURATION = """\
# HELP http_request_duration_seconds Request duration in seconds.
# TYPE http_request_duration_seconds histogram
"""


def _escape(s: str) -> str:
    return s.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")


def render_prometheus() -> str:
    """渲染成 Prometheus 0.0.4 text format. 无外部依赖."""
    reg = MetricsRegistry
    out: list[str] = []

    # http_requests_total
    out.append(_PROM_HELP)
    for (path, method, status), counter in sorted(reg.http_requests_total.items()):
        out.append(
            f'http_requests_total{{path="{_escape(path)}",method="{method}",status="{status}"}} {counter.value:.0f}'
        )

    # http_request_errors_total
    out.append(_PROM_HELP_ERRORS)
    for (path, method, status_class), counter in sorted(reg.http_request_errors_total.items()):
        out.append(
            f'http_request_errors_total{{path="{_escape(path)}",method="{method}",status_class="{status_class}"}} {counter.value:.0f}'
        )

    # http_in_flight_requests
    out.append(_PROM_HELP_INFLIGHT)
    out.append(f"http_in_flight_requests {reg.http_in_flight_requests.value:.0f}")

    # http_request_duration_seconds (histogram)
    out.append(_PROM_HELP_DURATION)
    snap = reg.http_request_duration_seconds.snapshot()
    for (path, method), bucket in sorted(snap.items()):
        le_inf = bucket["le_inf"]
        if le_inf == 0:
            continue  # 没观测过
        # 桶值累加 (Prometheus 期望 cumulative)
        for b in MetricsRegistry.http_request_duration_seconds._buckets:  # noqa: SLF001
            v = bucket[f"le_{b}"]
            out.append(
                f'http_request_duration_seconds_bucket{{path="{_escape(path)}",method="{method}",le="{b}"}} {v:.3f}'
            )
        out.append(
            f'http_request_duration_seconds_bucket{{path="{_escape(path)}",method="{method}",le="+Inf"}} {le_inf:.3f}'
        )
        out.append(
            f'http_request_duration_seconds_sum{{path="{_escape(path)}",method="{method}"}} {bucket["sum"]:.6f}'
        )
        out.append(
            f'http_request_duration_seconds_count{{path="{_escape(path)}",method="{method}"}} {int(bucket["count"])}'
        )

    # 自监控: 单进程 uptime 之类的可以补, 暂不加
    return "\n".join(out) + "\n"
