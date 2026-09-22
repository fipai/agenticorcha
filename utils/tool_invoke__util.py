from json import dumps, loads
from typing import Any, Dict, List, Mapping, Optional, Tuple

from config import get_logger
from entity.chat_request import ChatRequest
from entity.tool import Tool
from nlp import RapidfuzzNlp
from urllib.parse import quote
from utils.col_util import ColUtil
from utils.http_util import HttpClient, http_client
from utils.string_util import _is_arg_empty, convert_obj_to_str, get_uuid, substr

# ── 模块级实例 ────────────────────────────────────────────────────────
logger = get_logger(__name__)
nlp = RapidfuzzNlp()

# 异步 HTTP 客户端（延迟初始化，与同步的 http_client 分开）
_async_http_client: Optional[HttpClient] = None


def _get_async_http_client() -> HttpClient:
    """获取异步 HTTP 客户端，首次调用时延迟创建（确保 event loop 已运行）。"""
    global _async_http_client
    if _async_http_client is None:
        _async_http_client = HttpClient(timeout=60, logger=logger)
    return _async_http_client

# ── 常量 ──────────────────────────────────────────────────────────────
MAX_TOOL_ROWS = 50

# ToolExtractor 字段别名
CODE_ALIAS = ['code', 'Code', 'status']
DATA_ALIAS = ['data', 'Data']
MSG_ALIAS = ['msg', 'error', 'errMsg']
OK_ALIAS = (0, '0', 1)

# LLM 已提取非空值时，不允许用 tool 默认值覆盖的参数名
_NO_OVERRIDE_DEFAULT_ARGS = frozenset({
    'begindate', 'enddate', 'period', 'DateStart', 'DateEnd',
    'begin_date', 'end_date', 'date',
    'rs_user_id', 'rs_enterprise_id', 'rs_group_id', 'rs_child_enterprise_id',
    'rs_menu_id', 'rs_permissions',
    'rs-user-id', 'rs-enterprise-id', 'rs-group-id', 'rs-child-enterprise-id',
    'rs-menu-id', 'rs-permissions',
})

class ToolExtractor:
    """工具调用返回结果的 JSON 提取器。

    从工具返回的 JSON 字符串中提取标准字段（code/data/msg），
    支持多种字段别名（如 code/Code/status、msg/error/errMsg）。
    """

    def __init__(self, content: str):
        self.jo = loads(content)

    def is_ok(self) -> bool:
        code = self._get_prop(CODE_ALIAS)
        return code is not None and code in OK_ALIAS

    def get_msg(self) -> str:
        msg = self._get_prop(MSG_ALIAS)
        return msg if msg is not None else ''

    def get_data(self) -> Any:
        return self._get_prop(DATA_ALIAS)

    def _get_prop(self, alias: List[str]) -> Any:
        for name in alias:
            prop = self.jo.get(name)
            if prop is not None:
                return prop
        return None

async def invoke_tool(
        call_id: str,
        tool: Tool,
        args: Mapping[str, Any],
        content: str = '',
        conversation_id: str = '',
        request: ChatRequest = None
) -> Tuple[str, str]:
    """执行单个工具调用。

    流程:
      1. 填入参数的默认值（跳过 LLM 已提取的非空值）
      2. 处理 arg_mapping（枚举值 → 真实值；模糊匹配）
      3. 替换 URL 路径参数
      4. 构建 query / body / header
      5. 发送 HTTP 请求

    Returns:
        (call_id, 工具返回的原始字符串)
    """
    try:
        tool_code = get_uuid()

        # ── 普通 HTTP 工具调用 ────────────────────────────────────────────
        logger.info(
            f'conv_id={conversation_id}, tool={convert_obj_to_str(tool)}, args={convert_obj_to_str(args)}'
        )

        merged_args = dict(args)

        # Step a: 填入参数的默认值（LLM 已提取非空值时跳过）
        for arg in tool.args:
            v0 = merged_args.get(arg.name)
            if arg.default is None or arg.default == '' or arg.default in ('0', '1'):
                continue
            # 日期参数 + 白名单参数保护：LLM 已提取非空值时不覆盖
            if not _is_arg_empty(v0) and (
                'date' in arg.name.lower() or arg.name in _NO_OVERRIDE_DEFAULT_ARGS
            ):
                continue
            merged_args[arg.name] = arg.default

        # Step b: 处理 arg_mapping 映射和异步工具额外参数
        params = {}
        logger.info(
            f'conv_id={conversation_id}, tool={convert_obj_to_str(tool)}, args={convert_obj_to_str(merged_args)}, '
            f'run_path=direct_llm->_run->_branch_forced_tools->model.invoke_tool, 执行工具调用的默认值替换与填充-step1'
        )

        for arg in tool.args:
            if arg.arg_mapping is not None and len(arg.arg_mapping) > 0:
                v = merged_args.get(arg.name)
                if v is not None and isinstance(v, str):
                    # 构建键到值的映射表（支持逗号分隔的多个别名）
                    dic = {}
                    for k, va in arg.arg_mapping.items():
                        for a in k.split(','):
                            dic[a.upper()] = va
                    value = dic.get(v.upper())
                    if value is not None:
                        params[arg.name] = value
                    else:
                        # 映射失败时用模糊匹配挽救
                        k = nlp.similarity(v.upper(), list(dic.keys()))
                        params[arg.name] = dic.get(k) if k is not None else v
                else:
                    params[arg.name] = v
            else:
                params[arg.name] = merged_args.get(arg.name)
                # 异步工具需注入回调和反馈信息
                if tool.is_async:
                    params['feedback_id'] = request.feedback_id
                    params['callback_api'] = request.callback_api
                    params['reply_id'] = request.env.reply_id
                    params['code'] = tool_code

        logger.info(
            f'conv_id={conversation_id}, tool={convert_obj_to_str(tool)}, args={convert_obj_to_str(params)}, '
            f'run_path=direct_llm->_run->_branch_forced_tools->model.invoke_tool, 执行工具调用的相似信息处理-step2'
        )

        # Step c: 替换 URL 中的路径参数 {name}
        logger.info(
            f'conv_id={conversation_id}, tool={convert_obj_to_str(tool)}, '
            f'merged_args={convert_obj_to_str(merged_args)}, args={convert_obj_to_str(params)}, url={tool.url}, '
            f'run_path=direct_llm->_run->_branch_forced_tools->model.invoke_tool, 执行工具调用的原始tool链接-step3'
        )

        url = tool.url
        for arg in ColUtil.where(tool.args, lambda x: x.location == 'path'):
            url = url.replace('{' + arg.name + '}', merged_args.get(arg.name))

        logger.info(
            f'conv_id={conversation_id}, tool={convert_obj_to_str(tool)}, '
            f'merged_args={convert_obj_to_str(merged_args)}, args={convert_obj_to_str(params)}, url={url}'
        )

        # Step d: 构建 query string / request body / headers
        query = {it.name: merged_args.get(it.name) for it in ColUtil.where(tool.args, lambda x: x.location == 'query')}
        request_body = _build_body(tool, params)
        header = _build_header(tool, params, request)

        # 数据集服务（ed.nxin.com）要求 url 中不带 query 参数
        if 'ed.nxin.com' in url or 'ed.t.nxin.com' in url:
            url = url.split('?')[0]
            query = {}

        # Step e: 发送请求
        res = await _get_async_http_client().request(
            tool.method, url,
            query if len(query) > 0 else None,
            request_body, header, tool.timeout,
            lambda x: x.text(),
        )
        logger.info(
            f'调用工具信息[id:{call_id},tool:{tool.name},'
            f'raw_args:{convert_obj_to_str(args)},'
            f'args:{convert_obj_to_str(params)}]'
        )
        logger.info(f'调用工具结果[{substr(res, 0, 100)}]')
        return call_id, res
    except Exception as exc:
        logger.error(f'工具调用异常[tool={tool.name if tool else "unknown"}]: {exc}')
        return call_id, None

def _parse_tool_data(
    content: str,
    tool: Tool,
    *,
    with_output_hint: bool = False,
) -> str:
    """解析工具 JSON 响应：校验 code、截断 data、字段中文化。"""
    if not content:
        return '未获取到相关数据'
    executor = ToolExtractor(content)
    if not executor.is_ok():
        return executor.get_msg()
    rows = _normalize_tool_data(
        executor.get_data(),
        _get_tool_field_map(tool),
        tool.name if tool else None,
    )
    return rows

def _normalize_tool_data(
    res_data: Any,
    field_map: Dict[str, str],
    tool_name: Optional[str] = None,
) -> List[Any]:
    """将 tool data 转为行列表；list 超过 MAX_TOOL_ROWS 时截断。"""
    if isinstance(res_data, dict):
        return [{field_map.get(k, k): v for k, v in res_data.items()}]
    if isinstance(res_data, list):
        return [
            {field_map.get(k, k): v for k, v in row.items()}
            for row in res_data
        ]
    return [res_data]


def _get_tool_field_map(tool: Tool) -> Dict[str, str]:
    """从 tool.return_description 解析字段中英映射。"""
    if not tool.return_description:
        return {}
    try:
        return loads(tool.return_description)
    except Exception:
        logger.warning('工具[%s] return_description 解析失败，使用原始字段名', tool.name)
        return {}


def _build_body(tool: Tool, args: Mapping[str, Any]) -> Optional[bytes]:
    """根据工具配置构造 HTTP 请求体。

    - GET 方法: 无 body
    - application/json: JSON 编码
    - 其他: URL 编码（只含 location=body 的参数）
    """
    if tool.method == 'GET':
        return None
    if tool.content_type == 'application/json':
        return dumps(args, ensure_ascii=False).encode('utf-8')
    body = [f'{quote(arg.name)}={quote(args.get(arg.name))}'
            for arg in ColUtil.where(tool.args, lambda x: x.location == 'body')]
    return '&'.join(body).encode('utf-8')


def _build_header(tool: Tool, args: Mapping[str, Any], request: ChatRequest) -> Mapping[str, str]:
    """构造 HTTP 请求头：header 参数 + Content-Type + Authorization + 集团 ID。"""
    header = {arg.name: args.get(arg.name) for arg in ColUtil.where(tool.args, lambda x: x.location == 'header')}
    if tool.content_type is not None:
        header['Content-Type'] = tool.content_type
    dataset_token = request.env.dataset_token
    if dataset_token:
        header['Authorization'] = f'Bearer {dataset_token}'
    header['rs-group-id'] = _pick_arg(args, 'rs_group_id', 'rs-group-id')
    return header


def _pick_arg(args: Mapping[str, Any], *keys: str) -> str:
    """按顺序从 args 取值，兼容下划线与连字符参数名。"""
    for key in keys:
        v = args.get(key)
        if v is not None and v != '':
            return str(v)
    return ''