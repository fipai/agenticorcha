from __future__ import annotations

from typing import Optional, Dict, Any
from gateway.settings import settings


class ConfigClient:
    """Gateway local config center."""

    def __init__(self, runtime_base_url: str = "http://localhost:8011"):
        self.runtime_base_url = runtime_base_url.rstrip("/")
        self._config: Dict[str, Dict[str, Any]] = {
            "gateway": self._get_default_gateway_config(),
            "channel": {
                "channel_weights": {"direct_llm": 30, "single_agent": 40, "multi_agent": 30},
                "enabled_channels": ["direct_llm", "single_agent", "multi_agent"],
                "routing_rules": {},
            },
            "runtime_modules": {},
        }

    def clear_cache(self):
        """Kept for backward compatibility."""
        return None

    def get_config(self, category: str, key: str, use_cache: bool = True) -> Optional[Any]:
        del use_cache
        cat = self._config.get(category)
        if not isinstance(cat, dict):
            return None
        return cat.get(key)

    def set_config(self, category: str, key: str, value: Any) -> None:
        if category not in self._config:
            self._config[category] = {}
        self._config[category][key] = value

    def get_gateway_config(self) -> Dict[str, Any]:
        cfg = self._config.get("gateway")
        if not isinstance(cfg, dict):
            cfg = self._get_default_gateway_config()
            self._config["gateway"] = cfg
        return dict(cfg)

    def update_gateway_config(self, patch: Dict[str, Any]) -> Dict[str, Any]:
        cfg = self.get_gateway_config()
        cfg.update(patch or {})
        self._config["gateway"] = cfg
        return dict(cfg)

    def _get_default_gateway_config(self) -> Dict[str, Any]:
        return {
            "channel1_max_length": settings.channel1_max_length,
            "openai_api_key": "",
            "openai_base_url": settings.openai_base_url,
            "openai_default_model": settings.openai_default_model,
            "openai_default_temperature": settings.openai_default_temperature,
            "runtime_base_url": settings.runtime_base_url,
            "control_base_url": settings.control_base_url,
            "runtime_http_fallback_enabled": False,
        }

    def get_channel_config(self) -> Dict[str, Any]:
        cfg = self._config.get("channel")
        if not isinstance(cfg, dict):
            cfg = {
                "channel_weights": {"direct_llm": 30, "single_agent": 40, "multi_agent": 30},
                "enabled_channels": ["direct_llm", "single_agent", "multi_agent"],
                "routing_rules": {},
            }
            self._config["channel"] = cfg
        return dict(cfg)

    def update_channel_config(self, patch: Dict[str, Any]) -> Dict[str, Any]:
        cfg = self.get_channel_config()
        cfg.update(patch or {})
        self._config["channel"] = cfg
        return dict(cfg)

    def get_channel1_max_length(self) -> int:
        """获取简单消息阈值"""
        value = self.get_config("gateway", "channel1_max_length")
        return value if isinstance(value, int) else 50

    def get_openai_config(self) -> Dict[str, Any]:
        """获取 OpenAI 配置"""
        api_key = self.get_config("gateway", "openai_api_key")
        base_url = self.get_config("gateway", "openai_base_url")
        default_model = self.get_config("gateway", "openai_default_model")
        default_temperature = self.get_config("gateway", "openai_default_temperature")

        temp = default_temperature if isinstance(default_temperature, (int, float)) else 0.7
        return {
            "api_key": api_key if isinstance(api_key, str) else "",
            "base_url": base_url if isinstance(base_url, str) else "https://api.openai.com/v1",
            "default_model": default_model if isinstance(default_model, str) else "gpt-4o-mini",
            "default_temperature": float(temp),
        }


# 全局实例
_config_client: Optional[ConfigClient] = None


def get_config_client() -> ConfigClient:
    """获取全局 ConfigClient 实例"""
    global _config_client
    if _config_client is None:
        _config_client = ConfigClient(settings.runtime_base_url)
    return _config_client


def reload_config_client():
    """重新加载 ConfigClient（清除缓存）"""
    global _config_client
    if _config_client is not None:
        _config_client.clear_cache()
