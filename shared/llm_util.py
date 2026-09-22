"""Async LLM client for skill routing via match_skill prompt."""

from __future__ import annotations

import json
import logging
import os
from pathlib import Path
from typing import Any

import httpx

logger = logging.getLogger(__name__)

_DEFAULT_MATCH_RESULT: dict[str, str] = {"skill": "none", "reason": "none"}
_PROMPT_PATH = Path(__file__).resolve().parent / "match_skill.md"


class LlmUtil:
    """Call chat completions API to match user query against skill descriptions."""

    _api_url = ""
    _api_key = ""
    _model_name = ""
    _system_prompt = ""
    _initialized = False

    @classmethod
    def initialize(cls) -> None:
        cls._api_url = os.getenv("LLM_API_URL", "").rstrip("/")
        cls._api_key = os.getenv("LLM_API_KEY", "")
        cls._model_name = os.getenv("LLM_MODEL_NAME", "")
        cls._system_prompt = _PROMPT_PATH.read_text(encoding="utf-8")
        cls._initialized = True
        logger.info("LLM API URL: %s", cls._api_url or "(not configured)")
        logger.info("LLM model name: %s", cls._model_name or "(not configured)")
        logger.info(
            "LLM API key configured: %s",
            bool(cls._api_key and cls._api_key.lower() != "null"),
        )

    @classmethod
    async def match_skill(
        cls,
        query: str,
        skill_list: list[dict[str, str]],
    ) -> dict[str, str]:
        if not cls._initialized:
            cls.initialize()

        try:
            if not cls._api_url or not cls._api_key or not cls._model_name:
                logger.error(
                    "LLM config incomplete: url=%s, key=%s, model=%s",
                    bool(cls._api_url),
                    bool(cls._api_key),
                    bool(cls._model_name),
                )
                return dict(_DEFAULT_MATCH_RESULT)

            user_content = json.dumps(
                {"query": query, "skill_list": skill_list},
                ensure_ascii=False,
            )
            payload = {
                "model": cls._model_name,
                "messages": [
                    {"role": "system", "content": cls._system_prompt},
                    {"role": "user", "content": user_content},
                ],
            }
            headers = {
                "Authorization": f"Bearer {cls._api_key}",
                "Content-Type": "application/json",
            }
            url = f"{cls._api_url}/v1/chat/completions"

            async with httpx.AsyncClient(timeout=60.0, trust_env=False) as client:
                response = await client.post(url, json=payload, headers=headers)
                if response.is_error:
                    logger.error(
                        "LLM request failed: status=%s, body=%s",
                        response.status_code,
                        response.text[:2000],
                    )
                response.raise_for_status()
                body = response.json()

            content = body["choices"][0]["message"]["content"]
            return cls._parse_match_result(content)
        except Exception as exc:
            logger.exception("match_skill failed: %s", exc)
            return dict(_DEFAULT_MATCH_RESULT)

    @staticmethod
    def _parse_match_result(content: str) -> dict[str, str]:
        text = content.strip()
        if text.startswith("```"):
            lines = text.splitlines()
            lines = lines[1:]
            if lines and lines[-1].strip() == "```":
                lines = lines[:-1]
            text = "\n".join(lines).strip()

        result: dict[str, Any] = json.loads(text)
        skill = result.get("skill")
        reason = result.get("reason")
        if not isinstance(skill, str) or not isinstance(reason, str):
            raise ValueError(f"invalid match_skill response: {result}")
        return {"skill": skill, "reason": reason}
