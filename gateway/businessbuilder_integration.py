"""Delegated BusinessBuilder integration operations (FIP contract §9).

BusinessBuilder calls these three endpoints with the end user's own Account
access JWT. Orcha revalidates that JWT, requires the ``businessbuilder``
product scope, and answers with the strict shapes declared in
``08Contract/orcha-businessbuilder.openapi.yaml``.

The structured payloads are produced by the configured chat model (the same
``llm_configs`` row the Console manages); nothing here fabricates a result
when the model is unreachable — that is a 500, and BusinessBuilder turns it
into a visible upstream error instead of fake success.
"""

from __future__ import annotations

import json
import logging
import re
from typing import Any, Optional

import httpx
from fastapi import APIRouter, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from db.database import session_scope
from db.models import LlmConfig
from gateway.usage_recorder import record_token_usage

logger = logging.getLogger(__name__)

router = APIRouter(
    prefix="/api/v1/integrations/businessbuilder",
    tags=["businessbuilder"],
)

# Component ids the BusinessBuilder builder can actually render. A layout that
# names anything else is useless, so the model is restricted to this set.
ALLOWED_COMPONENT_TYPES = (
    "container",
    "row",
    "column",
    "divider",
    "text",
    "heading",
    "image",
    "button",
    "link",
    "input",
    "textarea",
    "select",
    "checkbox",
    "radio",
    "datepicker",
    "timepicker",
    "upload",
    "table",
    "chart",
    "booking_form",
    "service_list",
    "staff_section",
    "product_grid",
    "menu_display",
    "contact_form",
)

_MAX_SUGGESTIONS = 5
_LLM_TIMEOUT_SECONDS = 45.0
_TAG_RE = re.compile(r"<[^>]+>")
_ABS_URL_RE = re.compile(r"^https?://", re.IGNORECASE)
# 图片类属性。模型常填 unsplash / picsum 这类外链图床,国内访问不到,页面会裂图,
# 一律清空交给用户在 BizGen 属性面板自己填(画布渲染空 src 的占位块)。
_IMAGE_PROP_KEYS = frozenset(
    {
        "src",
        "image",
        "imageurl",
        "image_url",
        "avatar",
        "cover",
        "thumbnail",
        "background",
        "bg",
    }
)


class _StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class GridPosition(_StrictModel):
    x: int = Field(ge=0)
    y: int = Field(ge=0)
    w: int = Field(ge=1, le=12)
    h: int = Field(ge=1)


class LayoutComponent(_StrictModel):
    type: str = Field(min_length=1)
    props: dict[str, Any]
    layout: GridPosition


class Layout(_StrictModel):
    components: list[LayoutComponent]


class LayoutRequest(_StrictModel):
    description: str = Field(min_length=1)
    template_id: Optional[str] = Field(default=None, min_length=1)


class LayoutResponse(_StrictModel):
    layout: Layout
    message: str = Field(min_length=1)


class ContentRequest(_StrictModel):
    component_id: str = Field(min_length=1)
    instruction: str = Field(min_length=1)


class ContentResponse(_StrictModel):
    content: str
    component_id: str = Field(min_length=1)


class SuggestionsRequest(_StrictModel):
    context: str = Field(min_length=1)


class SuggestionsResponse(_StrictModel):
    suggestions: list[str]


# ── 请求校验 ────────────────────────────────────────────────────────────


def _businessbuilder_principal(request: Request) -> dict[str, Any]:
    """Require a verified Account JWT carrying the businessbuilder scope."""
    principal = getattr(request.state, "principal", None)
    if not isinstance(principal, dict) or principal.get("auth_mode") != "jwt":
        raise HTTPException(
            status_code=401,
            detail="Account access JWT is required",
        )
    scopes = principal.get("product_scopes")
    if not isinstance(scopes, list) or "businessbuilder" not in scopes:
        raise HTTPException(
            status_code=403,
            detail="No access to BusinessBuilder",
        )
    return principal


async def _json_body(request: Request) -> dict[str, Any]:
    try:
        body = await request.json()
    except Exception as exc:
        raise HTTPException(
            status_code=400, detail="Request body must be JSON"
        ) from exc
    if not isinstance(body, dict):
        raise HTTPException(
            status_code=400, detail="Request body must be a JSON object"
        )
    return body


def _parse_body(body: dict[str, Any], model: type[_StrictModel]) -> Any:
    try:
        return model.model_validate(body)
    except ValidationError as exc:
        first = exc.errors()[0]
        field = ".".join(str(part) for part in first.get("loc", ()))
        message = first.get("msg", "invalid input")
        raise HTTPException(
            status_code=400,
            detail=f"Invalid request: {field} {message}".strip(),
        ) from exc


# ── 模型调用 ────────────────────────────────────────────────────────────


def _llm_config() -> tuple[str, str, str]:
    """Read the chat model the Console manages (default first)."""
    with session_scope() as s:
        row = (
            s.query(LlmConfig)
            .filter(LlmConfig.is_default.is_(True))
            .order_by(LlmConfig.id.asc())
            .first()
        )
        if row is None:
            row = s.query(LlmConfig).order_by(LlmConfig.id.asc()).first()
        if row is None:
            raise HTTPException(status_code=500, detail="No chat model is configured")
        return row.base_url or "", row.model_name or "", row.api_key or ""


def _chat_url(base_url: str) -> str:
    url = base_url.rstrip("/")
    if not url.endswith("/v1"):
        url = f"{url}/v1"
    return f"{url}/chat/completions"


def _strip_fences(text: str) -> str:
    stripped = text.strip()
    if stripped.startswith("```"):
        lines = stripped.splitlines()[1:]
        if lines and lines[-1].strip() == "```":
            lines = lines[:-1]
        stripped = "\n".join(lines).strip()
    return stripped


def _usage_int(value: Any) -> int | None:
    """用量字段转 int —— 拿不到就是 None，不写 0。

    0 会被算成「这次消耗了 0 个 token」，那是在编造结论；
    provider 没报这个字段时，None（未知）才是事实。
    """
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    ivalue = int(value)
    return ivalue if ivalue >= 0 else None


async def _chat_json(
    system_prompt: str,
    user_prompt: str,
    *,
    max_tokens: int = 1200,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Ask the configured chat model for one JSON object.

    返回 ``(解析结果, 用量元信息)``。用量元信息取自 provider 响应的
    ``usage``：``model`` / ``prompt_tokens`` / ``completion_tokens`` /
    ``total_tokens``。拿不到的字段是 **None**（不是 0）。

    以前这里只返回解析结果、把 ``usage`` 整个丢掉 —— 这一跳的 LLM 消耗
    于是完全没被计量，BizGen 侧的 llm_token 是 0。阶段 1 按 credit 计价时
    这段收入会整段算成 0。
    """
    base_url, model, api_key = _llm_config()
    if not (base_url and model and api_key):
        raise HTTPException(status_code=500, detail="Chat model is not configured")

    payload = {
        "model": model,
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_prompt},
        ],
        "temperature": 0.2,
        "response_format": {"type": "json_object"},
        "max_tokens": max_tokens,
    }
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    try:
        async with httpx.AsyncClient(
            timeout=_LLM_TIMEOUT_SECONDS, trust_env=False
        ) as client:
            response = await client.post(
                _chat_url(base_url), json=payload, headers=headers
            )
            response.raise_for_status()
            body = response.json()
    except (httpx.HTTPError, ValueError) as exc:
        logger.warning("businessbuilder integration: model call failed: %s", exc)
        raise HTTPException(status_code=500, detail="Model request failed") from exc

    try:
        content = body["choices"][0]["message"]["content"]
    except (KeyError, IndexError, TypeError) as exc:
        raise HTTPException(
            status_code=500, detail="Model returned an unusable response"
        ) from exc

    usage = body.get("usage") if isinstance(body, dict) else None
    usage = usage if isinstance(usage, dict) else {}
    meta = {
        "model": body.get("model") if isinstance(body, dict) else None,
        "prompt_tokens": _usage_int(usage.get("prompt_tokens")),
        "completion_tokens": _usage_int(usage.get("completion_tokens")),
        "total_tokens": _usage_int(usage.get("total_tokens")),
    }

    try:
        parsed = json.loads(_strip_fences(content))
    except (ValueError, TypeError) as exc:
        logger.warning("businessbuilder integration: model returned non-JSON")
        raise HTTPException(
            status_code=500, detail="Model returned invalid JSON"
        ) from exc
    if not isinstance(parsed, dict):
        raise HTTPException(
            status_code=500, detail="Model returned invalid JSON"
        )
    return parsed, meta


def _record_integration_usage(
    principal: dict[str, Any],
    endpoint: str,
    meta: dict[str, Any],
) -> None:
    """把 BizGen 委托调用产生的 token 消耗记一行 token_usage。

    **llm_token 只在 Orcha 侧记一次** —— BizGen 那边只记 ``api_call``。
    两边都记就等于 credit 翻倍。

    **租户**取已验签 JWT 里的 ``tenant_id`` / ``tenant_uuid``；拿不到就留空，
    不猜 —— 没有依据的键比空键更糟。

    **本地 ``user_id`` 留空**：端到端用户是 Account 的 user，不是 Orcha 本地
    ``users.id``（那列是外键）。写进去会指向一个不存在的本地行。

    **provider 没报用量就不记这一行** —— 这一行唯一的意义是「消耗了多少」，
    拿不到数量时写 0 等于断言「没消耗」。改记一条 WARNING，不装作记到了。
    """
    total = meta.get("total_tokens")
    prompt = meta.get("prompt_tokens")
    completion = meta.get("completion_tokens")
    if total is None:
        if prompt is None and completion is None:
            logger.warning(
                "businessbuilder integration: provider reported no usage, "
                "token usage not recorded endpoint=%s",
                endpoint,
            )
            return
        total = (prompt or 0) + (completion or 0)

    model_name = meta.get("model") or "unknown"
    raw = principal.get("raw") or {}
    record_token_usage(
        conv_id=f"bizgen:{endpoint}",
        user_id=None,
        agent_name="businessbuilder",
        token_total={model_name: total},
        model=model_name,
        prompt_tokens=prompt,
        completion_tokens=completion,
        tenant={
            "tenant_id": principal.get("tenant_id"),
            "tenant_uuid": raw.get("tenant_uuid"),
        },
    )


# ── 布局归一化 ──────────────────────────────────────────────────────────


def _clamp(value: Any, low: int, high: int, fallback: int) -> int:
    try:
        number = int(value)
    except (TypeError, ValueError):
        return fallback
    return max(low, min(high, number))


def _sanitize_props(value: Any) -> Any:
    """Drop external image URLs so the published page never links to a foreign CDN."""
    if isinstance(value, dict):
        cleaned: dict[str, Any] = {}
        for key, item in value.items():
            if (
                key.lower() in _IMAGE_PROP_KEYS
                and isinstance(item, str)
                and _ABS_URL_RE.match(item.strip())
            ):
                cleaned[key] = ""
            else:
                cleaned[key] = _sanitize_props(item)
        return cleaned
    if isinstance(value, list):
        return [_sanitize_props(item) for item in value]
    return value


def _normalize_components(raw: Any) -> list[dict[str, Any]]:
    """Keep only renderable components and put their grid back in range."""
    if not isinstance(raw, list):
        return []
    components: list[dict[str, Any]] = []
    for item in raw:
        if not isinstance(item, dict):
            continue
        component_type = item.get("type")
        if not isinstance(component_type, str) or component_type not in ALLOWED_COMPONENT_TYPES:
            continue
        props = item.get("props")
        if not isinstance(props, dict):
            props = {}
        props = _sanitize_props(props)
        grid = item.get("layout")
        if not isinstance(grid, dict):
            grid = {}
        width = _clamp(grid.get("w"), 1, 12, 12)
        components.append(
            {
                "type": component_type,
                "props": props,
                "layout": {
                    "x": _clamp(grid.get("x"), 0, 12 - width, 0),
                    "y": _clamp(grid.get("y"), 0, 9999, len(components)),
                    "w": width,
                    "h": _clamp(grid.get("h"), 1, 99, 2),
                },
            }
        )
    return components


def _plain_text(value: Any) -> str:
    """Strip markup so the SPA's innerHTML sink never receives model HTML."""
    if not isinstance(value, str):
        return ""
    return _TAG_RE.sub("", value).strip()


# ── 端点 ────────────────────────────────────────────────────────────────


@router.post("/layout")
async def generate_businessbuilder_layout(request: Request) -> dict[str, Any]:
    """根据需求生成组件布局。"""
    principal = _businessbuilder_principal(request)
    req = _parse_body(await _json_body(request), LayoutRequest)

    system_prompt = (
        "你是必捷业务集成平台(BusinessBuilder)的页面搭建助手。"
        "根据用户需求给出页面组件布局,只输出 JSON,格式为 "
        '{"layout":{"components":[{"type":"...","props":{},"layout":{"x":0,"y":0,"w":12,"h":2}}]},"message":"..."}。'
        f"type 只能取:{'/'.join(ALLOWED_COMPONENT_TYPES)}。"
        "网格为 12 列,w 取 1..12,x+w 不超过 12,不同组件的 y 依次递增不要重叠。"
        "message 用一句中文说明这个布局的用途。"
        "props 的字段名必须严格照下面这张表,不要自创同义字段:"
        "text:content;heading:content,level(h1/h2/h3/h4);"
        "image:src,alt;button:text,type(primary/default/text);link:text,href;"
        "input/textarea/select:label,placeholder;datepicker/timepicker/checkbox/radio:label;"
        "table:title,columns(列名数组),rows(二维数组);chart:title,chartType(line/bar/pie/funnel);"
        "booking_form:title,submitText,showDate,showTime,showStaff;"
        "contact_form:title,submitText;"
        "service_list:title,items(数组,每项 name 和 price);"
        "staff_section:title,items(数组,每项 name 和 title);"
        "menu_display:title,categories(分类名数组);product_grid:title;"
        "divider/container/row/column:留空对象。"
        "所有文字用真实可用的中文初始值。"
        "image 的 src 留空字符串,绝对不要写任何外链图片地址(国内访问不到)。"
    )
    user_prompt = req.description
    if req.template_id:
        user_prompt = f"{user_prompt}\n(基于模板 {req.template_id})"

    parsed, meta = await _chat_json(system_prompt, user_prompt, max_tokens=1600)
    _record_integration_usage(principal, "layout", meta)
    layout = parsed.get("layout")
    raw_components = layout.get("components") if isinstance(layout, dict) else None
    components = _normalize_components(raw_components)
    if not components:
        raise HTTPException(
            status_code=500, detail="Model returned no renderable component"
        )

    message = _plain_text(parsed.get("message")) or "已生成页面组件布局"
    response = LayoutResponse(
        layout=Layout(components=[LayoutComponent.model_validate(c) for c in components]),
        message=message,
    )
    return response.model_dump()


@router.post("/content")
async def generate_businessbuilder_content(request: Request) -> dict[str, Any]:
    """为单个组件生成内容。"""
    principal = _businessbuilder_principal(request)
    req = _parse_body(await _json_body(request), ContentRequest)

    system_prompt = (
        "你是必捷业务集成平台(BusinessBuilder)的组件内容助手。"
        "根据指令生成组件内容,只输出 JSON,格式为 "
        '{"content":"...","component_id":"..."}。'
        "content 是可直接展示的中文文本,不要输出 Markdown 代码块或 HTML 标签。"
        "component_id 原样回填用户给出的值。"
    )
    user_prompt = f"组件 ID: {req.component_id}\n生成要求: {req.instruction}"

    parsed, meta = await _chat_json(system_prompt, user_prompt, max_tokens=1200)
    _record_integration_usage(principal, "content", meta)
    content = _plain_text(parsed.get("content"))
    if not content:
        raise HTTPException(
            status_code=500, detail="Model returned empty content"
        )

    response = ContentResponse(content=content, component_id=req.component_id)
    return response.model_dump()


@router.post("/suggestions")
async def suggest_businessbuilder_improvements(request: Request) -> dict[str, Any]:
    """针对页面上下文给出改进建议。"""
    principal = _businessbuilder_principal(request)
    req = _parse_body(await _json_body(request), SuggestionsRequest)

    system_prompt = (
        "你是必捷业务集成平台(BusinessBuilder)的页面评审助手。"
        "根据页面上下文给出可执行的改进建议,只输出 JSON,格式为 "
        '{"suggestions":["...","..."]}。'
        "每条建议是一句中文,不要 Markdown、不要 HTML 标签,最多 5 条。"
    )
    parsed, meta = await _chat_json(system_prompt, req.context, max_tokens=800)
    _record_integration_usage(principal, "suggestions", meta)
    raw = parsed.get("suggestions")
    if not isinstance(raw, list):
        raise HTTPException(
            status_code=500, detail="Model returned invalid suggestions"
        )

    suggestions: list[str] = []
    for item in raw:
        text = _plain_text(item)
        if text:
            suggestions.append(text)
        if len(suggestions) >= _MAX_SUGGESTIONS:
            break
    if not suggestions:
        raise HTTPException(
            status_code=500, detail="Model returned no suggestion"
        )

    response = SuggestionsResponse(suggestions=suggestions)
    return response.model_dump()
