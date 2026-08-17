from __future__ import annotations

import math
from typing import Any, Optional
from uuid import uuid4


ALLOWED_COLLECTION_TYPES = {"memory", "knowledge_base"}


class VectorService:
    """Tenant-isolated in-memory vector service for memory/knowledge_base collections."""

    def __init__(self) -> None:
        self._rows: list[dict[str, Any]] = []

    def upsert(
        self,
        *,
        tenant_id: str,
        collection_type: str,
        content: str,
        vector: list[float],
        agent_id: Optional[str] = None,
        metadata: Optional[dict[str, Any]] = None,
    ) -> dict[str, Any]:
        coll = self._validate_collection_type(collection_type)
        row = {
            "id": str(uuid4()),
            "tenant_id": tenant_id,
            "collection_type": coll,
            "agent_id": agent_id,
            "content": content,
            "vector": [float(x) for x in vector],
            "metadata": metadata or {},
        }
        self._rows.append(row)
        return {k: v for k, v in row.items() if k != "vector"}

    def query(
        self,
        *,
        tenant_id: str,
        collection_type: str,
        query_vector: list[float],
        top_k: int = 5,
        agent_id: Optional[str] = None,
    ) -> dict[str, Any]:
        coll = self._validate_collection_type(collection_type)
        q = [float(x) for x in query_vector]
        candidates = [
            r
            for r in self._rows
            if r["tenant_id"] == tenant_id
            and r["collection_type"] == coll
            and (agent_id is None or r.get("agent_id") == agent_id)
        ]
        scored = [
            {
                "id": r["id"],
                "content": r["content"],
                "metadata": r.get("metadata", {}),
                "score": self._cosine(q, r["vector"]),
            }
            for r in candidates
        ]
        scored.sort(key=lambda x: x["score"], reverse=True)
        return {"count": len(scored), "results": scored[: max(1, int(top_k))]}

    @staticmethod
    def _validate_collection_type(collection_type: str) -> str:
        coll = (collection_type or "").strip().lower()
        if coll not in ALLOWED_COLLECTION_TYPES:
            raise ValueError("collection_type must be memory or knowledge_base")
        return coll

    @staticmethod
    def _cosine(a: list[float], b: list[float]) -> float:
        if not a or not b or len(a) != len(b):
            return 0.0
        dot = sum(x * y for x, y in zip(a, b))
        na = math.sqrt(sum(x * x for x in a))
        nb = math.sqrt(sum(y * y for y in b))
        if na == 0 or nb == 0:
            return 0.0
        return dot / (na * nb)


_VECTOR_SERVICE: VectorService | None = None


def get_vector_service() -> VectorService:
    global _VECTOR_SERVICE
    if _VECTOR_SERVICE is None:
        _VECTOR_SERVICE = VectorService()
    return _VECTOR_SERVICE
