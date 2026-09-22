import os
import sys
from enum import Enum
from typing import Any
from jinja2 import Environment, FileSystemLoader
from dotenv import load_dotenv
from langchain_openai import ChatOpenAI

from config.llm_request_context import LlmRequestContext, get_llm_request_context
from entity.base_llm_enum import BaseLlmEnum

# 根据命令行参数选择配置文件
# python main.py -> 默认加载 .env.dev (开发环境)
# python main.py dev -> 加载 .env.dev (开发环境)
# python main.py prod -> 加载 .env (生产环境)
env_mode = 'dev'  # 默认开发环境
if len(sys.argv) > 1:
    arg = sys.argv[1].lower()
    if arg == 'dev':
        env_mode = 'dev'
    elif arg == 'prod':
        env_mode = 'prod'

# 加载对应的配置文件
env_file = '.env.dev' if env_mode == 'dev' else '.env'
load_dotenv(env_file)

# 日志级别
LOG_LEVEL = os.getenv('LOG_LEVEL', 'INFO').upper()

# 打印 env_mode（避免循环导入，使用 print 代替 logger）
print(f"[config/env_config] 初始化完成，env_mode={env_mode}")


# PostgreSQL
PG_CHECKPOINT_URI = os.getenv('PG_CHECKPOINT_URI')

# IM
IM_MANAGE_HOST = os.getenv('IM_MANAGE_HOST')
IM_SECRET_KEY = os.getenv('IM_SECRET_KEY')

# 各数字人的IM_APP_ID
ZBT_IM_APP_ID = os.getenv('ZBT_IM_APP_ID')  # 猪病通

# AI中台
AI_CORE_URL = os.getenv('AI_CORE_URL')
AI_CORE_MODEL_NAME = (
    os.getenv('AI_CORE_MODEL_NAME', BaseLlmEnum.DEEPSEEK_V4_FLASH.get_model_name()).strip()
    or BaseLlmEnum.DEEPSEEK_V4_FLASH.get_model_name()
)
LLM_ACCESS_MODE = os.getenv('LLM_ACCESS_MODE', 'direct').strip().lower()

# MongoDB
MONGODB_HOST=os.getenv('MONGODB_HOST')
MONGODB_PORT=int(os.getenv('MONGODB_PORT') or 0)
MONGODB_DATABASE=os.getenv('MONGODB_DATABASE')
MONGODB_USERNAME=os.getenv('MONGODB_USERNAME')
MONGODB_PASSWORD=os.getenv('MONGODB_PASSWORD')
MONGODB_AUTH_SOURCE=os.getenv('MONGODB_AUTH_SOURCE')
MONGODB_CONNECT_TIMEOUT=os.getenv('MONGODB_CONNECT_TIMEOUT')
MONGODB_SERVER_SELECTION_TIMEOUT=os.getenv('MONGODB_SERVER_SELECTION_TIMEOUT')


# DataHub 服务地址
DATAHUB_URL = os.getenv('DATAHUB_URL')


# 知识库
ZSK_HOST=os.getenv('ZSK_HOST')
ZSK_API_KEY=os.getenv('ZSK_API_KEY')

# 联网搜索
ONLINE_SEARCH_URL=os.getenv('ONLINE_SEARCH_URL')

# 农信搜索
NX_SEARCH_URL=os.getenv('NX_SEARCH_URL')

# langgraph
MAX_RETRY_NUM=int(os.getenv('MAX_RETRY_NUM') or 3)

# nfs api-key
FILE_MCP_API_KEY=os.getenv('FILE_MCP_API_KEY')

#################################################################################
_PROMPT_TEMPLATES_DIR = os.path.join(os.path.dirname(os.path.dirname(__file__)), 'prompt_templates')
jinja_env = Environment(loader=FileSystemLoader(_PROMPT_TEMPLATES_DIR), enable_async=True)
#################################################################################

class LLMType(str, Enum):
    BASE        = 'BASE'
    CODE        = 'CODE'
    THINKING    = 'THINKING'
    MULTIMODAL  = 'MULTIMODAL'


class LlmFactory:

    llm_base_map: dict[str, Any] = {}

    @classmethod
    def create_llm(
            cls,
            llm_type: LLMType = LLMType.THINKING,
            stream_output: bool = True,
            for_deep_agent: bool = False,
    ) -> ChatOpenAI | str:
        """
        创建 LLM 实例。

        stream_output=False（默认）时打上 LangGraph 的 nostream 标签，
        中间节点的 LLM 结果不会进入 stream_mode="messages" 流。
        注意：nostream 对 astream_events / on_chat_model_stream 无效，
        但标签会随事件透传，因此 main.py 用它区分是否面向用户输出：
        - 默认 stream_output=False → 带 nostream → 视为中间过程小任务，不输出给用户；
        - 面向用户最终回复的调用传 stream_output=True → 不带 nostream → 输出给用户。
        """
        request_context = get_llm_request_context()
        if is_gateway_mode() and request_context is not None:
            return cls._create_gateway_llm(request_context, stream_output, for_deep_agent)

        return cls._create_direct_llm(llm_type, stream_output, for_deep_agent)

    @classmethod
    def _create_direct_llm(
            cls,
            llm_type: LLMType,
            stream_output: bool,
            for_deep_agent: bool,
    ) -> ChatOpenAI | str:
        """保留原有厂商直连实现。"""
        llm_type_value = llm_type.value
        model_name = os.getenv(f'{llm_type_value}_MODEL_NAME')
        unique_model_name = f'{model_name}_{stream_output}'

        if unique_model_name in cls.llm_base_map:
            return cls.llm_base_map[unique_model_name]

        base_url = os.getenv(f'{llm_type_value}_MODEL_BASE_URL')
        api_key = os.getenv(f'{llm_type_value}_MODEL_API_KEY', os.getenv('API_KEY'))
        temperature = 0 if llm_type == LLMType.CODE else 0.7

        logger.info(f'加载{model_name}模型, url:{base_url}')

        if for_deep_agent:
            os.environ["OPENAI_BASE_URL"] = base_url
            os.environ["OPENAI_API_KEY"] = api_key
            return f"openai:{model_name}"

        llm = ChatOpenAI(
            model=model_name,
            base_url=base_url,
            api_key=api_key,
            temperature=temperature
        )
        if not stream_output:
            llm = llm.with_config({"tags": ["nostream"]})

        cls.llm_base_map[unique_model_name] = llm
        return llm

    @classmethod
    def _create_gateway_llm(
            cls,
            request_context: LlmRequestContext,
            stream_output: bool,
            for_deep_agent: bool,
    ) -> ChatOpenAI | str:
        """为当前 /channel 请求创建并缓存 AI 中台 ChatOpenAI 实例。"""
        if for_deep_agent:
            raise ValueError("AI中台模式暂不支持 for_deep_agent")

        cache_key = f'{AI_CORE_MODEL_NAME}_{stream_output}'
        if cache_key in request_context.llm_cache:
            return request_context.llm_cache[cache_key]

        base_url = normalize_ai_core_url(AI_CORE_URL)
        model_config = BaseLlmEnum.DEEPSEEK_V4_FLASH
        logger.info(f'通过AI中台加载{AI_CORE_MODEL_NAME}模型, url:{base_url}')

        llm = ChatOpenAI(
            model=AI_CORE_MODEL_NAME,
            base_url=base_url,
            api_key=request_context.bearer_token,
            temperature=0.7,
            max_completion_tokens=model_config.get_max_completion_tokens(),
            stream_usage=True,
            default_headers={
                "X-Session-Id": request_context.session_id,
                "X-Trace-Id": request_context.trace_id,
                "X-System-Id": request_context.system_id,
                "X-Request-Type": request_context.request_type,
            },
            extra_body={
                "enable_thinking": model_config.get_enable_thinking(),
            },
        )
        if not stream_output:
            llm = llm.with_config({"tags": ["nostream"]})

        request_context.llm_cache[cache_key] = llm
        return llm


def is_gateway_mode() -> bool:
    return LLM_ACCESS_MODE == 'gateway'


def normalize_ai_core_url(base_url: str | None) -> str:
    if not base_url or not base_url.strip():
        raise ValueError("AI_CORE_URL未配置")

    normalized = base_url.strip().rstrip('/')
    completion_path = '/chat/completions'
    if normalized.endswith(completion_path):
        normalized = normalized[:-len(completion_path)].rstrip('/')
    if not normalized.endswith('/v2'):
        normalized = f'{normalized}/v2'
    return normalized