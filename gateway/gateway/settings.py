from __future__ import annotations
"""Gateway Settings - 使用 pydantic-settings 管理配置"""
from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    # App
    app_name: str = "FIPAI Gateway"
    debug: bool = True

    # OpenAI / MiniMax
    openai_api_key: str = ""
    openai_base_url: str = "https://api.openai.com/v1"
    openai_default_model: str = "gpt-4o-mini"
    openai_default_temperature: float = 0.7

    # Anthropic
    anthropic_api_key: str = ""
    anthropic_default_model: str = "claude-3-5-haiku-20241107"

    # Runtime split rollout
    runtime_base_url: str = "http://localhost:8011"
    control_base_url: str = "http://localhost:8010"
    agentbuilder_base_url: str = "http://localhost:8030"
    control_api_token: str = "dev-control-token"
    infra_base_url: str = "http://localhost:8020"
    infra_auth_verify_path: str = "/internal/auth/verify"
    infra_auth_enabled: bool = False
    infra_internal_token: str = "dev-internal-token"
    orcha_proxy_base_url: str = "http://localhost:8000"
    datacognis_proxy_base_url: str = "http://localhost:8081"
    decisionops_proxy_base_url: str = "http://localhost:8080"

    # External Adapter URLs (configurable for different environments)
    dataplatform_base_url: str = "http://localhost:8090"
    opsbrain_base_url: str = "http://localhost:8070"
    crm_base_url: str = "http://localhost:8060"

    # Adapter authentication (API keys / tokens)
    dataplatform_api_key: str = ""
    opsbrain_api_key: str = ""
    crm_api_key: str = ""

    # Adapter timeout and retry defaults
    adapter_default_timeout: float = 30.0
    adapter_default_max_retries: int = 2

    # 飞书日历
    lark_app_id: str = ""
    lark_app_secret: str = ""

    # 企业微信日历
    wecom_corp_id: str = ""
    wecom_corp_secret: str = ""
    wecom_agent_id: str = ""

    # 钉钉日历
    dingtalk_app_key: str = ""
    dingtalk_app_secret: str = ""

    # SerpAPI 搜索 (支持 Google/Bing/Baidu 等)
    serpapi_api_key: str = ""

    # Unsplash 图片搜索 (免费 50次/小时)
    unsplash_access_key: str = ""
    unsplash_app_id: str = ""
    unsplash_secret_key: str = ""

    # Channel routing
    channel1_max_length: int = 50  # 简单问答最大字符数

    # Server
    host: str = "0.0.0.0"
    port: int = 8000

    # CORS - 逗号分隔的域名列表，生产环境应配置
    cors_origins: str = ""  # 例如: "https://example.com,https://app.example.com"

    # Account API (用于 JWT 验证)
    account_api_url: str = "https://account.fipai.cn"
    jwt_auth_middleware_enabled: bool = False

    @model_validator(mode="after")
    def validate_production_secrets(self) -> "Settings":
        if not self.debug and self.control_api_token == "dev-control-token":
            raise ValueError("CONTROL_API_TOKEN must be explicitly set when debug=false")
        if not self.debug and self.infra_internal_token == "dev-internal-token":
            raise ValueError("INFRA_INTERNAL_TOKEN must be explicitly set when debug=false")
        return self


settings = Settings()
