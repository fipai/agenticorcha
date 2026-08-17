from __future__ import annotations

from app.execution_engine import LocalExecutionEngine


def test_dispatch_trigger_creates_completed_task():
    engine = LocalExecutionEngine()
    payload = engine.dispatch_trigger(
        tenant_id="t1",
        trigger_id="tr-1",
        event_type="message_received",
        message="hello runtime",
        channel="single_agent",
        agent_id="a-1",
    )

    assert payload["count"] == 1
    task_id = payload["results"][0]["task_id"]
    detail = engine.get_task_detail(tenant_id="t1", task_id=task_id)
    assert detail["task_id"] == task_id
    assert detail["status"] == "completed"
    assert detail["task_type"] == "execution"
    assert detail["input_data"]["trigger_id"] == "tr-1"
    assert detail["input_data"]["agent_id"] == "a-1"
    assert detail["output_data"]["channel"] == "single_agent"
    assert "trigger executed:" in detail["output_data"]["content"]


def test_list_tasks_filters_and_ordering():
    engine = LocalExecutionEngine()
    engine.dispatch_trigger(
        tenant_id="t2",
        trigger_id="tr-a",
        event_type="evt",
        message="first",
        channel="single_agent",
    )
    engine.dispatch_trigger(
        tenant_id="t2",
        trigger_id="tr-b",
        event_type="evt",
        message="second",
        channel="multi_agent",
    )

    all_rows = engine.list_tasks(tenant_id="t2", ordering="-created_at")
    assert all_rows["count"] == 2
    assert len(all_rows["results"]) == 2

    execution_rows = engine.list_tasks(tenant_id="t2", task_type="execution")
    assert execution_rows["count"] == 2

    completed_rows = engine.list_tasks(tenant_id="t2", status="completed")
    assert completed_rows["count"] == 2


def test_execute_task_replays_task_output():
    engine = LocalExecutionEngine()
    payload = engine.dispatch_trigger(
        tenant_id="t3",
        trigger_id="tr-r",
        message="run again",
        channel="single_agent",
    )
    task_id = payload["results"][0]["task_id"]

    replay = engine.execute_task(tenant_id="t3", task_id=task_id)
    assert replay["task_id"] == task_id
    assert replay["status"] == "completed"
    assert replay["completed_at"]
    assert replay["output_data"]["error"] is None
    assert "trigger executed:" in replay["output_data"]["content"]
