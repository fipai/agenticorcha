"""判断留痕的落库契约测试（plain Python，无 pytest 依赖）。

验三件事：
  1. 指纹算法与其它产品一致 —— 同一份判据，各产品必须算出同一个 sha256；
  2. judgement 文档九项齐，且索引列是文档的投影；
  3. 该记的记下来（候选池有选中项、落选项说清原因），写库失败不掀桌。

跑法：``.venv311/bin/python tests/test_judgement.py``
"""
from __future__ import annotations

import json
import os
import sys
import tempfile
from contextlib import contextmanager
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

# 落库测试用临时 SQLite —— 别碰 dev.db
_TMP_DB = Path(tempfile.gettempdir()) / "orcha_judgement_test.db"
if _TMP_DB.exists():
    _TMP_DB.unlink()

import db.database as _db  # noqa: E402
from shared import judgement as judgement_lib  # noqa: E402


@contextmanager
def _isolated_db():
    """把 db.database 的引擎临时绑到本测试的临时 SQLite，退出时还原。

    ``db.database`` 把 engine / sessionmaker 缓存在 module-global 里，整套一起跑时
    早已被别的测试模块绑到别处（那个库甚至是只读的），**只改环境变量不生效** ——
    必须清掉 cache 才会重新读 ``DATABASE_URL``（同 ``tests/integration/_pg_fixture.py``）。
    """
    saved_url = os.environ.get("DATABASE_URL")
    saved_engine, saved_factory = _db._engine, _db._SessionLocal
    os.environ["DATABASE_URL"] = f"sqlite:///{_TMP_DB}"
    _db._engine = None
    _db._SessionLocal = None
    try:
        yield
    finally:
        if _db._engine is not None:
            _db._engine.dispose()
        _db._engine, _db._SessionLocal = saved_engine, saved_factory
        if saved_url is None:
            os.environ.pop("DATABASE_URL", None)
        else:
            os.environ["DATABASE_URL"] = saved_url


def _build(**overrides):
    kwargs = dict(
        judgement_id="j-001",
        produced_at=judgement_lib.utc_now(),
        method="rule",
        rule_ref="sha256:" + "a" * 64,
        input_refs=[judgement_lib.resource_ref("conversation", "conv-1", "2026-11-27")],
        constraints=["路由判据：相似度 + 触发词加权，阈值 65"],
        candidates=[
            judgement_lib.candidate("skill-a", "技能A", 88.0, True, {"triggers": ["生成周报"]}),
            judgement_lib.candidate("skill-b", "技能B", 41.2, False, {"rejected_reason": "规则分未达阈值"}),
        ],
        tradeoffs=[
            judgement_lib.tradeoff("skill_route", "选中「技能A」", ["技能B"], "规则分 88 ≥ 阈值 65")
        ],
        summary="技能路由：命中「技能A」",
        action_type="skill_route_selected",
        rejected_reason=None,
        is_mock=False,
        mock_reason="候选来自真实的用户可用技能列表",
        principal_type="service",
        principal_id="agenticorcha.gateway",
        display_name="网关技能路由",
    )
    kwargs.update(overrides)
    return judgement_lib.build_judgement(**kwargs)


def test_指纹算法与其它产品一致() -> None:
    """同一份判据，Python 侧与 DecisionOps 侧必须算出同一个 sha256。

    两套指纹算法并存，``sha256:`` 这个前缀就意味着两件事 —— 跨产品就再也对不上。
    """
    payload = {
        "algorithm": "similarity_with_trigger_weight",
        "threshold": 65.0,
        "trigger_exact_hit_floor": 65,
        "llm_disambiguation": {"enabled": True, "baseline": 30},
    }
    assert judgement_lib.fingerprint_of(payload) == (
        "sha256:ba0ba2805c19b23b16267e127e25e25866800879081f7f3ca27c98a5ad18eb1a"
    ), "指纹与其它产品不一致 —— 规范化算法分叉了"

    # 键序无关、数字规范化、非 ASCII 不转义
    assert judgement_lib.fingerprint_of({"b": 1, "a": 2}) == judgement_lib.fingerprint_of({"a": 2, "b": 1})
    assert judgement_lib.canonical({"x": 65.0}) == judgement_lib.canonical({"x": 65})
    assert judgement_lib.canonical({"x": "预算"}) == '{"x":"预算"}'


def test_文档九项齐() -> None:
    doc = _build()
    for key in (
        "judgement_id", "produced_by", "produced_at", "basis",
        "candidates", "tradeoffs", "confidence", "outcome", "simulation",
    ):
        assert key in doc, f"judgement 文档缺 {key}"
    assert doc["basis"]["method"] == "rule"
    assert doc["basis"]["rule_ref"] == "sha256:" + "a" * 64
    assert doc["confidence"] == {"scale": "0-1", "score": 1.0}
    assert doc["simulation"]["is_mock"] is False
    assert doc["outcome"]["action_type"] == "skill_route_selected"
    assert doc["outcome"]["selected_candidate_id"] == "skill-a"


def test_模型型判定没有规则指纹但键在() -> None:
    doc = _build(method="model", rule_ref=None)
    assert "rule_ref" in doc["basis"], "rule_ref 键必须在，值为 null —— 省略键与给 null 是两种口径"
    assert doc["basis"]["rule_ref"] is None


def test_候选池只标记一个选中项() -> None:
    doc = _build()
    selected = [c for c in doc["candidates"] if c["selected"]]
    assert len(selected) == 1
    rejected = [c for c in doc["candidates"] if not c["selected"]]
    assert rejected, "落选的候选也要在池子里"
    assert rejected[0]["attributes"].get("rejected_reason"), "没被选中的候选必须说清为什么"


def test_没有单一胜者时不指一个() -> None:
    doc = _build(candidates=[
        judgement_lib.candidate("a", "A", 1.0, True, {}),
        judgement_lib.candidate("b", "B", 2.0, True, {}),
    ])
    assert doc["outcome"]["selected_candidate_id"] is None, "多选时不能随便指一个当胜者"


def test_落库后索引列是文档的投影() -> None:
    with _isolated_db():
        _db.init_db()
        doc = _build()
        written = judgement_lib.record_judgement(
            doc,
            tenant_id="20",
            tenant_uuid=None,
            subject_type="skill_route",
            subject_id="conv-1",
        )
        assert written == doc["judgement_id"]

        from db.models import JudgementRecord

        with _db.session_scope() as s:
            row = s.query(JudgementRecord).filter_by(id=doc["judgement_id"]).one()

        assert row.id == doc["judgement_id"]
        assert row.basis_method == doc["basis"]["method"]
        assert row.basis_rule_ref == doc["basis"]["rule_ref"]
        assert row.confidence_score == doc["confidence"]["score"]
        assert bool(row.simulation_is_mock) == doc["simulation"]["is_mock"]
        assert row.tenant_id == "20"
        # 本产品换算不出 Account 的 tenant_uuid —— 留空，不猜
        assert row.tenant_uuid is None
        # 文档是权威来源，存进去再读出来还是同一份
        assert json.loads(row.judgement) == doc


def test_写库失败不掀桌() -> None:
    doc = _build(judgement_id="j-fail")
    with _isolated_db():
        # 主键冲突 = 写不进去
        _db.init_db()
        judgement_lib.record_judgement(doc, tenant_id="20", tenant_uuid=None,
                                      subject_type="skill_route", subject_id="conv-1")
        again = judgement_lib.record_judgement(doc, tenant_id="20", tenant_uuid=None,
                                               subject_type="skill_route", subject_id="conv-1")
        assert again is None, "写不进去要让调用方知道，但不能让主业务失败"


def test_候选池为空时显式空数组() -> None:
    doc = _build(candidates=[], tradeoffs=[])
    assert doc["candidates"] == []
    assert doc["tradeoffs"] == []
    assert doc["outcome"]["selected_candidate_id"] is None


CASES = [
    test_指纹算法与其它产品一致,
    test_文档九项齐,
    test_模型型判定没有规则指纹但键在,
    test_候选池只标记一个选中项,
    test_没有单一胜者时不指一个,
    test_落库后索引列是文档的投影,
    test_写库失败不掀桌,
    test_候选池为空时显式空数组,
]


def main() -> int:
    failed = 0
    for case in CASES:
        try:
            case()
            print(f"✅ {case.__name__}")
        except Exception as exc:
            failed += 1
            print(f"❌ {case.__name__}: {type(exc).__name__}: {exc}")
    print()
    if failed:
        print(f"{failed} 个用例失败")
        return 1
    print(f"{len(CASES)} 个用例全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
