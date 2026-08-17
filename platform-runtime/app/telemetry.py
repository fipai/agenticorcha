from __future__ import annotations

from dataclasses import dataclass
from typing import Dict, Optional


@dataclass
class RuntimeTelemetry:
    requests_total: int = 0
    execute_total: int = 0
    trigger_total: int = 0

    def record(self, kind: str) -> None:
        self.requests_total += 1
        if kind == "execute":
            self.execute_total += 1
        elif kind == "trigger":
            self.trigger_total += 1

    def render_prometheus(self) -> str:
        return "\n".join(
            [
                "# HELP runtime_requests_total Total runtime requests",
                "# TYPE runtime_requests_total counter",
                f"runtime_requests_total {self.requests_total}",
                "# HELP runtime_execute_total Total runtime execute calls",
                "# TYPE runtime_execute_total counter",
                f"runtime_execute_total {self.execute_total}",
                "# HELP runtime_trigger_total Total runtime trigger dispatch calls",
                "# TYPE runtime_trigger_total counter",
                f"runtime_trigger_total {self.trigger_total}",
                "",
            ]
        )


def extract_trace_context(headers: Dict[str, str]) -> Dict[str, Optional[str]]:
    return {
        "trace_id": headers.get("x-trace-id"),
        "run_id": headers.get("x-run-id"),
        "parent_run_id": headers.get("x-parent-run-id"),
    }


_TELEMETRY: RuntimeTelemetry | None = None


def get_runtime_telemetry() -> RuntimeTelemetry:
    global _TELEMETRY
    if _TELEMETRY is None:
        _TELEMETRY = RuntimeTelemetry()
    return _TELEMETRY
