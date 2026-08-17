from __future__ import annotations

import importlib
import os
import sys
from pathlib import Path

from fastapi.testclient import TestClient


def _load_app(tmp_path: Path):
    os.environ["APPBUILDER_DB_PATH"] = str(tmp_path / "appbuilder-test.db")
    os.environ["APPBUILDER_DATABASE_URL"] = ""
    root = str(Path(__file__).resolve().parents[1])
    if root not in sys.path:
        sys.path.insert(0, root)
    module = importlib.import_module("app.main")
    module = importlib.reload(module)
    module._init_db()
    return module.app


def test_runtime_module_get_includes_schema_metadata(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    resp = client.get("/api/appbuilder/runtime/scheduler/", headers={"X-Tenant-Id": "1"})
    assert resp.status_code == 200
    data = resp.json()
    assert data["module_name"] == "scheduler"
    assert data["source"] in {"default", "tenant_override"}
    assert "schema_version" in data
    assert isinstance(data.get("schema"), dict)
    assert isinstance(data.get("config"), dict)


def test_runtime_module_put_validates_payload(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    bad = client.put(
        "/api/appbuilder/runtime/scheduler/",
        json={"max_concurrency": 10},
        headers={"X-Tenant-Id": "1"},
    )
    assert bad.status_code == 400

    ok = client.put(
        "/api/appbuilder/runtime/scheduler/",
        json={"rules": [], "max_concurrency": 10},
        headers={"X-Tenant-Id": "1"},
    )
    assert ok.status_code == 200
    payload = ok.json()
    assert payload["module_name"] == "scheduler"
    assert payload["config"]["rules"] == []


def test_runtime_module_requires_tenant_context(tmp_path: Path):
    app = _load_app(tmp_path)
    client = TestClient(app)

    resp = client.get("/api/appbuilder/runtime/scheduler/")
    assert resp.status_code == 400
