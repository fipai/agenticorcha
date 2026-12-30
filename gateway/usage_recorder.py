"""token_usage 落库的唯一入口。

两处调用：

- ``unified_main.chat()`` —— Console 聊天流走 direct_llm，SSE 帧里只带
  **总量**（``{模型名: token 数}``），prompt/completion 拆分拿不到。
- ``businessbuilder_integration`` —— BizGen 委托的三个生成端点自己 httpx 调
  provider，响应里带完整 ``usage``（prompt/completion/total）。

**llm_token 只在 Orcha 侧记一次。** BizGen 那边只记 ``api_call`` ——
两边都记就等于 credit 翻倍（计划验证条目 6）。

**只依赖 db.*，不 import 任何 gateway 模块** —— ``unified_main`` 在 import
时挂载 ``businessbuilder_integration`` 的路由，共享层反向 import 会成环。
"""

from __future__ import annotations

import json
import logging
from datetime import datetime, timezone
from typing import Any

from db.database import session_scope
from db.models import TokenUsage

logger = logging.getLogger(__name__)


# 模型名 → vendor。direct_llm 只报模型名，Console 的 byVendor 聚合按 provider 分组，
# 这里按前缀映射；认不出来的就用前缀本身，不编造。
_VENDOR_BY_MODEL_PREFIX = {
    "deepseek": "deepseek",
    "qwen": "qwen",
    "tongyi": "qwen",
    "gpt": "openai",
    "chatgpt": "openai",
    "o1": "openai",
    "o3": "openai",
    "claude": "anthropic",
    "glm": "zhipu",
    "chatglm": "zhipu",
    "doubao": "doubao",
    "ark": "doubao",
    "moonshot": "moonshot",
    "kimi": "moonshot",
}


def vendor_of(model_name: str) -> str:
    head = (model_name or "").split("-")[0].lower()
    return _VENDOR_BY_MODEL_PREFIX.get(head, head or "unknown")


def record_token_usage(
    conv_id: str | None,
    user_id: int | None,
    agent_name: str | None,
    token_total: dict[str, int] | None = None,
    *,
    model: str | None = None,
    provider: str | None = None,
    prompt_tokens: int | None = None,
    completion_tokens: int | None = None,
    cache_hit_tokens: int | None = None,
    cache_miss_tokens: int | None = None,
    tenant: dict[str, Any] | None = None,
    is_mock: bool = False,
    at: datetime | None = None,
) -> int | None:
    """把一次 LLM 调用的 token 用量写进 token_usage 表。

    **数量**取 ``token_total`` 各模型之和；``token_total`` 为空且不是 mock 时
    直接返回 —— 没有数量就没有「消耗」这一事实，不写 0。

    **拆分列**（prompt/completion/cache_*）拿不到就留 NULL，不写 0 ——
    0 会被渲染成「没消耗 prompt token」这种不存在的结论。

    **租户**：``tenant_id`` 是 Account 租户整数的字符串形式，``tenant_uuid``
    是跨产品统一租户键（已验签 JWT 的 claim）。两个都写：有的场景只有本地 id
    由采集侧换算，有的场景直填 uuid。**拿不到就留 NULL，不猜** ——
    没有依据的键比空键更糟，猜出来的键会把两家公司的消耗混到一起。

    **mock**：``is_mock=1`` 的行照收照留痕，阶段 1 算 credit 时不进账。
    mock 帧报的是字符数不是 token，所以 ``total_tokens`` 记 0 —— mock 路径
    确实没调 provider，0 是**真实值**不是「拿不到」。字符数不算消耗，不落库。

    **per_model**：一行 = 一次调用，一次调用调多个模型时 ``model`` 列只记
    token 最多的那个（总量对、模型归属会失真）。完整分布存在这一列，
    阶段 1 按 model 精确计价时用。

    **provider**：调用方自己知道 vendor 时传进来（agent gateway 从模型配置里读得到）；
    不知道就留 None，按模型名前缀推 —— 认不出来的用前缀本身，不编造。

    **计量失败不让业务失败** —— 落库异常只记 WARNING。

    返回落库行的 id；没有可记的用量（total<=0 且不是 mock）或落库失败时返回 None。
    """
    # 整段计算都在 try 内 —— 文档承诺的是「计量失败不让业务失败」，
    # 只把落库包起来不算数：tenant 传进来的不是 dict、或 token_total 里
    # 混进 NaN，异常都发生在落库之前，会一路抛回业务请求。
    try:
        totals = {
            str(k): int(v)
            for k, v in (token_total or {}).items()
            if isinstance(v, (int, float)) and not isinstance(v, bool) and int(v) > 0
        }
        total = sum(totals.values())
        if total <= 0 and not is_mock:
            return None

        # 形状不对的 tenant 按「没有租户」处理 —— 这一行照样落（消耗是真的），
        # 只是租户键留空。直接 `.get` 会抛 AttributeError，那一行就整段丢了。
        tenant = tenant if isinstance(tenant, dict) else {}
        tenant_id = tenant.get("tenant_id")
        tenant_uuid = tenant.get("tenant_uuid")
        model_name = max(totals, key=lambda k: totals[k]) if totals else (model or "mock")
        vendor = "mock" if is_mock else (provider or vendor_of(model_name))

        with session_scope() as s:
            row = TokenUsage(
                conversation_id=conv_id,
                user_id=user_id,
                tenant_id=(str(tenant_id) if tenant_id is not None else None),
                tenant_uuid=(str(tenant_uuid) if tenant_uuid is not None else None),
                agent_name=agent_name or None,
                provider=vendor[:32],
                model=model_name[:64],
                prompt_tokens=prompt_tokens,
                completion_tokens=completion_tokens,
                total_tokens=total,
                cache_hit_tokens=cache_hit_tokens,
                cache_miss_tokens=cache_miss_tokens,
                is_mock=1 if is_mock else 0,
                per_model=(
                    json.dumps(totals, ensure_ascii=False) if len(totals) > 1 else None
                ),
                at=at or datetime.now(timezone.utc),
            )
            s.add(row)
            s.flush()
            row_id = row.id
        logger.info(
            "token_usage recorded conv=%s model=%s total=%d mock=%s tenant=%s",
            conv_id,
            model_name,
            total,
            is_mock,
            tenant_uuid or tenant_id,
        )
        return row_id
    except Exception as e:  # 计量失败不该让业务失败
        logger.warning("token_usage 落库失败 conv=%s: %s", conv_id, e)
        return None
