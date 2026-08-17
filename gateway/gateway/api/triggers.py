from __future__ import annotations
"""Trigger Management API - Manual Invoke and Webhook Support.

Endpoints:
- POST /api/v1/platform/triggers/{trigger_id}/invoke  — Manual trigger invoke
- POST /api/v1/platform/triggers/webhook/{trigger_id}  — Webhook callback entry
"""
import hashlib
import hmac
import logging
import time
from datetime import datetime, timezone
from typing import Optional

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/platform/triggers", tags=["triggers"])


# ---- Pydantic Models ----

class TriggerInvokeRequest(BaseModel):
    """Request body for manual trigger invoke."""
    payload: Optional[dict] = Field(None, description="Custom payload to pass to trigger")
    operator_id: Optional[str] = Field(None, description="Operator invoking the trigger")
    run_id: Optional[str] = Field(None, description="Optional run_id to associate")


class TriggerInvokeResponse(BaseModel):
    """Response from trigger invoke."""
    trigger_id: str
    run_id: str
    status: str
    invoked_at: str
    message: str
    result: Optional[dict] = None
    error: Optional[str] = None


class WebhookCallbackRequest(BaseModel):
    """Request body for webhook callback (some providers use POST)."""
    event: Optional[str] = None
    data: Optional[dict] = None
    timestamp: Optional[str] = None


class WebhookResponse(BaseModel):
    """Response from webhook callback."""
    trigger_id: str
    received_at: str
    status: str
    message: str
    run_id: Optional[str] = None


# ---- In-Memory Run Store (for development; replace with platform-runtime persistence) ----

_trigger_runs: dict[str, list[dict]] = {}  # trigger_id -> list of run records
_trigger_configs: dict[str, dict] = {}  # trigger_id -> trigger config (type, adapter, etc.)


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _random_hex() -> str:
    import random as _random
    return format(_random.randint(0, 0xFFFFFF), 'x')


def _generate_run_id(trigger_id: str) -> str:
    """Generate a unique run ID for trigger execution."""
    timestamp = str(int(time.time() * 1000))
    raw = f"{trigger_id}-{timestamp}-{_random_hex()}"
    return f"run_{hashlib.md5(raw.encode()).hexdigest()[:12]}"


def _verify_webhook_signature(
    payload: bytes,
    signature: Optional[str],
    secret: Optional[str] = None,
) -> bool:
    """
    Verify webhook signature if configured.

    Supports:
    - GitHub-style: X-Hub-Signature-256 header with HMAC-SHA256
    - Custom: X-Webhook-Signature header with HMAC-SHA256

    Returns True if no signature is configured (open webhook).
    """
    if not signature or not secret:
        return True  # No verification configured, allow

    try:
        expected = "sha256=" + hmac.new(
            secret.encode(),
            payload,
            hashlib.sha256
        ).hexdigest()
        return hmac.compare_digest(expected, signature)
    except Exception:
        return False


async def _execute_trigger_actions(trigger_id: str, run_id: str, payload: dict) -> dict:
    """
    Execute trigger actions including adapter calls.

    Integrates with:
    - platform-runtime for task execution
    - adapters.py for external system calls (data/ops/crm)
    """
    import httpx

    from gateway.settings import settings

    trigger_config = _trigger_configs.get(trigger_id, {})
    trigger_type = trigger_config.get("type", "manual")

    result = {
        "run_id": run_id,
        "trigger_id": trigger_id,
        "trigger_type": trigger_type,
        "executed_at": _now_iso(),
        "actions": [],
        "status": "completed",
    }

    # Get adapter configuration
    adapter_calls = trigger_config.get("adapter_calls", [])

    # Execute adapter calls in order (sequential for now, parallel support via mode)
    for idx, call in enumerate(adapter_calls):
        adapter_type = call.get("type")
        call_mode = call.get("mode", "sequential")  # sequential or parallel
        call_config = call.get("config", {})

        action_result = {
            "index": idx,
            "type": "adapter",
            "adapter_type": adapter_type,
            "status": "pending",
            "started_at": _now_iso(),
        }

        try:
            if adapter_type == "data":
                # Call data platform adapter
                query = call_config.get("query", payload.get("message", ""))
                async with httpx.AsyncClient(timeout=httpx.Timeout(30.0)) as client:
                    resp = await client.post(
                        f"{getattr(settings, 'dataplatform_base_url', 'http://localhost:8090')}/query",
                        json={"query": query, "params": payload},
                        headers={"content-type": "application/json", "x-tenant-id": payload.get("tenant_id", "1")},
                    )
                    resp.raise_for_status()
                    action_result["status"] = "completed"
                    action_result["output"] = resp.json()

            elif adapter_type == "ops":
                # Call ops brain adapter
                insight = call_config.get("insight", payload)
                async with httpx.AsyncClient(timeout=httpx.Timeout(30.0)) as client:
                    resp = await client.post(
                        f"{getattr(settings, 'opsbrain_base_url', 'http://localhost:8070')}/insights",
                        json={"insight": insight, "topic": call_config.get("topic")},
                        headers={"content-type": "application/json", "x-tenant-id": payload.get("tenant_id", "1")},
                    )
                    resp.raise_for_status()
                    action_result["status"] = "completed"
                    action_result["output"] = resp.json()

            elif adapter_type == "crm":
                # Call CRM adapter
                lead_data = call_config.get("lead_data", {})
                async with httpx.AsyncClient(timeout=httpx.Timeout(30.0)) as client:
                    resp = await client.post(
                        f"{getattr(settings, 'crm_base_url', 'http://localhost:8060')}/leads",
                        json={
                            "name": lead_data.get("name", "Unknown"),
                            "company": lead_data.get("company"),
                            "phone": lead_data.get("phone"),
                            "email": lead_data.get("email"),
                            "source": "trigger",
                            "custom_fields": {"trigger_id": trigger_id, "run_id": run_id},
                        },
                        headers={"content-type": "application/json", "x-tenant-id": payload.get("tenant_id", "1")},
                    )
                    resp.raise_for_status()
                    action_result["status"] = "completed"
                    action_result["output"] = resp.json()

            else:
                action_result["status"] = "skipped"
                action_result["error"] = f"Unknown adapter type: {adapter_type}"

        except httpx.TimeoutException:
            action_result["status"] = "failed"
            action_result["error"] = "Adapter call timed out"
        except httpx.HTTPStatusError as e:
            action_result["status"] = "failed"
            action_result["error"] = f"HTTP {e.response.status_code}: {str(e)}"
        except Exception as e:
            action_result["status"] = "failed"
            action_result["error"] = str(e)

        action_result["finished_at"] = _now_iso()
        result["actions"].append(action_result)

        # If any action fails and stop_on_error is set, stop execution
        if action_result["status"] == "failed" and call.get("stop_on_error", False):
            result["status"] = "partial_failure"
            break

    # If no adapter calls configured, just mark complete
    if not adapter_calls:
        result["actions"].append({
            "type": "trigger",
            "status": "completed",
            "message": "No adapter calls configured",
        })

    return result


# ---- Endpoints ----

@router.post("/{trigger_id}/invoke", response_model=TriggerInvokeResponse)
async def invoke_trigger(
    trigger_id: str,
    request: Request,
    body: Optional[TriggerInvokeRequest] = None,
):
    """
    Manually invoke a trigger.

    POST /api/v1/platform/triggers/{trigger_id}/invoke

    This endpoint:
    - Accepts optional custom payload
    - Creates a new run record
    - Executes trigger actions (including adapter calls as subsequent steps)
    - Persists errors to run steps
    - Returns execution result or error info
    """
    tenant_id = request.headers.get("x-tenant-id", "1")
    operator_id = body.operator_id if body and body.operator_id else None

    # Check if trigger exists (proxy to agentbuilder for actual trigger config)
    # For development, we use in-memory store
    if trigger_id not in _trigger_configs:
        # Try to get from agentbuilder
        logger.info(f"Trigger config not found locally for {trigger_id}, would proxy to agentbuilder")

    # Generate run ID
    run_id = body.run_id if body and body.run_id else _generate_run_id(trigger_id)

    # Initialize run record
    run_record = {
        "run_id": run_id,
        "trigger_id": trigger_id,
        "tenant_id": tenant_id,
        "operator_id": operator_id,
        "status": "running",
        "started_at": _now_iso(),
        "finished_at": None,
        "payload": body.payload if body and body.payload else {},
        "steps": [],
        "error": None,
        "result": None,
    }

    # Store run record
    if trigger_id not in _trigger_runs:
        _trigger_runs[trigger_id] = []
    _trigger_runs[trigger_id].insert(0, run_record)

    # Execute trigger actions
    try:
        payload = body.payload if body and body.payload else {}
        result = await _execute_trigger_actions(trigger_id, run_id, payload)

        # Update run record on success
        run_record["status"] = "completed"
        run_record["finished_at"] = _now_iso()
        run_record["result"] = result

        logger.info(f"Trigger invoked successfully: trigger_id={trigger_id}, run_id={run_id}")

        return TriggerInvokeResponse(
            trigger_id=trigger_id,
            run_id=run_id,
            status="completed",
            invoked_at=run_record["started_at"],
            message=f"Trigger {trigger_id} invoked successfully",
            result=result,
        )

    except Exception as e:
        # Update run record on error
        run_record["status"] = "failed"
        run_record["finished_at"] = _now_iso()
        run_record["error"] = str(e)

        # Add error step
        run_record["steps"].append({
            "step": "trigger_execution",
            "status": "failed",
            "error": str(e),
            "timestamp": _now_iso(),
        })

        logger.error(f"Trigger invoke failed: trigger_id={trigger_id}, error={str(e)}")

        return TriggerInvokeResponse(
            trigger_id=trigger_id,
            run_id=run_id,
            status="failed",
            invoked_at=run_record["started_at"],
            message=f"Trigger invoke failed: {str(e)}",
            error=str(e),
        )


@router.post("/webhook/{trigger_id}", response_model=WebhookResponse)
async def webhook_callback(
    trigger_id: str,
    request: Request,
    body: Optional[WebhookCallbackRequest] = None,
):
    """
    Webhook callback entry point for external trigger events.

    POST /api/v1/platform/triggers/webhook/{trigger_id}

    Features:
    - Signature verification (optional, configured per trigger)
    - Event type mapping
    - Automatic run creation
    """
    tenant_id = request.headers.get("x-tenant-id", "1")
    received_at = _now_iso()

    # Get raw body for signature verification
    raw_body = await request.body()

    # Verify signature if configured
    trigger_config = _trigger_configs.get(trigger_id, {})
    webhook_secret = trigger_config.get("webhook_secret")

    signature = request.headers.get("x-hub-signature-256") or request.headers.get("x-webhook-signature")
    if webhook_secret:
        if not _verify_webhook_signature(raw_body, signature, webhook_secret):
            logger.warning(f"Webhook signature verification failed for trigger_id={trigger_id}")
            return WebhookResponse(
                trigger_id=trigger_id,
                received_at=received_at,
                status="rejected",
                message="Invalid webhook signature",
            )

    # Parse event type from headers or body
    event_type = request.headers.get("x-github-event") or request.headers.get("x-event-type")
    if body and body.event:
        event_type = body.event

    # Map event type to trigger action
    event_mapping = trigger_config.get("event_mapping", {})
    mapped_action = event_mapping.get(event_type, event_type) if event_type else "default"

    # Generate run ID
    run_id = _generate_run_id(trigger_id)

    # Prepare webhook payload
    webhook_payload = {
        "event_type": event_type,
        "action": mapped_action,
        "headers": dict(request.headers),
        "body": body.dict() if body else {},
        "timestamp": received_at,
    }

    # Store run record
    run_record = {
        "run_id": run_id,
        "trigger_id": trigger_id,
        "tenant_id": tenant_id,
        "type": "webhook",
        "event_type": event_type,
        "status": "received",
        "received_at": received_at,
        "finished_at": None,
        "payload": webhook_payload,
        "steps": [],
        "error": None,
    }

    if trigger_id not in _trigger_runs:
        _trigger_runs[trigger_id] = []
    _trigger_runs[trigger_id].insert(0, run_record)

    # Execute webhook trigger asynchronously (in production, would queue this)
    try:
        result = await _execute_trigger_actions(trigger_id, run_id, webhook_payload)
        run_record["status"] = "completed"
        run_record["finished_at"] = _now_iso()
        run_record["result"] = result

        logger.info(f"Webhook processed: trigger_id={trigger_id}, run_id={run_id}, event={event_type}")

        return WebhookResponse(
            trigger_id=trigger_id,
            received_at=received_at,
            status="processed",
            message=f"Webhook event {event_type} processed successfully",
            run_id=run_id,
        )

    except Exception as e:
        run_record["status"] = "failed"
        run_record["finished_at"] = _now_iso()
        run_record["error"] = str(e)

        logger.error(f"Webhook processing failed: trigger_id={trigger_id}, error={str(e)}")

        return WebhookResponse(
            trigger_id=trigger_id,
            received_at=received_at,
            status="failed",
            message=f"Webhook processing failed: {str(e)}",
            run_id=run_id,
        )


@router.get("/{trigger_id}/runs")
async def list_trigger_runs(
    trigger_id: str,
    request: Request,
    limit: int = 20,
    offset: int = 0,
):
    """
    List runs for a specific trigger.

    GET /api/v1/platform/triggers/{trigger_id}/runs?limit=20&offset=0
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    runs = _trigger_runs.get(trigger_id, [])
    # Filter by tenant (in production, would query by tenant_id)
    total = len(runs)
    paginated = runs[offset:offset + limit]

    return {
        "trigger_id": trigger_id,
        "runs": paginated,
        "total": total,
        "limit": limit,
        "offset": offset,
    }


@router.get("/{trigger_id}/runs/{run_id}")
async def get_trigger_run(
    trigger_id: str,
    run_id: str,
    request: Request,
):
    """
    Get details of a specific trigger run.

    GET /api/v1/platform/triggers/{trigger_id}/runs/{run_id}
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    runs = _trigger_runs.get(trigger_id, [])
    for run in runs:
        if run["run_id"] == run_id:
            return run

    raise HTTPException(status_code=404, detail=f"Run {run_id} not found for trigger {trigger_id}")


# ---- Trigger Config Management ----

class TriggerConfigRequest(BaseModel):
    """Request body for creating/updating a trigger config."""
    name: str
    type: str = "manual"
    description: Optional[str] = None
    is_active: bool = True
    adapter_calls: list[dict] = Field(default_factory=list)
    webhook_secret: Optional[str] = None
    event_mapping: dict = Field(default_factory=dict)


class TriggerConfigResponse(BaseModel):
    """Response for trigger config."""
    id: str
    name: str
    type: str
    description: Optional[str]
    is_active: bool
    adapter_calls: list[dict]
    webhook_secret: Optional[str]
    event_mapping: dict
    created_at: str
    updated_at: str


@router.get("/", response_model=list[TriggerConfigResponse])
async def list_triggers(request: Request):
    """
    List all trigger configurations.

    GET /api/v1/platform/triggers/
    """
    tenant_id = request.headers.get("x-tenant-id", "1")
    configs = []
    for trigger_id, config in _trigger_configs.items():
        if config.get("tenant_id") == tenant_id or config.get("tenant_id") is None:
            configs.append(TriggerConfigResponse(
                id=trigger_id,
                name=config.get("name", trigger_id),
                type=config.get("type", "manual"),
                description=config.get("description"),
                is_active=config.get("is_active", True),
                adapter_calls=config.get("adapter_calls", []),
                webhook_secret=config.get("webhook_secret"),
                event_mapping=config.get("event_mapping", {}),
                created_at=config.get("created_at", _now_iso()),
                updated_at=config.get("updated_at", _now_iso()),
            ))
    return configs


@router.post("/", response_model=TriggerConfigResponse)
async def create_trigger_config(request: Request, body: TriggerConfigRequest):
    """
    Create a new trigger configuration.

    POST /api/v1/platform/triggers/
    """
    import uuid
    tenant_id = request.headers.get("x-tenant-id", "1")
    trigger_id = str(uuid.uuid4())[:8]

    config = {
        "name": body.name,
        "type": body.type,
        "description": body.description,
        "is_active": body.is_active,
        "adapter_calls": body.adapter_calls,
        "webhook_secret": body.webhook_secret,
        "event_mapping": body.event_mapping,
        "tenant_id": tenant_id,
        "created_at": _now_iso(),
        "updated_at": _now_iso(),
    }

    _trigger_configs[trigger_id] = config

    logger.info(f"Trigger config created: trigger_id={trigger_id}, name={body.name}, tenant={tenant_id}")

    return TriggerConfigResponse(
        id=trigger_id,
        name=config["name"],
        type=config["type"],
        description=config["description"],
        is_active=config["is_active"],
        adapter_calls=config["adapter_calls"],
        webhook_secret=config.get("webhook_secret"),
        event_mapping=config["event_mapping"],
        created_at=config["created_at"],
        updated_at=config["updated_at"],
    )


@router.put("/{trigger_id}/", response_model=TriggerConfigResponse)
async def update_trigger_config(trigger_id: str, request: Request, body: TriggerConfigRequest):
    """
    Update an existing trigger configuration.

    PUT /api/v1/platform/triggers/{trigger_id}/
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    if trigger_id not in _trigger_configs:
        raise HTTPException(status_code=404, detail=f"Trigger {trigger_id} not found")

    config = _trigger_configs[trigger_id]
    if config.get("tenant_id") and config["tenant_id"] != tenant_id:
        raise HTTPException(status_code=403, detail="Access denied to this trigger")

    config.update({
        "name": body.name,
        "type": body.type,
        "description": body.description,
        "is_active": body.is_active,
        "adapter_calls": body.adapter_calls,
        "webhook_secret": body.webhook_secret,
        "event_mapping": body.event_mapping,
        "updated_at": _now_iso(),
    })

    logger.info(f"Trigger config updated: trigger_id={trigger_id}")

    return TriggerConfigResponse(
        id=trigger_id,
        name=config["name"],
        type=config["type"],
        description=config["description"],
        is_active=config["is_active"],
        adapter_calls=config["adapter_calls"],
        webhook_secret=config.get("webhook_secret"),
        event_mapping=config["event_mapping"],
        created_at=config["created_at"],
        updated_at=config["updated_at"],
    )


@router.delete("/{trigger_id}/")
async def delete_trigger_config(trigger_id: str, request: Request):
    """
    Delete a trigger configuration.

    DELETE /api/v1/platform/triggers/{trigger_id}/
    """
    tenant_id = request.headers.get("x-tenant-id", "1")

    if trigger_id not in _trigger_configs:
        raise HTTPException(status_code=404, detail=f"Trigger {trigger_id} not found")

    config = _trigger_configs[trigger_id]
    if config.get("tenant_id") and config["tenant_id"] != tenant_id:
        raise HTTPException(status_code=403, detail="Access denied to this trigger")

    del _trigger_configs[trigger_id]
    logger.info(f"Trigger config deleted: trigger_id={trigger_id}")

    return {"message": f"Trigger {trigger_id} deleted successfully"}
