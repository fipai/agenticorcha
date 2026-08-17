from __future__ import annotations

from dataclasses import dataclass


@dataclass
class InfrastructureTelemetry:
    requests_total: int = 0
    auth_verify_total: int = 0
    model_chat_total: int = 0
    vector_query_total: int = 0

    def record(self, kind: str) -> None:
        self.requests_total += 1
        if kind == "auth_verify":
            self.auth_verify_total += 1
        elif kind == "model_chat":
            self.model_chat_total += 1
        elif kind == "vector_query":
            self.vector_query_total += 1

    def render_prometheus(self) -> str:
        return "\n".join(
            [
                "# HELP infrastructure_requests_total Total infrastructure requests",
                "# TYPE infrastructure_requests_total counter",
                f"infrastructure_requests_total {self.requests_total}",
                "# HELP infrastructure_auth_verify_total Total auth verify calls",
                "# TYPE infrastructure_auth_verify_total counter",
                f"infrastructure_auth_verify_total {self.auth_verify_total}",
                "# HELP infrastructure_model_chat_total Total model chat calls",
                "# TYPE infrastructure_model_chat_total counter",
                f"infrastructure_model_chat_total {self.model_chat_total}",
                "# HELP infrastructure_vector_query_total Total vector query calls",
                "# TYPE infrastructure_vector_query_total counter",
                f"infrastructure_vector_query_total {self.vector_query_total}",
                "",
            ]
        )


_TELEMETRY: InfrastructureTelemetry | None = None


def get_infra_telemetry() -> InfrastructureTelemetry:
    global _TELEMETRY
    if _TELEMETRY is None:
        _TELEMETRY = InfrastructureTelemetry()
    return _TELEMETRY
