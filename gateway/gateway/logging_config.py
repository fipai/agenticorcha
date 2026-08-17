from __future__ import annotations
"""
Logging Configuration - 结构化日志
"""
import logging
import sys
from typing import Any


class StructuredLogger:
    """
    结构化日志封装

    用法：
        logger = get_logger(__name__)
        logger.info("Request processed", extra={"request_id": "123", "channel": "direct_llm"})
    """

    def __init__(self, name: str):
        self.logger = logging.getLogger(name)

    def _format_extra(self, extra: dict[str, Any]) -> str:
        """将 extra 格式化为字符串"""
        if not extra:
            return ""
        parts = [f"{k}={v}" for k, v in extra.items()]
        return " | " + " | ".join(parts)

    def debug(self, msg: str, *args, extra: dict[str, Any] | None = None, **kwargs):
        self.logger.debug(msg + self._format_extra(extra or {}), *args, **kwargs)

    def info(self, msg: str, *args, extra: dict[str, Any] | None = None, **kwargs):
        self.logger.info(msg + self._format_extra(extra or {}), *args, **kwargs)

    def warning(self, msg: str, *args, extra: dict[str, Any] | None = None, **kwargs):
        self.logger.warning(msg + self._format_extra(extra or {}), *args, **kwargs)

    def error(self, msg: str, *args, extra: dict[str, Any] | None = None, **kwargs):
        self.logger.error(msg + self._format_extra(extra or {}), *args, **kwargs)

    def exception(self, msg: str, *args, extra: dict[str, Any] | None = None, **kwargs):
        self.logger.exception(msg + self._format_extra(extra or {}), *args, **kwargs)


def setup_logging(level: str = "INFO"):
    """配置全局日志格式"""
    handler = logging.StreamHandler(sys.stdout)
    handler.setLevel(getattr(logging, level.upper()))

    formatter = logging.Formatter(
        fmt="%(asctime)s | %(levelname)-8s | %(name)s | %(message)s",
        datefmt="%Y-%m-%d %H:%M:%S",
    )
    handler.setFormatter(formatter)

    root_logger = logging.getLogger()
    root_logger.setLevel(getattr(logging, level.upper()))
    root_logger.handlers = [handler]

    # 减少第三方库日志噪音
    logging.getLogger("httpx").setLevel(logging.WARNING)
    logging.getLogger("httpcore").setLevel(logging.WARNING)


def get_logger(name: str) -> StructuredLogger:
    """获取结构化日志实例"""
    return StructuredLogger(name)
