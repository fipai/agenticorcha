from __future__ import annotations

import os
from abc import ABC, abstractmethod
from typing import Any, Dict, List

import httpx


class BaseProvider(ABC):
    @abstractmethod
    def chat(self, *, model: str, messages: List[Dict[str, str]], temperature: float) -> Dict[str, Any]:
        raise NotImplementedError


class MockProvider(BaseProvider):
    def chat(self, *, model: str, messages: List[Dict[str, str]], temperature: float) -> Dict[str, Any]:
        text = " ".join([m.get("content", "") for m in messages if isinstance(m, dict)]).strip()
        prompt_tokens = max(1, len(text) // 4)
        completion = f"[mock:{model}] {text[:200]}" if text else f"[mock:{model}] ok"
        return {
            "content": completion,
            "usage": {
                "prompt_tokens": prompt_tokens,
                "completion_tokens": max(1, len(completion) // 4),
                "total_tokens": prompt_tokens + max(1, len(completion) // 4),
            },
        }


class OpenAIProvider(BaseProvider):
    def __init__(self) -> None:
        self.api_key = os.environ.get("OPENAI_API_KEY", "")
        self.base_url = os.environ.get("OPENAI_BASE_URL", "https://api.openai.com/v1").rstrip("/")

    def chat(self, *, model: str, messages: List[Dict[str, str]], temperature: float) -> Dict[str, Any]:
        if not self.api_key:
            raise RuntimeError("OPENAI_API_KEY is required for openai provider")

        payload = {
            "model": model,
            "messages": messages,
            "temperature": temperature,
            "stream": False,
        }
        headers = {"Authorization": f"Bearer {self.api_key}"}
        with httpx.Client(timeout=60.0) as client:
            resp = client.post(f"{self.base_url}/chat/completions", json=payload, headers=headers)
            resp.raise_for_status()
            data = resp.json()
        choice = (data.get("choices") or [{}])[0]
        message = choice.get("message") or {}
        usage = data.get("usage") or {}
        return {
            "content": message.get("content", ""),
            "usage": {
                "prompt_tokens": int(usage.get("prompt_tokens", 0)),
                "completion_tokens": int(usage.get("completion_tokens", 0)),
                "total_tokens": int(usage.get("total_tokens", 0)),
            },
        }


def get_provider(name: str | None) -> BaseProvider:
    key = (name or "mock").strip().lower()
    if key == "openai":
        return OpenAIProvider()
    return MockProvider()
