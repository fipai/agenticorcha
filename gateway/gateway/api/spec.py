from __future__ import annotations
"""Agent Spec Lifecycle API - Control Plane Spec Management.

Endpoints:
- POST /api/v1/platform/agents/spec/draft       — Save agent spec draft
- GET  /api/v1/platform/agents/{agent_id}/spec/draft       — Get draft
- POST /api/v1/platform/agents/spec/validate   — Validate spec
- POST /api/v1/platform/agents/spec/publish     — Publish spec
- POST /api/v1/platform/agents/spec/rollback    — Rollback spec
- GET  /api/v1/platform/agents/{agent_id}/spec/history      — Version history
- GET  /api/v1/platform/agents/{agent_id}/spec/current       — Current version
"""
import logging
from datetime import datetime, timezone
from typing import Optional

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/api/v1/platform/agents", tags=["spec-lifecycle"])


# ---- Pydantic Models ----

class SpecDraftSaveRequest(BaseModel):
    agent_id: str
    spec: dict = Field(..., description="Agent specification content")
    operator_id: Optional[str] = None


class SpecDraftResponse(BaseModel):
    agent_id: str
    status: str = "draft"
    spec: dict
    updated_at: str
    message: str = "Draft saved successfully"


class SpecValidateRequest(BaseModel):
    agent_id: str
    spec: dict = Field(..., description="Agent specification to validate")
    operator_id: Optional[str] = None


class SpecValidateResponse(BaseModel):
    agent_id: str
    status: str
    validated: bool
    errors: list[dict] = Field(default_factory=list)
    validated_at: str
    message: str


class SpecPublishRequest(BaseModel):
    agent_id: str
    spec: dict = Field(..., description="Agent specification to publish")
    operator_id: Optional[str] = None
    changelog: Optional[str] = None


class SpecPublishResponse(BaseModel):
    agent_id: str
    version: str
    status: str = "published"
    published_at: str
    rollback_target: Optional[str] = None
    message: str


class SpecRollbackRequest(BaseModel):
    agent_id: str
    target_version: str = Field(..., description="Version to rollback to")
    operator_id: Optional[str] = None
    reason: Optional[str] = None


class SpecRollbackResponse(BaseModel):
    agent_id: str
    rolled_back_to: str
    current_version: str
    status: str = "published"
    rolled_back_at: str
    message: str


class SpecHistoryItem(BaseModel):
    version: str
    status: str
    published_at: str
    published_by: Optional[str] = None
    changelog: Optional[str] = None
    rollback_from: Optional[str] = None


class SpecHistoryResponse(BaseModel):
    agent_id: str
    history: list[SpecHistoryItem]
    total: int


class SpecCurrentResponse(BaseModel):
    agent_id: str
    version: str
    status: str
    published_at: str
    published_by: Optional[str] = None
    rollback_target: Optional[str] = None


# ---- In-Memory Store (for development; replace with platform-control persistence) ----

# draft_store: agent_id -> {spec, updated_at}
_draft_store: dict[str, dict] = {}
# published_store: agent_id -> {"current_version": str, "versions": {version: info}}
_published_store: dict[str, dict] = {}
_version_counter: dict[str, int] = {}


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _validate_spec_structure(spec: dict) -> tuple[bool, list[dict]]:
    """Validate basic spec structure. Returns (is_valid, errors)."""
    errors = []

    # Required top-level fields
    required_fields = ["name", "description"]
    for field in required_fields:
        if field not in spec or not str(spec.get(field, "")).strip():
            errors.append({
                "field": field,
                "message": f"'{field}' is required and must be non-empty",
            })

    # Check type constraints
    if "name" in spec and len(str(spec["name"])) > 200:
        errors.append({"field": "name", "message": "'name' must be 200 characters or less"})

    if "version" in spec and not str(spec["version"]).replace(".", "").replace("-", "").isalnum():
        errors.append({"field": "version", "message": "'version' must be a valid version string"})

    return len(errors) == 0, errors


# ---- Endpoints ----

@router.post("/spec/draft")
async def save_spec_draft(request: Request, body: SpecDraftSaveRequest):
    """Save or update an agent spec draft."""
    tenant_id = request.headers.get("x-tenant-id", "1")

    _draft_store[body.agent_id] = {
        "spec": body.spec,
        "updated_at": _now_iso(),
        "operator_id": body.operator_id,
        "tenant_id": tenant_id,
    }

    logger.info(f"Spec draft saved for agent_id={body.agent_id}, tenant={tenant_id}")

    return SpecDraftResponse(
        agent_id=body.agent_id,
        status="draft",
        spec=body.spec,
        updated_at=_draft_store[body.agent_id]["updated_at"],
    )


@router.get("/spec/draft")
async def get_spec_draft(request: Request, agent_id: str):
    """Get the current draft for an agent."""
    tenant_id = request.headers.get("x-tenant-id", "1")

    if agent_id not in _draft_store:
        raise HTTPException(status_code=404, detail=f"No draft found for agent_id={agent_id}")

    draft = _draft_store[agent_id]
    if draft.get("tenant_id") and draft["tenant_id"] != tenant_id:
        raise HTTPException(status_code=403, detail="Access denied to this agent's draft")

    return SpecDraftResponse(
        agent_id=agent_id,
        status="draft",
        spec=draft["spec"],
        updated_at=draft["updated_at"],
    )


@router.post("/spec/validate")
async def validate_spec(body: SpecValidateRequest):
    """Validate an agent specification.

    Checks structure and returns validation result.
    On success, status becomes 'validated'.
    """
    is_valid, errors = _validate_spec_structure(body.spec)

    if is_valid:
        # Mark as validated in draft store; auto-create if not exists
        if body.agent_id in _draft_store:
            _draft_store[body.agent_id]["validated"] = True
            _draft_store[body.agent_id]["validated_at"] = _now_iso()
        else:
            _draft_store[body.agent_id] = {
                "spec": body.spec,
                "updated_at": _now_iso(),
                "validated": True,
                "validated_at": _now_iso(),
            }

        return SpecValidateResponse(
            agent_id=body.agent_id,
            status="validated",
            validated=True,
            errors=[],
            validated_at=_now_iso(),
            message="Validation passed",
        )
    else:
        return SpecValidateResponse(
            agent_id=body.agent_id,
            status="draft",
            validated=False,
            errors=errors,
            validated_at=_now_iso(),
            message="Validation failed",
        )


@router.post("/spec/publish")
async def publish_spec(body: SpecPublishRequest):
    """Publish an agent specification.

    Prerequisites:
    - Spec must have been validated (status='validated')

    Creates an immutable published version record with rollback_target.
    """
    tenant_id = "1"  # resolved from request in production

    # Check if validated
    is_validated = False
    if body.agent_id in _draft_store:
        is_validated = _draft_store[body.agent_id].get("validated", False)

    if not is_validated:
        raise HTTPException(
            status_code=400,
            detail="Agent spec must be validated before publishing. Call /spec/validate first.",
        )

    # Generate version
    if body.agent_id not in _version_counter:
        _version_counter[body.agent_id] = 1
    else:
        _version_counter[body.agent_id] += 1

    version = f"v{_version_counter[body.agent_id]}.0.0"
    published_at = _now_iso()

    # Determine rollback target (current version before this publish)
    rollback_target = None
    if body.agent_id in _published_store:
        rollback_target = _published_store[body.agent_id].get("current_version")

    # Initialize or update published store
    if body.agent_id not in _published_store:
        _published_store[body.agent_id] = {
            "versions": {},
            "history": [],
        }

    _published_store[body.agent_id]["current_version"] = version
    _published_store[body.agent_id]["current_status"] = "published"
    _published_store[body.agent_id]["published_at"] = published_at
    _published_store[body.agent_id]["published_by"] = body.operator_id

    # Record version entry
    _published_store[body.agent_id]["versions"][version] = {
        "version": version,
        "status": "published",
        "published_at": published_at,
        "published_by": body.operator_id,
        "changelog": body.changelog,
        "spec": body.spec,
    }

    _published_store[body.agent_id]["history"].insert(0, {
        "version": version,
        "status": "published",
        "published_at": published_at,
        "published_by": body.operator_id,
        "changelog": body.changelog,
    })

    # Clear draft validation after publish
    if body.agent_id in _draft_store:
        _draft_store[body.agent_id]["validated"] = False
        _draft_store[body.agent_id]["validated_at"] = None

    logger.info(f"Spec published for agent_id={body.agent_id}, version={version}")

    return SpecPublishResponse(
        agent_id=body.agent_id,
        version=version,
        status="published",
        published_at=published_at,
        rollback_target=rollback_target,
        message=f"Spec published as {version}",
    )


@router.post("/spec/rollback")
async def rollback_spec(body: SpecRollbackRequest):
    """Rollback an agent spec to a previous published version.

    Prerequisites:
    - Target version must exist in publish history
    """
    if body.agent_id not in _published_store:
        raise HTTPException(
            status_code=404,
            detail=f"No published versions found for agent_id={body.agent_id}",
        )

    store = _published_store[body.agent_id]
    versions = store.get("versions", {})
    history = store.get("history", [])

    if body.target_version not in versions:
        raise HTTPException(
            status_code=404,
            detail=f"Version {body.target_version} not found in published history",
        )

    # Current version becomes rollback source
    current_version = store.get("current_version")

    # Perform rollback
    rollback_time = _now_iso()
    new_version = f"{body.target_version.lstrip('v')}.r1"
    new_version = f"v{new_version}"

    # Append rollback event to history
    history.insert(0, {
        "version": new_version,
        "status": "published",
        "published_at": rollback_time,
        "published_by": body.operator_id,
        "rollback_from": current_version,
        "reason": body.reason,
    })

    # Update current pointer
    store["current_version"] = new_version
    store["current_status"] = "published"
    store["published_at"] = rollback_time
    store["published_by"] = body.operator_id
    store["rollback_target"] = body.target_version

    # Record new rollback version
    versions[new_version] = {
        "version": new_version,
        "status": "published",
        "published_at": rollback_time,
        "published_by": body.operator_id,
        "rollback_from": current_version,
        "rollback_to": body.target_version,
        "reason": body.reason,
    }

    logger.info(
        f"Spec rolled back for agent_id={body.agent_id} "
        f"from {current_version} to {body.target_version} (new: {new_version})"
    )

    return SpecRollbackResponse(
        agent_id=body.agent_id,
        rolled_back_to=body.target_version,
        current_version=new_version,
        status="published",
        rolled_back_at=rollback_time,
        message=f"Rolled back to {body.target_version}",
    )


@router.get("/spec/history")
async def get_spec_history(request: Request, agent_id: str):
    """Get published version history for an agent."""
    tenant_id = request.headers.get("x-tenant-id", "1")

    if agent_id not in _published_store:
        return SpecHistoryResponse(agent_id=agent_id, history=[], total=0)

    store = _published_store[agent_id]
    history = store.get("history", [])

    return SpecHistoryResponse(
        agent_id=agent_id,
        history=[SpecHistoryItem(**item) for item in history],
        total=len(history),
    )


@router.get("/spec/current")
async def get_spec_current(request: Request, agent_id: str):
    """Get current published version info for an agent."""
    tenant_id = request.headers.get("x-tenant-id", "1")

    if agent_id not in _published_store:
        raise HTTPException(status_code=404, detail=f"No published versions found for agent_id={agent_id}")

    store = _published_store[agent_id]

    return SpecCurrentResponse(
        agent_id=agent_id,
        version=store.get("current_version", ""),
        status=store.get("current_status", "unknown"),
        published_at=store.get("published_at", ""),
        published_by=store.get("published_by"),
        rollback_target=store.get("rollback_target"),
    )
