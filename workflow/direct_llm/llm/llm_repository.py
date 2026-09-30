from typing import Optional, Dict

from sqlalchemy.ext.asyncio import AsyncEngine, AsyncSession
from sqlmodel import select

from ..models import LlmConfig


class LlmRepository:
    """LLM 配置仓储 — 数据源为 gateway 共享的 SQLite (data/dev.db.llm_configs)。

    与 gateway 的 ``/api/v1/models`` 写入同一张表；
    Console Models 页面创建/更新模型后，direct_llm 立即可见（重启或缓存失效后）。

    支持按 model_id (str) 或 id (int) 查询配置。
    """

    def __init__(self, engine: AsyncEngine):
        self.engine = engine
        # 键为 model_id 的缓存字典
        self.cache: Dict[str, LlmConfig] = {}

    async def get_config(self, key: str | int) -> Optional[LlmConfig]:
        """按 model_id 或 id 获取 LLM 配置。

        首次调用时从 llm_configs 表全量加载到内存缓存。
        """
        cache = await self._load_if_empty()
        if isinstance(key, str):
            return cache.get(key)
        else:
            for conf in cache.values():
                if conf.id == key:
                    return conf
            return None

    async def reload(self) -> None:
        """强制清空缓存（Console 改了配置后调用，下次 get_config 会重新加载）。"""
        self.cache.clear()

    async def get_default(self) -> Optional[LlmConfig]:
        """获取 is_default=1 的 LLM 配置（深度思考等"未指定 model"路径用）。"""
        for conf in (await self._load_if_empty()).values():
            if conf.is_default:
                return conf
        return None

    async def _load_if_empty(self) -> Dict[str, "LlmConfig"]:
        if len(self.cache) == 0:
            async with AsyncSession(self.engine) as session:
                result = await session.execute(select(LlmConfig))
                for row in result:
                    conf = row[0]
                    self.cache[conf.model_id] = conf
        return self.cache