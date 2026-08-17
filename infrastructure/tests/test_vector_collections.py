from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app
from app.vector_service import get_vector_service


def test_vector_supports_memory_and_knowledge_base_collections():
    svc = get_vector_service()
    svc._rows.clear()
    client = TestClient(app)

    up1 = client.post(
        "/v1/vectors/upsert",
        json={
            "tenant_id": "t-1",
            "collection_type": "memory",
            "agent_id": "a-1",
            "content": "用户偏好: 咖啡",
            "vector": [1, 0, 0],
        },
    )
    assert up1.status_code == 200

    up2 = client.post(
        "/v1/vectors/upsert",
        json={
            "tenant_id": "t-1",
            "collection_type": "knowledge_base",
            "agent_id": "a-1",
            "content": "公司制度文档",
            "vector": [0, 1, 0],
        },
    )
    assert up2.status_code == 200

    q_memory = client.post(
        "/v1/vectors/query",
        json={
            "tenant_id": "t-1",
            "collection_type": "memory",
            "query_vector": [1, 0, 0],
            "top_k": 3,
        },
    )
    assert q_memory.status_code == 200
    assert q_memory.json()["count"] == 1
    assert q_memory.json()["results"][0]["content"] == "用户偏好: 咖啡"

    q_kb = client.post(
        "/v1/vectors/query",
        json={
            "tenant_id": "t-1",
            "collection_type": "knowledge_base",
            "query_vector": [0, 1, 0],
            "top_k": 3,
        },
    )
    assert q_kb.status_code == 200
    assert q_kb.json()["count"] == 1
    assert q_kb.json()["results"][0]["content"] == "公司制度文档"


def test_vector_query_has_tenant_isolation_and_top_k():
    svc = get_vector_service()
    svc._rows.clear()
    client = TestClient(app)

    for i in range(3):
        resp = client.post(
            "/v1/vectors/upsert",
            json={
                "tenant_id": "t-2",
                "collection_type": "memory",
                "content": f"m{i}",
                "vector": [1, 0, float(i)],
            },
        )
        assert resp.status_code == 200

    other = client.post(
        "/v1/vectors/upsert",
        json={
            "tenant_id": "t-x",
            "collection_type": "memory",
            "content": "other-tenant",
            "vector": [1, 0, 0],
        },
    )
    assert other.status_code == 200

    query = client.post(
        "/v1/vectors/query",
        json={
            "tenant_id": "t-2",
            "collection_type": "memory",
            "query_vector": [1, 0, 0],
            "top_k": 2,
        },
    )
    assert query.status_code == 200
    payload = query.json()
    assert payload["count"] == 3
    assert len(payload["results"]) == 2
    assert all("other-tenant" != row["content"] for row in payload["results"])
