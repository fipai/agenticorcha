"""P2-C.2 — ORM models 在 PG 上跑通。

5 case 覆盖 PG 特定行为 / 通用 ORM 行为：
  1. test_session_crud_roundtrip  — 一对多关系（user → sessions → messages）
  2. test_eval_run_pagination     — LIMIT/OFFSET 分页 + ORDER BY
  3. test_token_usage_aggregate   — SUM/COUNT/GROUP BY 聚合
  4. test_skill_binding_cascade   — FK 级联（删 skill → 自动删 binding）
  5. test_message_tool_calls_json — 原生 JSON 列（PG JSONB vs SQLite TEXT 行为差异）
"""
from __future__ import annotations

import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from sqlalchemy import create_engine, delete, func, select

from db.database import get_session_factory
from db.models import (
    Agent,
    EvalResult,
    EvalRun,
    Message,
    Session,
    Skill,
    SkillBinding,
    TokenUsage,
    User,
)

# 把 tests/integration 加到 sys.path,让 _pg_fixture 可直接 import
sys.path.insert(0, str(Path(__file__).resolve().parent))
from _pg_fixture import DockerUnavailable, pg_with_migrations  # noqa: E402,F401


def _seed_basics(s) -> None:
    """每个 test 复用：1 user + 1 skill + 1 agent。"""
    s.add(User(username="alice", display_name="Alice"))
    s.flush()
    s.add(Skill(name="echo", name_cn="回声"))
    s.flush()
    s.add(Agent(name="test-agent", description="pg fixture"))
    s.flush()


def test_session_crud_roundtrip() -> None:
    """User → Session → Message 关系在 PG 上创建/查询/级联正确。"""
    try:
        with pg_with_migrations() as url:
            sf = get_session_factory()
            with sf() as s:
                _seed_basics(s)
                user = s.query(User).filter_by(username="alice").one()

                sess = Session(
                    id="sess-pg-001",
                    title="PG 测试会话",
                    agent_name="test-agent",
                    user_id=user.id,
                )
                s.add(sess)
                s.flush()
                s.add(Message(session_id=sess.id, role="user", content="你好"))
                s.add(Message(session_id=sess.id, role="assistant", content="hi"))
                s.commit()

                # 读回
                loaded = s.query(Session).filter_by(id="sess-pg-001").one()
                assert loaded.title == "PG 测试会话"
                assert len(loaded.messages) == 2, f"应 2 条 message, got {len(loaded.messages)}"
                assert loaded.messages[0].role == "user"
                assert loaded.user.username == "alice"
            print("✓ test_session_crud_roundtrip")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_eval_run_pagination() -> None:
    """LIMIT/OFFSET 分页 + 按 created_at 倒序。"""
    try:
        with pg_with_migrations() as url:
            sf = get_session_factory()
            with sf() as s:
                # seed 15 个 eval run
                base = datetime.now(timezone.utc) - timedelta(hours=15)
                for i in range(15):
                    s.add(EvalRun(
                        name=f"eval-{i:02d}",
                        target_kind="agent",
                        target_id=1,
                        dataset_name="d",
                        dataset_size=10,
                        status="completed",
                        created_at=base + timedelta(minutes=i),
                    ))
                s.commit()

                # page 1: 5 latest
                page1 = s.query(EvalRun).order_by(EvalRun.created_at.desc()).limit(5).all()
                assert len(page1) == 5
                assert page1[0].name == "eval-14"  # 最新

                # page 2: offset 5
                page2 = s.query(EvalRun).order_by(EvalRun.created_at.desc()).offset(5).limit(5).all()
                assert page2[0].name == "eval-09"

                # page 3: offset 10
                page3 = s.query(EvalRun).order_by(EvalRun.created_at.desc()).offset(10).limit(5).all()
                assert page3[0].name == "eval-04"
                assert len(page3) == 5
            print("✓ test_eval_run_pagination")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_token_usage_aggregate() -> None:
    """SUM/COUNT/GROUP BY 在 PG 上正确。"""
    try:
        with pg_with_migrations() as url:
            sf = get_session_factory()
            with sf() as s:
                # seed: 3 model × 多次 call
                rows = [
                    ("gpt-4o-mini", "openai", 100),
                    ("gpt-4o-mini", "openai", 200),
                    ("gpt-4o-mini", "openai", 150),
                    ("claude-haiku", "anthropic", 300),
                    ("claude-haiku", "anthropic", 50),
                ]
                for model, provider, tokens in rows:
                    s.add(TokenUsage(model=model, provider=provider, prompt_tokens=tokens))
                s.commit()

                agg = s.query(
                    TokenUsage.model,
                    func.sum(TokenUsage.prompt_tokens).label("total"),
                    func.count(TokenUsage.id).label("calls"),
                ).group_by(TokenUsage.model).order_by(TokenUsage.model).all()

                assert len(agg) == 2
                # gpt-4o-mini
                g = next(r for r in agg if r.model == "gpt-4o-mini")
                assert g.total == 450
                assert g.calls == 3
                # claude-haiku
                c = next(r for r in agg if r.model == "claude-haiku")
                assert c.total == 350
                assert c.calls == 2
            print("✓ test_token_usage_aggregate")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_skill_binding_cascade() -> None:
    """删 skill 应级联删 binding (FK ON DELETE CASCADE)。"""
    try:
        with pg_with_migrations() as url:
            sf = get_session_factory()
            with sf() as s:
                _seed_basics(s)
                skill = s.query(Skill).filter_by(name="echo").one()
                agent = s.query(Agent).filter_by(name="test-agent").one()
                agent2 = Agent(name="test-agent-2")
                s.add(agent2)
                s.flush()

                # 3 条 binding: 同一 skill + 2 个 agent + 不同 agent
                # (agent_id, skill_id) 唯一约束 → 不能同 agent 同 skill 重复
                s.add(SkillBinding(skill_id=skill.id, agent_id=agent.id))
                s.flush()
                s.add(SkillBinding(skill_id=skill.id, agent_id=agent2.id))
                s.flush()
                # 再加一个 skill 的 binding(让测试更鲁棒)
                skill2 = Skill(name="search", name_cn="搜索")
                s.add(skill2)
                s.flush()
                s.add(SkillBinding(skill_id=skill2.id, agent_id=agent.id))
                s.commit()
                assert s.query(SkillBinding).filter_by(skill_id=skill.id).count() == 2

                # 删 skill → cascade 应自动删 2 条 binding
                s.execute(delete(Skill).where(Skill.id == skill.id))
                s.commit()
                remaining = s.query(SkillBinding).filter_by(skill_id=skill.id).count()
                assert remaining == 0, f"级联失败,剩 {remaining} binding"
                # skill2 的 binding 应保留
                assert s.query(SkillBinding).filter_by(skill_id=skill2.id).count() == 1
            print("✓ test_skill_binding_cascade")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


def test_message_tool_calls_json() -> None:
    """Message.tool_calls 原生 JSON 列：dict/list 写入读出保留结构。

    PG 上是 JSONB（binary 存储 + 索引），SQLite 上是 TEXT（JSON-as-string）。
    此 case 验证 ORM 层写入 dict，PG 端读出来仍是 dict（不是 string）。
    """
    try:
        with pg_with_migrations() as url:
            sf = get_session_factory()
            with sf() as s:
                _seed_basics(s)
                sess = Session(id="sess-json-001", agent_name="test-agent", user_id=s.query(User).first().id)
                s.add(sess)
                s.flush()

                # tool_calls 是 list of dict
                tc = [
                    {"name": "search", "args": {"q": "PG"}, "id": "call_001"},
                    {"name": "summarize", "args": {"max_words": 100}, "id": "call_002"},
                ]
                s.add(Message(
                    session_id=sess.id,
                    role="assistant",
                    content="tool result",
                    tool_calls=tc,
                ))
                s.commit()

                loaded = s.query(Message).filter_by(session_id="sess-json-001").one()
                assert loaded.tool_calls is not None
                assert isinstance(loaded.tool_calls, list)
                assert len(loaded.tool_calls) == 2
                assert loaded.tool_calls[0]["name"] == "search"
                assert loaded.tool_calls[1]["args"]["max_words"] == 100
            print("✓ test_message_tool_calls_json")
    except DockerUnavailable as e:
        print(f"⚠ skip: {e}")
        return


if __name__ == "__main__":
    print("═══ P2-C.2 test_pg_models ═══\n")
    test_session_crud_roundtrip()
    test_eval_run_pagination()
    test_token_usage_aggregate()
    test_skill_binding_cascade()
    test_message_tool_calls_json()
    print("\n✅ 全部 case 通过")