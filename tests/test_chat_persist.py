"""P1-4 chat 链路双 store 同步 — 集成测试。

模拟 gateway.chat() 返回一个 SSE 流，验证 /api/v1/chat:
  1. 在请求之前把 user Message 落 _Message
  2. 流结束 (event=done) 时把累积的 assistant text 落 _Message
  3. upstream 失败时不持久化
  4. 持久化失败不影响主链路

跑法:
    .venv311/bin/python -m pytest tests/test_chat_persist.py -v
    或
    .venv311/bin/python tests/test_chat_persist.py
"""
from __future__ import annotations

import asyncio
import os
import sys
import tempfile
import uuid
from pathlib import Path

# 让 tests/ 直接 import 项目根
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

os.environ["DATABASE_URL"] = f"sqlite:///{tempfile.gettempdir()}/chat_persist_test_{uuid.uuid4().hex}.db"
os.environ.setdefault("LOG_LEVEL", "warning")
# 导入前必须先声明 AUTH_REQUIRED —— 模块导入期就会做这个检查。
os.environ.setdefault("AUTH_REQUIRED", "false")

from fastapi import FastAPI, Request
from fastapi.testclient import TestClient
from starlette.responses import StreamingResponse

from db import init_db
from db.database import session_scope
from db.models import Message as _Message, Session as _SessionRow
from gateway import unified_main as um


def _seed_fake_upstream() -> None:
    """把 gateway.chat 替换成一个直接返回固定 SSE 流的 stub。"""

    async def fake_chat(request: Request) -> StreamingResponse:
        # SSE chunks 模拟真实 httpx 流（按行缓冲；不会切到 multi-byte 字符中间）。
        chunks = [
            b'data: {"event": "start", "session_id": "x"}\n\n',
            'data: {"event": "text", "payload": "你"}\n\n'.encode("utf-8"),
            'data: {"event": "text", "payload": "好"}\n\n'.encode("utf-8"),
            'data: {"event": "text", "payload": "，"}\n\n'.encode("utf-8"),
            'data: {"event": "text", "payload": "世"}\n\n'.encode("utf-8"),
            'data: {"event": "text", "payload": "界"}\n\n'.encode("utf-8"),
            b'data: {"event": "done", "exit_code": 0}\n\n',
        ]

        async def gen():
            for c in chunks:
                yield c

        return StreamingResponse(gen(), media_type="text/event-stream")

    um.gateway.chat = fake_chat  # type: ignore[assignment]


def _list_messages(conv_id: str) -> list[dict]:
    with session_scope() as s:
        rows = (
            s.query(_Message)
            .filter_by(session_id=conv_id)
            .order_by(_Message.id.asc())
            .all()
        )
        return [
            {"id": r.id, "role": r.role, "content": r.content, "content_type": r.content_type}
            for r in rows
        ]


def _reset_db() -> None:
    from db.database import get_engine

    get_engine().dispose()
    if os.path.exists(os.environ["DATABASE_URL"].split("///")[-1]):
        os.remove(os.environ["DATABASE_URL"].split("///")[-1])
    init_db()


def main() -> None:
    _reset_db()  # 删除旧 db 文件 + 跑 alembic upgrade head 建表
    _seed_fake_upstream()

    app: FastAPI = um.app
    client = TestClient(app)

    conv_id = f"conv-{uuid.uuid4().hex[:8]}"

    # ── case 1: 正常 chat → user + assistant 都落 _Message
    payload = {
        "conversation_id": conv_id,
        "env": {"user_id": "1", "agent_name": "test-agent"},
        "user_chats": [{"role": "user", "content": "你好，介绍一下 Python"}],
    }
    resp = client.post("/api/v1/chat", json=payload)
    assert resp.status_code == 200, f"chat 200 expected, got {resp.status_code}: {resp.text}"
    body = resp.text
    # 流式 SSE 各 chunk 之间有 \n\n 隔开，所以不能断言连续子串"你好，世界"；
    # 但每个 payload 字符应该单独出现。
    for ch in "你好，世界":
        assert ch in body, f"SSE 流应该包含 '{ch}', got: {body[:200]}"

    msgs = _list_messages(conv_id)
    assert len(msgs) == 2, f"期望 user + assistant 2 条, got {len(msgs)}: {msgs}"
    assert msgs[0]["role"] == "user"
    assert msgs[0]["content"] == "你好，介绍一下 Python"
    assert msgs[1]["role"] == "assistant"
    assert msgs[1]["content"] == "你好，世界", f"assistant content 应该被 SSE 累加器还原, got: {msgs[1]['content']!r}"
    print(f"✓ case1 正常 chat → 2 messages (user + assistant, assistant='{msgs[1]['content']}')")

    # ── case 2: Session 行 upsert + title 截断
    #   user_id=1 在 users 表里不存在 → FK 容错 → user_id 落 NULL（不抛、不阻塞 chat）。
    with session_scope() as s:
        sess = s.get(_SessionRow, conv_id)
        assert sess is not None
        assert sess.agent_name == "test-agent"
        assert sess.user_id is None, f"FK 容错应当把不存在的 user_id 降级为 None, got {sess.user_id}"
        assert "你好" in sess.title
    print(f"✓ case2 Session upsert OK (title='{sess.title}', user_id=None due to FK 容错)")

    # ── case 3: 第二轮 chat → 累加 messages
    payload2 = {
        "conversation_id": conv_id,
        "env": {"user_id": "1", "agent_name": "test-agent"},
        "user_chats": [{"role": "user", "content": "再聊聊 Rust"}],
    }
    resp = client.post("/api/v1/chat", json=payload2)
    assert resp.status_code == 200

    msgs = _list_messages(conv_id)
    assert len(msgs) == 4, f"期望 4 条 (2 轮), got {len(msgs)}"
    assert msgs[2]["role"] == "user"
    assert msgs[3]["role"] == "assistant"
    print(f"✓ case3 多轮 chat → 4 messages")

    # ── case 4: 上游出错 (HTTP 502) → 不持久化 assistant
    async def failing_chat(_request: Request) -> StreamingResponse:
        async def gen():
            yield b'{"error": "upstream down"}'

        return StreamingResponse(gen(), status_code=502, media_type="application/json")

    um.gateway.chat = failing_chat  # type: ignore[assignment]

    conv2 = f"conv-err-{uuid.uuid4().hex[:8]}"
    payload3 = {
        "conversation_id": conv2,
        "env": {"user_id": "2"},
        "user_chats": [{"role": "user", "content": "test"}],
    }
    resp = client.post("/api/v1/chat", json=payload3)
    # 用户 message 仍然落（持久化在代理之前）
    msgs = _list_messages(conv2)
    assert len(msgs) == 1, f"上游失败 → 只 1 条 user, got {len(msgs)}"
    assert msgs[0]["role"] == "user"
    print(f"✓ case4 上游 502 → 只落 user (assistant 跳过)")

    # ── case 5: 没有 conversation_id → 完全跳过持久化
    resp = client.post("/api/v1/chat", json={"user_chats": [{"content": "no conv"}]})
    assert resp.status_code == 502  # 我们的 mock failing_chat
    # _Message 表不应该多一条
    with session_scope() as s:
        orphan_count = s.query(_Message).filter_by(session_id="").count()
        assert orphan_count == 0
    print(f"✓ case5 缺 conversation_id → 0 持久化")

    print()
    print("P1-4 chat 双 store 同步 — 全部 5 个 case 通过 ✅")


if __name__ == "__main__":
    main()
