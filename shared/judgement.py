"""判断留痕 —— 落 judgements 表（契约层 schemas/judgement-record.schema.json）。

跨产品口径（与 DataCognis / DecisionOps / BizGen 同）：

- **索引列是文档的投影，不是另存一份。** 本模块的 ``record_judgement`` 只从
  已经生成好的文档里读 basis_method / basis_rule_ref / confidence /
  simulation_is_mock，绝不接受调用方各传各的值 —— 同一件事记两遍必然分叉。
- **candidates 显式空数组 = 候选池为 0**；tradeoffs 显式空数组 = 没有互斥方案
  之间的取舍。没有就不硬凑。
- **confidence 恒 1.0**：它说的是「这个决定已被拍定」，**不是**「结论正确」。
- **simulation.is_mock 说的是「这次判断本身是不是模拟出来的」** —— 候选池
  来自 mock 数据源，判定就建立在假数据上，这时它是 true。
- **键始终在，不适用时为 null**：键在而值为 null 与省略键是两种口径。

指纹算法与其他产品一致：规范化 JSON（键字典序 + 紧凑分隔符 + 不转义非 ASCII）
→ SHA-256 → ``sha256:<hex>``。两套算法并存早晚分叉。
"""

from __future__ import annotations

import hashlib
import json
import logging
import math
import uuid
from datetime import datetime, timezone
from decimal import Decimal
from typing import Any, Dict, List, Optional

logger = logging.getLogger(__name__)

PRODUCT_SCOPE = "agenticorcha"
SERVICE_NAME = "agenticorcha"

#: 置信度恒为 1 —— 表达「判定是确定性的 / 已被拍定」，不是「判定是对的」。
CONFIDENCE_SCORE = 1.0

MAX_CONSTRAINT = 200
MAX_SUMMARY = 2000
MAX_REJECTED = 1000
MAX_LABEL = 200
MAX_RATIONALE = 1000


# ── 指纹 ─────────────────────────────────────────────────────────────


def canonical(value: Any) -> str:
    """规范化 JSON：键字典序 + 紧凑分隔符 + 不转义非 ASCII。

    与 DecisionOps 的 ``RuleIdentityService.canonical`` 同一套语义 ——
    同一个 payload 在任何产品算出的指纹必须一样，否则 ``sha256:`` 前缀
    就意味着两件事。
    """
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, (int, float, Decimal)):
        return _canonical_number(value)
    if isinstance(value, str):
        return json.dumps(value, ensure_ascii=False)
    if isinstance(value, dict):
        items = sorted((str(k), v) for k, v in value.items())
        return "{" + ",".join(
            f"{json.dumps(k, ensure_ascii=False)}:{canonical(v)}" for k, v in items
        ) + "}"
    if isinstance(value, (list, tuple)):
        return "[" + ",".join(canonical(v) for v in value) + "]"
    return json.dumps(str(value), ensure_ascii=False)


def _canonical_number(value: Any) -> str:
    if isinstance(value, float) and (math.isnan(value) or math.isinf(value)):
        return json.dumps(str(value))
    try:
        return format(Decimal(str(value)).normalize(), "f")
    except Exception:
        return str(value)


def fingerprint_of(payload: Any) -> str:
    """内容指纹 —— ``sha256:<hex>``。"""
    return "sha256:" + hashlib.sha256(canonical(payload).encode("utf-8")).hexdigest()


# ── 文档构造 ─────────────────────────────────────────────────────────


def resource_ref(resource_type: str, resource_id: str, resource_version: str) -> Dict[str, Any]:
    """资源引用（契约层 resource-ref.schema.json）。"""
    return {
        "source_product": PRODUCT_SCOPE,
        "resource_type": resource_type,
        "resource_id": str(resource_id),
        "resource_version": str(resource_version),
    }


def candidate(
    candidate_id: str,
    label: str,
    score: Optional[float],
    selected: bool,
    attributes: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    """一个候选。"""
    c: Dict[str, Any] = {
        "candidate_id": str(candidate_id),
        "label": _truncate(label, MAX_LABEL),
        "selected": bool(selected),
        "attributes": attributes or {},
    }
    if score is not None:
        c["score"] = float(score)
    return c


def tradeoff(
    dimension: str,
    preferred: str,
    rejected: Optional[List[str]],
    rationale: str,
) -> Dict[str, Any]:
    """一条被显式权衡掉的维度。"""
    return {
        "dimension": dimension,
        "preferred": preferred,
        "rejected": rejected or [],
        "rationale": _truncate(rationale, MAX_RATIONALE),
    }


def selected_candidate_id(candidates: List[Dict[str, Any]]) -> Optional[str]:
    """被选中的候选 id —— 候选池里**恰好**有一个被选中时才有答案。

    多个被选中时没有单一胜者，指一个就是把「选了这些」说成「选了这个」。
    """
    selected: Optional[str] = None
    for c in candidates or []:
        if c.get("selected"):
            if selected is not None:
                return None
            cid = c.get("candidate_id")
            selected = None if cid is None else str(cid)
    return selected


def build_judgement(
    *,
    judgement_id: str,
    produced_at: datetime,
    method: str,
    rule_ref: Optional[str],
    input_refs: List[Dict[str, Any]],
    constraints: List[str],
    candidates: List[Dict[str, Any]],
    tradeoffs: List[Dict[str, Any]],
    summary: str,
    action_type: str,
    rejected_reason: Optional[str],
    is_mock: bool,
    mock_reason: str,
    principal_type: str,
    principal_id: Optional[str],
    display_name: Optional[str],
) -> Dict[str, Any]:
    """投影成契约层 judgement 文档（九项）。"""
    basis: Dict[str, Any] = {
        "method": method,
        "rule_ref": rule_ref,
        "input_refs": input_refs or [],
        "constraints": [_truncate(c, MAX_CONSTRAINT) for c in (constraints or [])],
    }

    produced_by: Dict[str, Any] = {
        "principal_type": principal_type,
        "principal_id": principal_id,
        "display_name": display_name,
        "service_name": SERVICE_NAME if principal_type == "service" else None,
    }

    doc: Dict[str, Any] = {
        "judgement_id": judgement_id,
        "produced_by": produced_by,
        "produced_at": produced_at.isoformat(),
        "basis": basis,
        "candidates": candidates or [],
        "tradeoffs": tradeoffs or [],
        "confidence": {"scale": "0-1", "score": CONFIDENCE_SCORE},
        "outcome": {
            "selected_candidate_id": selected_candidate_id(candidates),
            "summary": _truncate(summary, MAX_SUMMARY),
            "action_type": action_type,
            "rejected_reason": _truncate_or_none(rejected_reason, MAX_REJECTED),
        },
        "simulation": {
            "is_mock": bool(is_mock),
            "reason": _truncate(mock_reason, 200),
        },
    }
    return doc


# ── 落库 ─────────────────────────────────────────────────────────────


def record_judgement(
    doc: Dict[str, Any],
    *,
    tenant_id: Optional[str],
    tenant_uuid: Optional[str],
    subject_type: str,
    subject_id: str,
    action_ref: Optional[str] = None,
) -> Optional[str]:
    """把 judgement 文档落一行。

    索引列全部从文档里读 —— 调用方传什么不影响它们，文档说什么就是什么。

    **写不进去不掀桌**：留痕失败不能让主业务失败（路由已经选完了，
    写不进去的是「记录」不是「结果」）。失败只记 warning。
    """
    try:
        from db.database import session_scope
        from db.models import JudgementRecord

        basis = doc.get("basis") or {}
        confidence = doc.get("confidence") or {}
        simulation = doc.get("simulation") or {}
        outcome = doc.get("outcome") or {}

        row = JudgementRecord(
            id=str(doc.get("judgement_id")),
            tenant_id=_tenant_key(tenant_id),
            tenant_uuid=_tenant_key(tenant_uuid),
            produced_at=_naive_utc(doc.get("produced_at")),
            subject_type=subject_type,
            subject_id=str(subject_id),
            action_ref=action_ref,
            basis_method=basis.get("method"),
            basis_rule_ref=basis.get("rule_ref"),
            confidence_score=confidence.get("score"),
            simulation_is_mock=1 if simulation.get("is_mock") else 0,
            judgement=json.dumps(doc, ensure_ascii=False),
        )
        with session_scope() as s:
            s.add(row)
        return str(doc.get("judgement_id"))
    except Exception as exc:  # 留痕写失败不能影响主业务
        logger.warning("judgement write failed (ignored): %s", exc)
        return None


def new_judgement_id() -> str:
    return str(uuid.uuid4())


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


# ── 内部工具 ─────────────────────────────────────────────────────────


def _naive_utc(produced_at: Any) -> datetime:
    """文档里的时刻是带时区的 ISO 串；列里存 naive UTC（与本库其它列一致）。"""
    if isinstance(produced_at, datetime):
        dt = produced_at
    else:
        text = str(produced_at or "").replace("Z", "+00:00")
        dt = datetime.fromisoformat(text)
    if dt.tzinfo is not None:
        dt = dt.astimezone(timezone.utc).replace(tzinfo=None)
    return dt


def _tenant_key(value: Optional[str]) -> Optional[str]:
    if value is None:
        return None
    text = str(value).strip()
    return text[:128] if text else None


def _truncate(value: Any, limit: int) -> str:
    text = "" if value is None else str(value)
    return text if len(text) <= limit else text[: limit - 1] + "…"


def _truncate_or_none(value: Any, limit: int) -> Optional[str]:
    if value is None:
        return None
    return _truncate(value, limit)
