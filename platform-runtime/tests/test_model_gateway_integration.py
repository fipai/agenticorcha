from __future__ import annotations

from app.execution_engine import LocalExecutionEngine


def test_runtime_execute_uses_infrastructure_model_gateway_for_direct_llm(monkeypatch):
    calls = {}

    class DummyModelClient:
        def chat(self, **kwargs):
            calls["model_kwargs"] = kwargs
            return {
                "content": "infra answer",
                "usage": {"prompt_tokens": 10, "completion_tokens": 5, "total_tokens": 15},
            }

    class DummyContractClient:
        def execute_chat(self, **kwargs):
            raise AssertionError("compatibility adapter should not be called for direct_llm")

    monkeypatch.setenv("RUNTIME_MODEL_VIA_INFRA_ENABLED", "true")
    engine = LocalExecutionEngine()
    engine._infra_model_client = DummyModelClient()
    engine._client = DummyContractClient()

    out = engine.execute(
        tenant_id="t-1",
        user_id="u-1",
        message="hello",
        channel_hint="direct_llm",
        context={"trace_id": "trace-1", "run_id": "run-1", "parent_run_id": "parent-1"},
    )

    assert out["channel"] == "direct_llm"
    assert out["content"] == "infra answer"
    assert out["metadata"]["model_gateway"] == "infrastructure"
    assert calls["model_kwargs"]["tenant_id"] == "t-1"
    assert calls["model_kwargs"]["trace_id"] == "trace-1"
    assert calls["model_kwargs"]["run_id"] == "run-1"
    assert calls["model_kwargs"]["parent_run_id"] == "parent-1"


def test_runtime_execute_returns_error_when_model_gateway_fails(monkeypatch):
    class BrokenModelClient:
        def chat(self, **kwargs):
            raise RuntimeError("infra unavailable")

    monkeypatch.setenv("RUNTIME_MODEL_VIA_INFRA_ENABLED", "true")
    engine = LocalExecutionEngine()
    engine._infra_model_client = BrokenModelClient()

    out = engine.execute(
        tenant_id="t-2",
        user_id="u-2",
        message="short auto",
        channel_hint="auto",
        context={},
    )

    assert out["content"] == ""
    assert out["metadata"]["model_gateway_fallback"] is True
    assert "model_gateway_error" in out["metadata"]
    assert out["error"].startswith("runtime execute error:")
