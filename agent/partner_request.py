"""Map front-service partner chat requests to internal gateway fields."""

from __future__ import annotations

import json
from dataclasses import dataclass
from urllib.parse import urlparse

from typing import Any

from pydantic import BaseModel, ConfigDict, Field, field_validator

from agent.skill_selection import normalize_skill_name

PARTNER_REQ_JSON_PATH = "/tmp/runtime/requests/req.json"
SYSTEM_SKILL_OWNER_TYPE = 1
PRIVATE_SKILL_OWNER_TYPE = 2
SINGLE_AGENT_SKILL_VERSION_TYPE = 2
PARTNER_IMAGE_FILE_TYPES = frozenset({"png", "jpg", "jpeg", "image"})
MAX_PARTNER_IMAGE_URL_LENGTH = 2048


class PartnerEnv(BaseModel):
    model_config = ConfigDict(extra="allow")

    user_id: str = Field(alias="userId", min_length=1)
    enterprise_id: str = Field(default="", alias="enterpriseId")
    group_id: str = Field(default="", alias="groupId")
    location_info: str = Field(default="", alias="location_info")
    reply_id: str = Field(default="", alias="reply_id")
    expert_channel: str = Field(default="", alias="expert_channel")
    pig_farm_id: str = Field(default="", alias="pigFarmId")


class UserChat(BaseModel):
    model_config = ConfigDict(extra="ignore")

    role: str = ""
    content: str = ""
    file_url: str = Field(default="", alias="fileUrl")
    file_type: str = Field(default="", alias="fileType")
    source_key: str = Field(default="", alias="sourceKey")
    deep_thinking: int = Field(default=0, alias="deepThinking")
    search_type: int = Field(default=0, alias="searchType")
    expert_channel: str = Field(default="", alias="expert_channel")
    dataset_token: str = Field(default="", alias="datasetToken")
    skill_ids: str = Field(default="", alias="skillIds")
    request_params: dict[str, Any] = Field(
        default_factory=dict,
        alias="requestParams",
    )


class GeneralSkillInfo(BaseModel):
    model_config = ConfigDict(extra="ignore")

    name: str = ""
    name_cn: str = ""
    owner_type: int = 0
    owner_id: str = "0"
    version_type: int = Field(default=2, alias="version_type")


class AtGeneralSkillInfo(BaseModel):
    model_config = ConfigDict(extra="ignore")

    name: str = ""


AICORE_MODEL_TYPE = "2"
AICORE_MODEL_SUFFIX = "-aicore"


def _coerce_scalar_str(value: object) -> str:
    """Accept str/int/float for partner scalar fields and normalize to str."""
    if value is None:
        return ""
    if isinstance(value, str):
        return value.strip()
    if isinstance(value, bool):
        return str(value).lower()
    if isinstance(value, float) and value.is_integer():
        return str(int(value))
    return str(value).strip()


class PartnerAgentData(BaseModel):
    model_config = ConfigDict(extra="ignore")

    role_name: str = ""
    role_settings: str = ""
    model_type: str = ""
    model_name: str = ""

    @field_validator("model_type", mode="before")
    @classmethod
    def _normalize_model_type(cls, value: object) -> str:
        return _coerce_scalar_str(value)


class PartnerExtConfig(BaseModel):
    model_config = ConfigDict(extra="allow")

    system_id: str = ""

    @field_validator("system_id", mode="before")
    @classmethod
    def _normalize_system_id(cls, value: object) -> str:
        return _coerce_scalar_str(value)


class PartnerZskKnowledge(BaseModel):
    model_config = ConfigDict(extra="allow")

    knowledge_base_ids: list[str] = Field(default_factory=list)


class PartnerChatRequest(BaseModel):
    model_config = ConfigDict(extra="ignore")

    user_chats: list[UserChat] = Field(default_factory=list)
    at_general_skill_info: AtGeneralSkillInfo = Field(
        default_factory=AtGeneralSkillInfo,
    )
    general_skills_info: list[GeneralSkillInfo] = Field(default_factory=list)
    feedback_id: str = ""
    conversation_id: str = Field(min_length=1)
    env: PartnerEnv
    agent_data: PartnerAgentData = Field(default_factory=PartnerAgentData)
    ext_config: PartnerExtConfig = Field(default_factory=PartnerExtConfig)
    zsk_knowledge: PartnerZskKnowledge = Field(default_factory=PartnerZskKnowledge)
    debug: bool = False


@dataclass(frozen=True)
class MappedPartnerChat:
    user_id: str
    session_id: str
    message: str
    image_urls: list[str]
    owned_skills: list[str]
    selected_skills: list[str]
    private_skill_owners: dict[str, str]
    role_settings: str
    debug: bool
    is_aicore: bool = False
    aicore_model_name: str = ""
    aicore_system_id: str = ""
    aicore_dataset_token: str = ""
    aicore_trace_id: str = ""
    aicore_session_id: str = ""


def is_aicore_model_type(model_type: object) -> bool:
    """Return True when ``model_type`` selects the AICore channel."""
    if model_type is None:
        return False
    return str(model_type).strip() == AICORE_MODEL_TYPE


def strip_aicore_model_suffix(model_name: str) -> str:
    """Remove the ``-aicore`` suffix from a partner model name."""
    name = model_name.strip()
    if name.endswith(AICORE_MODEL_SUFFIX):
        return name[: -len(AICORE_MODEL_SUFFIX)]
    return name


def extract_dataset_token(user_chats: list[UserChat]) -> str:
    """Return ``datasetToken`` from the last effective user chat."""
    chat = last_user_chat(user_chats)
    if chat is None:
        return ""
    return chat.dataset_token.strip()


def resolve_aicore_model_name(model_name: str) -> str:
    """Validate and normalize the AICore model name from partner request."""
    stripped = strip_aicore_model_suffix(model_name)
    if not stripped:
        msg = "agent_data.model_name is required when model_type=2"
        raise ValueError(msg)
    return stripped


def validate_aicore_partner_request(body: PartnerChatRequest) -> None:
    """Ensure required AICore fields are present when model_type=2."""
    if not is_aicore_model_type(body.agent_data.model_type):
        return
    dataset_token = extract_dataset_token(body.user_chats)
    if not dataset_token:
        msg = "datasetToken is required when model_type=2"
        raise ValueError(msg)
    resolve_aicore_model_name(body.agent_data.model_name)
    system_id = body.ext_config.system_id.strip()
    if not system_id:
        msg = "ext_config.system_id is required when model_type=2"
        raise ValueError(msg)


def skill_logical_name(entry: GeneralSkillInfo) -> str:
    """Return the logical skill name used in owned/selected lists."""
    name = normalize_skill_name(entry.name.strip())
    if not name:
        msg = "skill name must not be empty"
        raise ValueError(msg)
    if entry.owner_type == PRIVATE_SKILL_OWNER_TYPE:
        owner_id = str(entry.owner_id).strip()
        if not owner_id:
            msg = "owner_id required when owner_type=2"
            raise ValueError(msg)
    elif entry.owner_type not in {0, SYSTEM_SKILL_OWNER_TYPE}:
        msg = f"unsupported owner_type: {entry.owner_type}"
        raise ValueError(msg)
    return name


def resolve_private_skill_owners(entries: list[GeneralSkillInfo]) -> dict[str, str]:
    """Map logical private skill names to ``owner_id`` for disk/proot resolution."""
    owners: dict[str, str] = {}
    for entry in entries:
        if entry.version_type != SINGLE_AGENT_SKILL_VERSION_TYPE:
            continue
        if entry.owner_type != PRIVATE_SKILL_OWNER_TYPE:
            continue
        name = skill_logical_name(entry)
        owner_id = str(entry.owner_id).strip()
        owners.setdefault(name, owner_id)
    return owners


def resolve_owned_skills(entries: list[GeneralSkillInfo]) -> list[str]:
    """Resolve owned skills to logical names, preserving first-seen order."""
    seen: set[str] = set()
    owned: list[str] = []
    for entry in entries:
        if entry.version_type != SINGLE_AGENT_SKILL_VERSION_TYPE:
            continue
        if not entry.name.strip():
            continue
        logical_name = skill_logical_name(entry)
        if logical_name in seen:
            continue
        seen.add(logical_name)
        owned.append(logical_name)
    if not owned:
        msg = "general_skills_info must contain at least one version_type=2 skill with a non-empty name"
        raise ValueError(msg)
    return owned


def build_skill_display_name_map(entries: list[GeneralSkillInfo]) -> dict[str, str]:
    """Map logical skill name to a bracketed Chinese label from ``name_cn``."""
    mapping: dict[str, str] = {}
    for entry in entries:
        name_cn = entry.name_cn.strip()
        if not name_cn or not entry.name.strip():
            continue
        try:
            logical_name = skill_logical_name(entry)
        except ValueError:
            continue
        mapping[logical_name] = f"[{name_cn}]"
    return mapping


def find_skill_entry_by_logical_name(
    entries: list[GeneralSkillInfo],
    logical_name: str,
) -> GeneralSkillInfo | None:
    target = normalize_skill_name(logical_name)
    if not target:
        return None
    for entry in entries:
        if normalize_skill_name(entry.name) == target:
            return entry
    return None


def resolve_selected_skills(
    entries: list[GeneralSkillInfo],
    at_skill: AtGeneralSkillInfo,
) -> list[str]:
    logical_name = normalize_skill_name(at_skill.name)
    if not logical_name:
        return []
    entry = find_skill_entry_by_logical_name(entries, logical_name)
    if entry is None:
        msg = f"at_general_skill_info.name not found in general_skills_info: {logical_name!r}"
        raise ValueError(msg)
    return [skill_logical_name(entry)]


def partner_question_id(feedback_id: str) -> str:
    """Derive question id from partner ``feedback_id`` (segment after ``#``)."""
    stripped = feedback_id.strip()
    if not stripped:
        return ""
    return stripped.split("#")[-1]


def normalize_partner_file_type(file_type: str) -> str:
    return file_type.strip().lower()


def is_partner_image_file_type(file_type: str) -> bool:
    return normalize_partner_file_type(file_type) in PARTNER_IMAGE_FILE_TYPES


def _validate_partner_image_url(file_url: str) -> str:
    url = file_url.strip()
    if not url:
        msg = "fileUrl is required when fileType is an image type"
        raise ValueError(msg)
    if len(url) > MAX_PARTNER_IMAGE_URL_LENGTH:
        msg = f"fileUrl exceeds {MAX_PARTNER_IMAGE_URL_LENGTH} characters"
        raise ValueError(msg)
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        msg = "fileUrl must be an http or https URL when fileType is an image type"
        raise ValueError(msg)
    return url


def _chat_has_payload(chat: UserChat) -> bool:
    if chat.content.strip():
        return True
    file_url = chat.file_url.strip()
    file_type = chat.file_type.strip()
    if file_url and is_partner_image_file_type(file_type):
        return True
    return False


def extract_message(user_chats: list[UserChat]) -> str:
    """Return content from the last user chat entry with text or image attachment."""
    chat = last_user_chat(user_chats)
    if chat is None:
        msg = (
            "user_chats must contain at least one entry with non-empty content "
            "or an image attachment"
        )
        raise ValueError(msg)
    return chat.content.strip()


def extract_image_urls(user_chats: list[UserChat]) -> list[str]:
    """Return image URLs from the last user chat when fileType is an image type."""
    chat = last_user_chat(user_chats)
    if chat is None:
        return []
    file_type = chat.file_type.strip()
    file_url = chat.file_url.strip()
    if not file_type and not file_url:
        return []
    if not file_type or not is_partner_image_file_type(file_type):
        return []
    return [_validate_partner_image_url(file_url)]


def last_user_chat(user_chats: list[UserChat]) -> UserChat | None:
    for chat in reversed(user_chats):
        if _chat_has_payload(chat):
            return chat
    return None


def build_req_json(body: PartnerChatRequest) -> dict[str, Any]:
    """Build sandbox ``req.json`` payload from partner env and user_chats."""
    chat = last_user_chat(body.user_chats)
    payload = body.env.model_dump(by_alias=True)

    expert_channel = body.env.expert_channel
    source_key = ""
    dataset_token = ""
    request_params: dict[str, Any] = {}
    if chat is not None:
        if chat.expert_channel.strip():
            expert_channel = chat.expert_channel.strip()
        source_key = chat.source_key.strip()
        dataset_token = chat.dataset_token.strip()
        request_params = chat.request_params

    payload["expert_channel"] = expert_channel
    payload["sourceKey"] = source_key
    payload["datasetToken"] = dataset_token
    payload["requestParams"] = request_params
    payload["zsk_knowledge"] = body.zsk_knowledge.model_dump(by_alias=True)
    payload["conversation_id"] = body.conversation_id.strip()
    return payload


def req_json_text(body: PartnerChatRequest) -> str:
    return json.dumps(build_req_json(body), ensure_ascii=False)


def map_partner_chat(body: PartnerChatRequest) -> MappedPartnerChat:
    validate_aicore_partner_request(body)
    is_aicore = is_aicore_model_type(body.agent_data.model_type)
    aicore_model_name = ""
    aicore_system_id = ""
    aicore_dataset_token = ""
    if is_aicore:
        aicore_model_name = resolve_aicore_model_name(body.agent_data.model_name)
        aicore_system_id = body.ext_config.system_id.strip()
        aicore_dataset_token = extract_dataset_token(body.user_chats)
    return MappedPartnerChat(
        user_id=body.env.user_id.strip(),
        session_id=body.conversation_id.strip(),
        message=extract_message(body.user_chats),
        image_urls=extract_image_urls(body.user_chats),
        owned_skills=resolve_owned_skills(body.general_skills_info),
        selected_skills=resolve_selected_skills(
            body.general_skills_info,
            body.at_general_skill_info,
        ),
        private_skill_owners=resolve_private_skill_owners(
            body.general_skills_info,
        ),
        role_settings=body.agent_data.role_settings.strip(),
        debug=body.debug,
        is_aicore=is_aicore,
        aicore_model_name=aicore_model_name,
        aicore_system_id=aicore_system_id,
        aicore_dataset_token=aicore_dataset_token,
        aicore_trace_id=body.feedback_id.strip(),
        aicore_session_id=body.conversation_id.strip(),
    )
