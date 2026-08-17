from __future__ import annotations

import hashlib
from datetime import datetime, timezone
from threading import Lock
from typing import Any, Optional
from uuid import uuid4

from app.model_client import InfrastructureModelClient


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


class LocalExecutionEngine:
    """Runtime local execution adapter without external compatibility dependency."""

    def __init__(self) -> None:
        self._infra_model_client = InfrastructureModelClient()
        self._infra_model_enabled = True
        self._infra_model_auto_max_len = 120
        self._ready = True
        self._error: Optional[str] = None
        self._tasks: dict[str, dict[str, Any]] = {}
        self._task_lock = Lock()

    @property
    def ready(self) -> bool:
        return self._ready

    @property
    def error(self) -> Optional[str]:
        return self._error

    def execute(
        self,
        *,
        tenant_id: str,
        message: str,
        user_id: Optional[str] = None,
        session_id: Optional[str] = None,
        channel_hint: Optional[str] = None,
        context: Optional[dict[str, Any]] = None,
    ) -> dict[str, Any]:
        trace_meta = self._build_trace_metadata(
            tenant_id=tenant_id,
            session_id=session_id,
            message=message,
            channel_hint=channel_hint,
            context=context,
        )

        if self._should_use_infra_model_gateway(channel_hint=channel_hint, message=message):
            try:
                data = self._infra_model_client.chat(
                    tenant_id=tenant_id,
                    user_id=user_id,
                    message=message,
                    temperature=0.7,
                    trace_id=trace_meta.get("trace_id"),
                    run_id=trace_meta.get("run_id"),
                    parent_run_id=trace_meta.get("parent_run_id"),
                )
                usage = data.get("usage") if isinstance(data.get("usage"), dict) else {}
                return {
                    "content": data.get("content", "") if isinstance(data, dict) else "",
                    "channel": "direct_llm",
                    "metadata": {**trace_meta, "model_gateway": "infrastructure", "usage": usage},
                    "error": data.get("error") if isinstance(data, dict) else None,
                }
            except Exception as exc:
                trace_meta["model_gateway_fallback"] = True
                trace_meta["model_gateway_error"] = str(exc)

        try:
            data = self._infra_model_client.chat(
                tenant_id=tenant_id,
                user_id=user_id,
                message=message,
                temperature=0.7,
                trace_id=trace_meta.get("trace_id"),
                run_id=trace_meta.get("run_id"),
                parent_run_id=trace_meta.get("parent_run_id"),
            )
            usage = data.get("usage") if isinstance(data.get("usage"), dict) else {}
            target_channel = channel_hint if channel_hint and channel_hint != "auto" else "single_agent"
            return {
                "content": data.get("content", "") if isinstance(data, dict) else "",
                "channel": target_channel,
                "metadata": {**trace_meta, "model_gateway": "infrastructure", "usage": usage},
                "error": data.get("error") if isinstance(data, dict) else None,
            }
        except Exception as exc:
            return {
                "content": "",
                "channel": channel_hint or "runtime",
                "metadata": trace_meta,
                "error": f"runtime execute error: {str(exc)}",
            }

    @staticmethod
    def _parse_bool(value: Any, default: bool) -> bool:
        if isinstance(value, bool):
            return value
        if isinstance(value, int):
            return value != 0
        if isinstance(value, str):
            text = value.strip().lower()
            if text in {"1", "true", "yes", "on"}:
                return True
            if text in {"0", "false", "no", "off"}:
                return False
        return default

    def _should_use_infra_model_gateway(self, *, channel_hint: Optional[str], message: str) -> bool:
        if not self._infra_model_enabled:
            return False
        hint = (channel_hint or "auto").strip().lower()
        if hint == "direct_llm":
            return True
        if hint in {"single_agent", "multi_agent"}:
            return False
        # auto mode: simple short utterance defaults to model gateway.
        return len((message or "").strip()) <= self._infra_model_auto_max_len

    def _build_trace_metadata(
        self,
        *,
        tenant_id: str,
        session_id: Optional[str],
        message: str,
        channel_hint: Optional[str],
        context: Optional[dict[str, Any]],
    ) -> dict[str, Any]:
        ctx = context if isinstance(context, dict) else {}
        upstream_run_id = ctx.get("run_id")
        upstream_parent = ctx.get("parent_run_id")
        upstream_trace = ctx.get("trace_id")

        seed = "|".join(
            [
                str(tenant_id or ""),
                str(session_id or ""),
                str(channel_hint or "auto"),
                str(message or ""),
            ]
        ).encode("utf-8")
        deterministic_run_id = hashlib.sha256(seed).hexdigest()[:24]
        run_id = str(upstream_run_id or deterministic_run_id)
        parent_run_id = str(upstream_parent) if upstream_parent else None
        trace_id = str(upstream_trace or run_id)

        return {
            "run_id": run_id,
            "parent_run_id": parent_run_id,
            "trace_id": trace_id,
        }

    def list_tasks(
        self,
        *,
        tenant_id: str,
        ordering: Optional[str] = None,
        status: Optional[str] = None,
        task_type: Optional[str] = None,
    ) -> dict[str, Any]:
        with self._task_lock:
            rows = [dict(task) for task in self._tasks.values() if str(task.get("tenant_id")) == str(tenant_id)]

        if status:
            rows = [row for row in rows if str(row.get("status")) == str(status)]
        if task_type:
            rows = [row for row in rows if str(row.get("task_type")) == str(task_type)]

        field = "created_at"
        reverse = True
        if isinstance(ordering, str) and ordering.strip():
            token = ordering.strip()
            reverse = token.startswith("-")
            field = token[1:] if reverse else token
            if field not in {"created_at", "completed_at", "task_id", "status"}:
                field = "created_at"
                reverse = True

        rows = sorted(rows, key=lambda x: str(x.get(field) or ""), reverse=reverse)
        return {"count": len(rows), "results": rows}

    def get_task_detail(self, *, tenant_id: str, task_id: str) -> dict[str, Any]:
        with self._task_lock:
            task = self._tasks.get(str(task_id))
            if task is None or str(task.get("tenant_id")) != str(tenant_id):
                raise LookupError("task not found")
            return dict(task)

    def execute_task(self, *, tenant_id: str, task_id: str) -> dict[str, Any]:
        with self._task_lock:
            existing = self._tasks.get(str(task_id))
            if existing is None or str(existing.get("tenant_id")) != str(tenant_id):
                raise LookupError("task not found")
            task = dict(existing)
            task["status"] = "running"
            task["completed_at"] = None
            task["output_data"] = {}
            self._tasks[str(task_id)] = task

        input_data = task.get("input_data") if isinstance(task.get("input_data"), dict) else {}
        message = str(input_data.get("message") or "")
        channel = str(input_data.get("channel") or "single_agent")
        result = self._run_task_logic(message=message, channel=channel)

        with self._task_lock:
            task = dict(self._tasks[str(task_id)])
            task["status"] = "failed" if result.get("error") else "completed"
            task["completed_at"] = _utc_now_iso()
            task["output_data"] = result
            self._tasks[str(task_id)] = task
            return dict(task)

    def _run_task_logic(self, *, message: str, channel: str) -> dict[str, Any]:
        content = f"trigger executed: {(message or '').strip()[:200]}"
        return {"channel": channel or "single_agent", "content": content, "error": None}

    def dispatch_trigger(
        self,
        *,
        tenant_id: str,
        trigger_id: Optional[str] = None,
        event_type: Optional[str] = None,
        message: Optional[str] = None,
        channel: Optional[str] = None,
        agent_id: Optional[str] = None,
    ) -> dict[str, Any]:
        task_id = str(uuid4())
        created_at = _utc_now_iso()
        input_data = {
            "trigger_id": trigger_id,
            "trigger_name": trigger_id or "manual-trigger",
            "event_type": event_type,
            "message": message or "",
            "channel": channel or "single_agent",
            "agent_id": agent_id,
        }
        task = {
            "task_id": task_id,
            "tenant_id": str(tenant_id),
            "status": "running",
            "task_type": "execution",
            "input_data": input_data,
            "output_data": {},
            "created_at": created_at,
            "completed_at": None,
        }
        with self._task_lock:
            self._tasks[task_id] = task

        result = self._run_task_logic(message=str(message or ""), channel=str(channel or "single_agent"))
        with self._task_lock:
            task = dict(self._tasks[task_id])
            task["status"] = "failed" if result.get("error") else "completed"
            task["output_data"] = result
            task["completed_at"] = _utc_now_iso()
            self._tasks[task_id] = task

        return {"count": 1, "results": [{"task_id": task_id, "status": task["status"]}]}


_ENGINE: LocalExecutionEngine | None = None


def get_local_execution_engine() -> LocalExecutionEngine:
    global _ENGINE
    if _ENGINE is None:
        _ENGINE = LocalExecutionEngine()
    return _ENGINE
