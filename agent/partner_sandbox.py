"""Write partner request context into the exec sandbox."""

from __future__ import annotations

from pathlib import PurePosixPath

from agent.local_command_sandbox import LocalCommandSandbox
from agent.partner_request import PARTNER_REQ_JSON_PATH, req_json_text
from agent.skill_access import agent_request_scope

PARTNER_REQ_JSON_DIR = str(PurePosixPath(PARTNER_REQ_JSON_PATH).parent)


class PartnerSandboxError(Exception):
    """Failed to prepare sandbox files for a partner chat request."""


def write_partner_req_json(
    sandbox: LocalCommandSandbox,
    *,
    user_id: str,
    owned_skills: list[str],
    selected_skills: list[str],
    private_skill_owners: dict[str, str] | None = None,
    req_json: str,
) -> str:
    """Create partner ``req.json`` for the current user inside the sandbox."""
    with agent_request_scope(
        user_id=user_id,
        owned_skills=owned_skills,
        selected_skills=selected_skills,
        private_skill_owners=private_skill_owners,
    ):
        mkdir = sandbox.execute(f"mkdir -p {PARTNER_REQ_JSON_DIR}", stream=False)
        if mkdir.exit_code != 0:
            detail = (mkdir.output or "").strip() or "mkdir failed"
            msg = f"failed to create {PARTNER_REQ_JSON_DIR}: {detail}"
            raise PartnerSandboxError(msg)

        result = sandbox.write(PARTNER_REQ_JSON_PATH, req_json)
        if result.error:
            msg = f"failed to write {PARTNER_REQ_JSON_PATH}: {result.error}"
            raise PartnerSandboxError(msg)

    return PARTNER_REQ_JSON_PATH


def write_partner_req_json_from_body(
    sandbox: LocalCommandSandbox,
    *,
    user_id: str,
    owned_skills: list[str],
    selected_skills: list[str],
    private_skill_owners: dict[str, str] | None = None,
    body,
) -> str:
    """Serialize ``req.json`` from a partner request body and write it."""
    return write_partner_req_json(
        sandbox,
        user_id=user_id,
        owned_skills=owned_skills,
        selected_skills=selected_skills,
        private_skill_owners=private_skill_owners,
        req_json=req_json_text(body),
    )
