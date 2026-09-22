"""Client for querying user-authorized skill descriptions."""

from __future__ import annotations

import logging
import os
from typing import Any

import httpx

logger = logging.getLogger(__name__)


# Mock skills data for development/fallback
MOCK_SKILLS = [
    {
        "id": 1,
        "name": "fast-search",
        "name_cn": "快速搜索",
        "description": "从知识库快速检索相关内容，支持全文搜索和语义匹配",
        "icon": "fa-search",
        "bg": "#FEF3C7",
        "color": "#D97706",
        "usage": 6,
        "category": "数据查询",
        "status": "active",
    },
    {
        "id": 2,
        "name": "sql-query",
        "name_cn": "SQL 查询",
        "description": "从数据集中查询结构化数据，支持复杂 SQL 语句",
        "icon": "fa-database",
        "bg": "#E0F2FE",
        "color": "#0EA5E9",
        "usage": 5,
        "category": "数据查询",
        "status": "active",
    },
    {
        "id": 3,
        "name": "weekly-report",
        "name_cn": "周报生成",
        "description": "自动生成周报 PPT/Word，支持自定义模板",
        "icon": "fa-file-powerpoint",
        "bg": "#FEE2E2",
        "color": "#EF4444",
        "usage": 4,
        "category": "文档生成",
        "status": "active",
    },
    {
        "id": 4,
        "name": "email",
        "name_cn": "邮件发送",
        "description": "发送邮件通知，支持群发和附件",
        "icon": "fa-envelope",
        "bg": "#D1FAE5",
        "color": "#059669",
        "usage": 3,
        "category": "自动化",
        "status": "active",
    },
    {
        "id": 5,
        "name": "code-interpreter",
        "name_cn": "代码解释器",
        "description": "执行 Python/JS 代码，支持沙箱隔离",
        "icon": "fa-code",
        "bg": "#F3E8FF",
        "color": "#7C3AED",
        "usage": 2,
        "category": "分析",
        "status": "active",
    },
    {
        "id": 6,
        "name": "sentiment",
        "name_cn": "舆情分析",
        "description": "分析社交媒体舆情，生成分析报告",
        "icon": "fa-chart-line",
        "bg": "#E0E7FF",
        "color": "#4F46E5",
        "usage": 1,
        "category": "分析",
        "status": "active",
    },
    {
        "id": 7,
        "name": "data-visualization",
        "name_cn": "数据可视化",
        "description": "生成图表和可视化报表，支持多种图表类型",
        "icon": "fa-chart-bar",
        "bg": "#FCE7F3",
        "color": "#DB2777",
        "usage": 2,
        "category": "分析",
        "status": "active",
    },
    {
        "id": 8,
        "name": "document-extract",
        "name_cn": "文档抽取",
        "description": "从 PDF/Word 文档中抽取关键信息",
        "icon": "fa-file-alt",
        "bg": "#ECFDF5",
        "color": "#059669",
        "usage": 1,
        "category": "文档生成",
        "status": "pending",
    },
]


class SkillDescriptionService:
    """Static service for external skill description queries."""

    _endpoint_path = "/api/portal/v1/skill/general-skills/descriptions"
    _base_url = ""
    _api_key = ""
    _initialized = False
    _use_mock = False

    @classmethod
    def initialize(cls) -> None:
        cls._base_url = os.getenv("CHATAPI_BASE_URL", "").rstrip("/")
        cls._api_key = os.getenv("CHATAPI_API_KEY", "")
        # Enable mock mode if env variable is set or if external API is not configured
        cls._use_mock = os.getenv("USE_MOCK_SKILLS", "").lower() == "true"
        cls._initialized = True
        logger.info("Skill description service domain: %s", cls._base_url or "(not configured)")
        logger.info(
            "Skill description service API key configured: %s",
            bool(cls._api_key and cls._api_key.lower() != "null"),
        )
        logger.info("Skill description mock mode: %s", cls._use_mock)

    @classmethod
    def get_mock_skills(cls) -> list[dict[str, Any]]:
        """Return mock skills data for development."""
        return MOCK_SKILLS

    @staticmethod
    def query_user_skill_descriptions(
        user_id: int,
        group_id: int,
        enterprise_id: int,
        is_farm: bool = False,
        conversation_id: str | None = None,
    ) -> list[dict[str, Any]] | None:
        """Query skills from external API or return mock data."""
        if not SkillDescriptionService._initialized:
            SkillDescriptionService.initialize()

        # Return mock data if enabled or if external API is not configured
        if SkillDescriptionService._use_mock or not SkillDescriptionService._base_url:
            logger.info("Returning mock skills data")
            return MOCK_SKILLS

        if not SkillDescriptionService._api_key or SkillDescriptionService._api_key.lower() == "null":
            logger.warning("CHATAPI_API_KEY not configured, using mock data")
            return MOCK_SKILLS

        payload: dict[str, Any] = {
            "userId": user_id,
            "groupId": group_id,
            "isFarm": is_farm,
            "enterpriseId": enterprise_id,
        }
        if conversation_id is not None:
            payload["conversationId"] = conversation_id

        url = f"{SkillDescriptionService._base_url}{SkillDescriptionService._endpoint_path}"
        headers = {
            "Content-Type": "application/json",
            "X-API-Key": SkillDescriptionService._api_key,
        }

        try:
            response = httpx.post(url, json=payload, headers=headers, timeout=30.0)
            response.raise_for_status()
            result = response.json()
        except httpx.HTTPError as exc:
            logger.exception("Failed to query skill descriptions: %s, falling back to mock", exc)
            return MOCK_SKILLS
        except ValueError as exc:
            logger.exception("Invalid skill descriptions response JSON: %s, falling back to mock", exc)
            return MOCK_SKILLS

        if result.get("code") != 0:
            logger.warning(
                "Skill descriptions request failed, code=%s, msg=%s, falling back to mock",
                result.get("code"),
                result.get("msg"),
            )
            return MOCK_SKILLS

        data = result.get("data")
        if not isinstance(data, dict):
            logger.warning("Skill descriptions response data is not a dict, falling back to mock")
            return MOCK_SKILLS
        return data
