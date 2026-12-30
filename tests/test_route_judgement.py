"""技能路由的判断留痕 —— 路由判定落成契约层文档。

锁四件事：
  1. 规则分达标 → method=rule，带判据指纹，赢家的候选标 selected；
  2. 规则分不够、LLM 消歧命中 → method=model，rule_ref 键在值为 null；
  3. 谁都没命中 → 没有单一胜者，selected_candidate_id 为 null；
  4. 客户端点名技能 → 那是透传不是判定，不落痕。

相似度打分在这里被固定住 —— 本文件验的是**留痕结构**，
模糊匹配算法本身是既有行为，不该由留痕测试重新验证一遍。

跑法：``.venv311/bin/python tests/test_route_judgement.py``
"""
from __future__ import annotations

import asyncio
import os
import sys
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

os.environ.setdefault("AUTH_REQUIRED", "false")

from gateway import unified_gateway as ug  # noqa: E402
from shared import judgement as judgement_lib  # noqa: E402


#: 技能描述的生产形状是结构化记录 —— 触发词从结构化字段取。
SKILLS = {
    "周报技能": {
        "name": "周报技能",
        "description": "生成工作周报",
        "triggers": ["生成周报", "工作周报"],
        "category": "数据查询",
    },
    "日报技能": {
        "name": "日报技能",
        "description": "生成工作日报",
        "triggers": ["生成日报", "工作日报"],
        "category": "数据查询",
    },
}

PAYLOAD = {
    "conversation_id": "conv-9",
    "user_chats": [{"content": "帮我出一份材料"}],
    "env": {"user_id": "23", "group_id": "1", "enterprise_id": "20"},
}

TENANT = {"tenant_id": "20", "tenant_uuid": "a26709be-0000-0000-0000-000000000000"}


def _fixed_scores(scores: dict[str, float]):
    """按技能名返回固定分数 —— 让判定结果可复现。"""

    def fake(query: str, skill_text: str) -> float:
        for name, score in scores.items():
            if name in skill_text:
                return score
        return 0.0

    return fake


def _run_route(
    scores: dict[str, float],
    llm_result: dict | None = None,
    payload: dict | None = None,
    tenant: dict | None = None,
):
    """跑一次路由判定，返回落痕文档与落库参数。"""
    captured: dict = {}

    def fake_record(doc, **kwargs):
        captured["doc"] = doc
        captured["kwargs"] = kwargs
        return doc.get("judgement_id")

    gateway = ug.UnifiedGateway()
    body = payload if payload is not None else PAYLOAD
    tenant_ctx = tenant if tenant is not None else TENANT

    with mock.patch.object(ug, "_skill_match_score", new=_fixed_scores(scores)), \
         mock.patch.object(
             ug.SkillDescriptionService,
             "query_user_skill_descriptions",
             new=staticmethod(lambda **kwargs: dict(SKILLS)),
         ), \
         mock.patch.object(judgement_lib, "record_judgement", new=fake_record):
        if llm_result is not None:
            with mock.patch.object(
                ug.LlmUtil, "match_skill", new=mock.AsyncMock(return_value=llm_result)
            ):
                asyncio.run(gateway.choose_route(body, tenant_ctx))
        else:
            asyncio.run(gateway.choose_route(body, tenant_ctx))

    return captured


def test_规则命中落规则型留痕() -> None:
    """规则分过阈值 —— 判定主体是规则，rule_ref 指判据指纹。"""
    got = _run_route({"周报技能": 88.0, "日报技能": 41.2})
    doc = got["doc"]

    assert doc["basis"]["method"] == "rule"
    assert doc["basis"]["rule_ref"].startswith("sha256:")
    assert doc["outcome"]["selected_candidate_id"] == "周报技能"
    assert doc["outcome"]["action_type"] == "skill_route_selected"

    pool = {c["candidate_id"]: c for c in doc["candidates"]}
    assert pool["周报技能"]["selected"] is True
    assert pool["日报技能"]["selected"] is False
    assert pool["日报技能"]["attributes"].get("rejected_reason"), "落选项要说清为什么"

    # 触发词是判据的一部分，从结构化字段取
    assert pool["周报技能"]["attributes"]["triggers"] == ["生成周报", "工作周报"]
    assert pool["周报技能"]["attributes"]["description_excerpt"] == "生成工作周报"

    assert doc["tradeoffs"][0]["dimension"] == "skill_route"
    assert "日报技能" in doc["tradeoffs"][0]["rejected"]

    # 租户两列都取自已验签身份：tenant_id 是本产品的数字 id，tenant_uuid 是跨产品键
    assert got["kwargs"]["tenant_id"] == "20"
    assert got["kwargs"]["tenant_uuid"] == TENANT["tenant_uuid"]
    assert got["kwargs"]["subject_type"] == "skill_route"
    assert got["kwargs"]["subject_id"] == "conv-9"


def test_模型消歧命中时规则指纹键在值为空() -> None:
    """规则分不够、LLM 定下的答案 —— method=model，没有规则指纹。"""
    got = _run_route(
        {"周报技能": 45.0, "日报技能": 42.0},
        llm_result={"skill": "日报技能", "reason": "用户说的是日报不是周报"},
    )
    doc = got["doc"]

    assert doc["basis"]["method"] == "model"
    assert "rule_ref" in doc["basis"], "键必须在 —— 省略键与给 null 是两种口径"
    assert doc["basis"]["rule_ref"] is None
    assert doc["outcome"]["selected_candidate_id"] == "日报技能"

    # LLM 给的消歧理由以前被丢掉 —— 现在它进到了权衡理由里
    assert doc["tradeoffs"][0]["rationale"] == "用户说的是日报不是周报"


def test_谁都没命中时没有单一胜者() -> None:
    """都没过阈值 —— 不能把最高分那个说成「被选中」。"""
    got = _run_route(
        {"周报技能": 45.0, "日报技能": 42.0},
        llm_result={"skill": "none", "reason": "都不像"},
    )
    doc = got["doc"]

    assert doc["outcome"]["selected_candidate_id"] is None
    assert "没有技能命中" in doc["outcome"]["summary"]
    assert doc["outcome"]["rejected_reason"], "没选中要说清为什么"
    assert all(c["selected"] is False for c in doc["candidates"])
    assert all(
        c["attributes"].get("rejected_reason") for c in doc["candidates"]
    ), "每个落选项都要说清为什么"


def test_客户端点名技能不落痕() -> None:
    """点名是透传 —— 透传不是判定，不该有判断留痕。"""
    payload = dict(PAYLOAD)
    payload["at_general_skill_info"] = {"name": "周报技能", "version_type": 2}

    got = _run_route({"周报技能": 88.0}, payload=payload)

    assert got == {}, "透传没有判定，不该落痕"


def test_候选池为空时显式空数组() -> None:
    """技能列表为空 —— 候选池为 0，写空数组，不硬凑。"""
    captured: dict = {}

    def fake_record(doc, **kwargs):
        captured["doc"] = doc
        return doc.get("judgement_id")

    gateway = ug.UnifiedGateway()
    with mock.patch.object(
        ug.SkillDescriptionService,
        "query_user_skill_descriptions",
        new=staticmethod(lambda **kwargs: {}),
    ), mock.patch.object(judgement_lib, "record_judgement", new=fake_record):
        asyncio.run(gateway.choose_route(PAYLOAD, TENANT))

    doc = captured["doc"]
    assert doc["candidates"] == []
    assert doc["tradeoffs"] == []
    assert doc["outcome"]["selected_candidate_id"] is None


def test_触发词只认结构化字段() -> None:
    """非结构化描述里抠出来的「触发词」是垃圾 —— 不能记进留痕。

    生产里技能描述是结构化记录。整行文本正则抠出来的「触发词」看着像依据，
    其实是把描述本身抄了一遍 —— 记进留痕就是假的。
    """
    payload = dict(PAYLOAD)
    captured: dict = {}

    def fake_record(doc, **kwargs):
        captured["doc"] = doc
        return doc.get("judgement_id")

    text_skills = {"周报技能": "周报技能：生成工作周报。触发词：生成周报、工作周报"}
    gateway = ug.UnifiedGateway()
    with mock.patch.object(ug, "_skill_match_score", new=_fixed_scores({"周报技能": 88.0})), \
         mock.patch.object(
             ug.SkillDescriptionService,
             "query_user_skill_descriptions",
             new=staticmethod(lambda **kwargs: dict(text_skills)),
         ), \
         mock.patch.object(judgement_lib, "record_judgement", new=fake_record):
        asyncio.run(gateway.choose_route(payload, TENANT))

    attrs = captured["doc"]["candidates"][0]["attributes"]
    assert "triggers" not in attrs, "垃圾触发词不能进留痕"
    assert "生成工作周报" in attrs["description_excerpt"]


def test_租户取自已验签身份而不是请求体() -> None:
    """请求体里的 enterprise_id 是业务参数，不是租户身份。

    拿它当租户键，等于让调用方自己声明自己属于哪个租户 —— 留痕会记到别人头上。
    """
    payload = dict(PAYLOAD)
    payload["env"] = {"user_id": "23", "group_id": "1", "enterprise_id": "999"}

    got = _run_route({"周报技能": 88.0, "日报技能": 41.2}, payload=payload)

    assert got["kwargs"]["tenant_id"] == "20", "留痕的租户必须是已验签的那个"


def test_没有已验签租户时留空不猜() -> None:
    """匿名/内部调用拿不到已验签租户 —— 留空，不从请求体补。"""
    got = _run_route(
        {"周报技能": 88.0, "日报技能": 41.2},
        tenant={"tenant_uuid": "a26709be-0000-0000-0000-000000000000"},
    )

    assert got["kwargs"]["tenant_id"] is None, "没有依据的租户键比空键更糟"


CASES = [
    test_规则命中落规则型留痕,
    test_模型消歧命中时规则指纹键在值为空,
    test_谁都没命中时没有单一胜者,
    test_客户端点名技能不落痕,
    test_候选池为空时显式空数组,
    test_触发词只认结构化字段,
    test_租户取自已验签身份而不是请求体,
    test_没有已验签租户时留空不猜,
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
