from __future__ import annotations

import httpx

from app.adapters.business_system import BusinessSystemAdapter
from app.adapters.data_platform import DataPlatformAdapter
from app.adapters.ops_brain import OpsBrainAdapter


class DummyResponse:
    def __init__(self, status_code=200, payload=None):
        self.status_code = status_code
        self._payload = payload if payload is not None else {}
        self.request = httpx.Request("GET", "http://example.test")

    def raise_for_status(self):
        if self.status_code >= 400:
            raise httpx.HTTPStatusError("bad status", request=self.request, response=self)

    def json(self):
        return self._payload


def test_data_platform_adapter_includes_tenant_context_and_retry(monkeypatch):
    calls = {"n": 0, "headers": []}

    def fake_request(self, method, url, **kwargs):  # noqa: ANN001
        calls["n"] += 1
        calls["headers"].append(kwargs.get("headers", {}))
        if calls["n"] == 1:
            raise httpx.TimeoutException("timeout")
        return DummyResponse(payload={"rows": [[1]]})

    monkeypatch.setattr(httpx.Client, "request", fake_request, raising=True)

    adapter = DataPlatformAdapter("http://data.internal", timeout=1.0, retries=1)
    out = adapter.query(tenant_id="t-1", source="sales_db", query="select 1", token="abc")

    assert out["ok"] is True
    assert calls["n"] == 2
    assert calls["headers"][0]["X-Tenant-Id"] == "t-1"
    assert calls["headers"][0]["Authorization"] == "Bearer abc"


def test_ops_brain_and_business_system_error_classification(monkeypatch):
    def fake_request(self, method, url, **kwargs):  # noqa: ANN001
        return DummyResponse(status_code=503, payload={"error": "unavailable"})

    monkeypatch.setattr(httpx.Client, "request", fake_request, raising=True)

    ops = OpsBrainAdapter("http://ops.internal", retries=0)
    out_ops = ops.fetch_metrics(tenant_id="t-2", names=["sales_growth"])
    assert out_ops["ok"] is False
    assert out_ops["error_type"] == "http_status"

    biz = BusinessSystemAdapter("http://crm.internal", retries=0)
    out_biz = biz.create_crm_lead(
        tenant_id="t-3",
        api_key="k-1",
        payload={"name": "ACME", "source": "奥察智能体"},
    )
    assert out_biz["ok"] is False
    assert out_biz["error_type"] == "http_status"
