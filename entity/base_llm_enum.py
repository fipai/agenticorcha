from enum import Enum


class BaseLlmEnum(str, Enum):
    """基础大模型枚举"""

    QWEN37_MAX = ('qwen3.7-max', '通义千问3.7-Max', 65536, 65536, True)
    QWEN37_PLUS = ('qwen3.7-plus', '通义千问3.7-Plus', 65536, 65536, True)
    KIMI_K26 = ('kimi-k2.6', 'Kimi K2.6', 32768, 32768, True)
    KIMI_K25 = ('kimi-k2.5', 'Kimi K2.5', 32768, 32768, True)
    GLM_51 = ('glm-5.1', '智谱GLM-5.1', 131072, 131072, True)
    DEEPSEEK_V4_PRO = ('deepseek-v4-pro', '深度求索V4-Pro', 393216, 393216, True)
    DEEPSEEK_V4_FLASH = ('deepseek-v4-flash', '深度求索V4-Flash', 393216, 393216, True)

    def __new__(
            cls,
            value: str,
            cn_name: str,
            max_tokens: int,
            max_completion_tokens: int,
            enable_thinking: bool,
    ):
        obj = str.__new__(cls, value)
        obj._value_ = value
        obj._cn_name = cn_name
        obj._max_tokens = max_tokens
        obj._max_completion_tokens = max_completion_tokens
        obj._enable_thinking = enable_thinking
        return obj

    def get_model_name(self) -> str:
        """获取模型名"""
        return self.value

    def get_model_desc(self) -> str:
        """获取模型描述（中文名称）"""
        return self._cn_name

    def get_max_tokens(self) -> int:
        """获取模型最大输出 Token 数"""
        return self._max_tokens

    def get_max_completion_tokens(self) -> int:
        """获取包含思考过程在内的最大输出 Token 数"""
        return self._max_completion_tokens

    def get_enable_thinking(self) -> bool:
        """获取是否启用思考模式"""
        return self._enable_thinking
