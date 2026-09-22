from __future__ import annotations
import json
from datetime import datetime
from langchain_openai import ChatOpenAI

from utils.fileupload_util import data_file_upload
import httpx
from langchain_core.messages import AIMessage, SystemMessage, HumanMessage
from langgraph.constants import END
from langgraph.runtime import Runtime
from langgraph.types import Command
from typing import Any, List, Optional, Tuple, Literal, Dict
from ..langgraph_state import LangGraphState
from ..planner import DataAction, ExecutionPlan, OutputAction
from entity.dh_model import BaseDigitalHuman, Env
from entity.tool import Tool
from config.env_config import LlmFactory, DATAHUB_URL
from entity.chat_request import ChatRequest
from utils.item_data_analyzer import DataAnalyzer
from utils.time_util import get_time_msg
import logging
from datetime import date
from config.env_config import jinja_env
from utils.tool_invoke__util import invoke_tool, _parse_tool_data
from utils.string_util import get_uuid

logger = logging.getLogger(__name__)


async def data_query_node(
        state: LangGraphState,
        runtime: Runtime,
) -> Command[Literal["chart_node", "__end__"]]:
    """按 Planner 执行业务数据 query/reuse，并按输出动作生成文本或转入图表节点。

    处理逻辑：
    1. 从 runtime.context 取出原始请求。
    2. 用角色设定 + 系统日期拼接 system_prompt（仅临时拼接，不写入历史）。
    3. 调用 DataHub 接口，按用户 query + 会话 id 取数；成功时统计聚合并缓存结构化结果到 last_query_data。
    4. 把统计结果或原始明细拼进 system_prompt 作为参考数据，调用模型生成最终回复。
    5. 本轮最终回复写入 messages；有效查询数据写入 last_query_data（随 Checkpoint 持久化）。
    """

    logger.info(">>> 进入 data_query_node...")

    digital_human: BaseDigitalHuman = runtime.context['digital_human']

    plan = ExecutionPlan.model_validate(state.execution_plan)
    update: dict[str, Any] = {}
    query_succeeded = False

    if plan.data_action == DataAction.QUERY:
        prompt_text, query_data = await fetch_biz_data(digital_human)
        logger.info(f"QueryData 返回数据（前 200 字符）：{prompt_text[:200]}")
        if query_data and query_data.get("valid"):
            update["last_query_data"] = query_data
            if data_trace := query_data.get("data_trace"):
                update["data_trace"] = data_trace
            query_succeeded = True
            logger.info(
                f"缓存 last_query_data: rows={len(query_data.get('rows') or [])}, "
                f"query={query_data.get('query', '')[:80]}"
            )
        else:
            # query 失败时保留旧缓存，但本轮绝不使用旧数据冒充查询结果
            logger.info("QueryData 无有效结构化数据，保留旧缓存但本轮不复用")
    else:
        query_data = state.last_query_data
        if not query_data or not query_data.get("valid"):
            message = "当前没有用于绘制或分析的数据，建议先查询数据。"
            update.update({
                "messages": [AIMessage(content=message)],
                "rendered_output": message,
            })
            return Command(update=update, goto=END)
        prompt_text = str(query_data["rows"])
        query_succeeded = True
        logger.info(
            f"复用 last_query_data: rows={len(query_data.get('rows') or [])}"
        )

    if OutputAction.TEXT in plan.output_actions:
        system_prompt = (
            f"{digital_human.system_prompt()}\n"
            f"以下是业务数据，\n{prompt_text}\n请据此回答用户问题，请尽量不要对数据做额外的加工处理，保留原始信息，"
            f"数据以markdown表格样式输出：\n"
        )
        if query_data and query_data.get("data_trace") is not None:
            data_trace  = query_data.get("data_trace")
            system_prompt += (f"在你输出 markdown 样式的表格之前，请先输出这些数据的出处，你只需要在表格上方以单独行输出 {data_trace} 即可， "
                              f"主要不要对  {data_trace} 做任何处理")
        context_messages = [SystemMessage(content=system_prompt)] + state.messages
        llm = LlmFactory.create_llm(stream_output=True)
        final_response = await llm.ainvoke(context_messages)
        update["messages"] = [final_response]

    if OutputAction.CHART in plan.output_actions and query_succeeded:
        # Command update 会先合并入 State，chart_node 可直接读到本轮新数据。
        return Command(update=update, goto="chart_node")

    if OutputAction.CHART in plan.output_actions and not query_succeeded:
        # 若同时有 text，DataHub 失败文案已由 LLM 输出；chart-only 则直接提示。
        if OutputAction.TEXT not in plan.output_actions:
            message = "本轮业务数据查询失败，没有用于绘制的数据。"
            update.update({
                "messages": [AIMessage(content=message)],
                "rendered_output": message,
            })

    return Command(update=update, goto=END)


def _normalize_datahub_result(
        fields: list[dict],
        values: list[dict],
        query: str
) -> dict[str, Any]:
    """将 DataHub fields + value 规范化为可持久化的结构化结果。"""
    fields_map = {field["name"]: field.get("text") or field["name"] for field in fields}
    # datahub 返回的 fields 可能比实际数据中的要多，以实际数据的列为准
    first_row = None
    field_meta = []
    if values and len(values) > 0:
        first_row = values[0]

    if first_row:
        for f in fields:
            if f["name"] in first_row:
                field_info = {"name": f["name"], "text": f.get("text") or f["name"], "type": f["type"]}
                field_meta.append(field_info)

    raw_rows = []
    for item in values:
        row = {}
        csv_row = []

        for field in field_meta:
            if 'text' in field and 'name' in field and field['name'] in item:
                row[field['text']] = item[field['name']]
                csv_row.append(item[field['name']])

        # for key, value in item.items():
        #     row[fields_map.get(key, key)] = value
        #     csv_row.append()
        raw_rows.append(row)

    return {
        "valid": bool(raw_rows),
        "fields": field_meta,
        # rows 初始使用原始明细；统计聚合成功后会替换为聚合结果。
        "rows": list(raw_rows),
        # 保留未经统计聚合的原始明细，供后续复用或追溯。
        "raw_rows": raw_rows,
        "query": query,
        "source": "datahub",
        "fetched_at": datetime.now().isoformat(timespec="seconds"),
        "message": "" if raw_rows else "未查询到结果",
        "data_trace": None,
    }

# 获取企业业务数据
async def fetch_biz_data(
        digital_human: BaseDigitalHuman,
) -> tuple[str, Optional[dict[str, Any]]]:
    if digital_human.at_dataset():
        return await fetch_from_data_set(digital_human)
    return await fetch_from_data_hub(digital_human)

## 基于datahub api 取数
async def fetch_from_data_hub(
        digital_human: BaseDigitalHuman,
) -> tuple[str, Optional[dict[str, Any]]]:
    """请求 DataHub 取数。

    Returns:
        prompt_text: 注入 LLM 的中文友好文本
        query_data: 规范化结构化结果；仅当 valid=True 时应写入 State
    """
    fallback = '基于datahub接口未查询到结果，请依次检查用户是否有数据查看权限，时间等关键过滤参数是否正确传入'
    query = digital_human.get_current_query()
    at_datahub_dataset = digital_human.get_at_datahub_dataset()
    datahub_dataset_id = None
    if at_datahub_dataset and len(at_datahub_dataset) > 0:
        datahub_dataset_id = at_datahub_dataset[0]
    try:
        body_data = {
            'query': query,
            'session_id': digital_human.get_conversation_id()
        }
        if datahub_dataset_id:
            body_data['dataset_id'] = datahub_dataset_id
            logger.info(f"基于@datahub数据集查询数据，相关入参：query={query},  datahub_dataset_id={datahub_dataset_id}")
        body = json.dumps(body_data, ensure_ascii=False).encode('utf-8')
        headers = {
            'Content-Type': 'application/json',
            'Authorization': f'Bearer {digital_human.get_dataset_token()}'
        }

        async with httpx.AsyncClient(timeout=30) as client:
            resp = await client.post(url=DATAHUB_URL, headers=headers, content=body)
            res = resp.json()

        if res.get('status') == 0:
            msg = res.get('message', fallback)
            return msg, None

        dataset_field_list = res['data']['fields']
        dataset_id = res['data']['dataset_id']
        dataset_name = res['data']['name']
        dh_data_list = res['data']['data']['value'] or []
        query_data = _normalize_datahub_result(dataset_field_list, dh_data_list, query)
        if not query_data["valid"]:
            return fallback, None

        related_field_list = []
        # 聚合成功时使用统计结果；LLM 或解析异常时保留原始明细，确保取数结果可用。
        try:
            base_llm = LlmFactory.create_llm(stream_output=False)
            analysis_result = await DataAnalyzer.data_stat_with_base_llm(
                base_llm,
                query,
                query_data["rows"],
            )
            # 获取分析后的数据
            analysis_rows = analysis_result.get("rows", [])
            if analysis_rows:
                query_data["rows"] = analysis_rows
                logger.info(
                    "DataHub 明细统计完成: raw_rows=%s, aggregated_rows=%s",
                    len(query_data["raw_rows"]),
                    len(analysis_rows),
                )
            else:
                logger.info("DataHub 明细统计无结果，保留原始明细")

            intent = analysis_result.get("intent", {})
            if intent:
                dim_list = intent.get("dim_list", [])
                ind_list = intent.get("ind_list", [])
                if dim_list:
                    for item in dim_list:
                        related_field_list.append(item)
                if ind_list:
                    for item in ind_list:
                        related_field_list.append(item)
        except Exception as exc:
            logger.error("DataHub 明细统计异常，保留原始明细：%s", exc)

        # 将返回列中所有维度列（字段类型不为数字即 type != 2的）加入related_field_list，但是id列不要加！！！
        field_meta = query_data["fields"]
        for item in field_meta:
            data_type = str(item["type"])
            field_en = item["name"]
            field_cn = item["text"]
            if data_type and data_type == '2':
                continue
            if field_en and (field_en == 'id' or "_id" in field_en):
                continue
            if field_cn:
                related_field_list.append(field_cn)

        # 对 meta 按照某个特定顺序进行排序
        # sorted(field_meta)
        # 对 meta 进行排序
        # 构建一个消息json
        data_msg_dict = {"data":
            {
                "dataset_id": dataset_id,
                "name": dataset_name
            }
        }
        # 估计 csv data
        csv_data = []
        # csv data title
        csv_data_title = []
        field_meta = query_data["fields"]
        # 过滤不相关字段
        for item in field_meta:
            csv_data_title.append(item["text"])

        related_field_index_list = []
        if related_field_list:
            for index, item in enumerate(csv_data_title):
                if item in related_field_list:
                    related_field_index_list.append(index)
        str_field_index = None
        if related_field_index_list:
            str_field_index = '.'.join(str(i) for i in related_field_index_list)

        data_msg = json.dumps(data_msg_dict, ensure_ascii=False)
        csv_data.append(data_msg)
        csv_data.append(csv_data_title)
        values = query_data["raw_rows"]
        for item in values:
            csv_row = []
            for field in csv_data_title:
                if field in item.keys():
                    csv_row.append(item[field])
            csv_data.append(csv_row)
            '''
            将 csv_data 转成 csv 文件并上传到 nsf
            给前端发送形如  <data_trace>2026-07-20/datahub_20260720_060914-50ce15be.csv</data_trace> 的标签 
            '''

        csv_file_name = f"{dataset_name}_{datetime.now():%Y%m%d_%H%M%S}.csv"
        nfs_file_url_prefix, variable_path = data_file_upload.upload_csv_rows(
            csv_data,
            csv_file_name,
        )
        data_source_tag = variable_path
        if str_field_index and data_source_tag:
            data_source_tag += "," + str_field_index
        logger.info("=================================================================")
        data_trace = f"\r\n<data_trace>{data_source_tag}</data_trace>\r\n" if data_source_tag else None
        logger.info(f" {query} 查询对应的数据集==> {data_trace}")
        logger.info("=================================================================")
        query_data["data_trace"] = data_trace

        # 文本版：使用统计结果或未聚合的原始明细，便于 LLM 阅读（中文列名）。
        prompt_text = str(query_data["rows"])
        return prompt_text, query_data
    except Exception as e:
        logger.error(f'DataHub数据提取异常：{e}')
        return '获取数据异常，未查询到结果', None


## 基于at的dataset取数
async def fetch_from_data_set(
        digital_human: BaseDigitalHuman,
) -> tuple[str, Optional[dict[str, Any]]]:
    """通过 DataSet 取数。

    Returns:
        prompt_text: 注入 LLM 的中文友好文本
        query_data: 规范化结构化结果；仅当 valid=True 时应写入 State
    """
    fallback = '基于at的企业数据集未查询到结果，请依次检查用户是否有数据查看权限，时间等关键过滤参数是否正确传入'
    query = digital_human.get_current_query()
    conversation_id = digital_human.get_conversation_id()
    trace_id = digital_human.get_trace_id()
    env = digital_human.get_env()
    dateset_meta_list = (digital_human.get_at_dataset_meta_list()or [])
    request = digital_human.get_request()
    tools: dict[str, Tool] = {}
    try:
        for skill in dateset_meta_list:
            tools[skill.url + skill.name] = Tool.parse_tool(skill, 'dataset_meta')

        tool_list = list(tools.values())
        # 给自定义tool抽取参数
        tool_call_pairs = await _extract_tool_params(query, env, tool_list, conversation_id, trace_id)

        # 执行工具 & 收集结果
        execution_results: Dict[str, str] = {}
        call_id = get_uuid()
        call_result_list = None
        query_data = {}
        for tool, params in tool_call_pairs:
            try:
                result = await invoke_tool(
                    call_id=call_id, tool=tool, args=params, content=query, request=request
                )
                if result[1]:
                    call_result_list = _parse_tool_data(result[1], tool)
                    # 默认只取第一个tool的数据结果
                    if call_result_list:
                        query_data['raw_rows'] = call_result_list
                        break
            except Exception as e:
                logger.error(f'工具[{tool.name}]执行失败: {e}')

        if not query_data:
            return fallback, None

        data_row = query_data['raw_rows'][0]
        data_field = list(data_row.keys())
        query_data['fields'] = data_field

        related_field_list = []

        # 聚合成功时使用统计结果；LLM 或解析异常时保留原始明细，确保取数结果可用。
        try:
            base_llm = LlmFactory.create_llm(stream_output=False)
            analysis_result = await DataAnalyzer.data_stat_with_base_llm(
                base_llm,
                query,
                call_result_list,
            )
            # 获取分析后的数据
            analysis_rows = analysis_result.get("rows", [])
            if analysis_rows:
                query_data["rows"] = analysis_rows
                logger.info(
                    "DataHub 明细统计完成: raw_rows=%s, aggregated_rows=%s",
                    len(query_data["raw_rows"]),
                    len(analysis_rows),
                )
            else:
                logger.info("DataHub 明细统计无结果，保留原始明细")

            intent = analysis_result.get("intent", {})
            if intent:
                dim_list = intent.get("dim_list", [])
                ind_list = intent.get("ind_list", [])
                if dim_list:
                    for item in dim_list:
                        related_field_list.append(item)
                if ind_list:
                    for item in ind_list:
                        related_field_list.append(item)
        except Exception as exc:
            logger.error("DataHub 明细统计异常，保留原始明细：%s", exc)

        # 将返回列中所有维度列（字段类型不为数字即 type != 2的）加入related_field_list，但是id列不要加！！！
        # field_meta = query_data["fields"]
        # for item in field_meta:
        #     data_type = str(item["type"])
        #     field_en = item["name"]
        #     field_cn = item["text"]
        #     if data_type and data_type == '2':
        #         continue
        #     if field_en and (field_en == 'id' or "_id" in field_en):
        #         continue
        #     if field_cn:
        #         related_field_list.append(field_cn)

        # 对 meta 按照某个特定顺序进行排序
        # sorted(field_meta)
        # 对 meta 进行排序
        # 构建一个消息json
        data_msg_dict = {"data":
            {
                "dataset_id": None,
                "name": None
            }
        }
        # 估计 csv data
        csv_data = []
        # csv data title
        csv_data_title = []
        field_list = query_data["fields"]
        # 过滤不相关字段
        for item in field_list:
            csv_data_title.append(item)

        related_field_index_list = []
        if related_field_list:
            for index, item in enumerate(csv_data_title):
                if item in related_field_list:
                    related_field_index_list.append(index)
        str_field_index = None
        if related_field_index_list:
            str_field_index = '.'.join(str(i) for i in related_field_index_list)

        data_msg = json.dumps(data_msg_dict, ensure_ascii=False)
        csv_data.append(data_msg)
        csv_data.append(csv_data_title)
        values = query_data["raw_rows"]
        for item in values:
            csv_row = []
            for field in csv_data_title:
                if field in item.keys():
                    csv_row.append(item[field])
            csv_data.append(csv_row)
            '''
            将 csv_data 转成 csv 文件并上传到 nsf
            给前端发送形如  <data_trace>2026-07-20/datahub_20260720_060914-50ce15be.csv</data_trace> 的标签
            '''

        csv_file_name = f"{None}_{datetime.now():%Y%m%d_%H%M%S}.csv"
        nfs_file_url_prefix, variable_path = data_file_upload.upload_csv_rows(
            csv_data,
            csv_file_name,
        )
        data_source_tag = variable_path
        if str_field_index and data_source_tag:
            data_source_tag += "," + str_field_index
        logger.info("=================================================================")
        data_trace = f"\r\n<data_trace>{data_source_tag}</data_trace>\r\n" if data_source_tag else None
        logger.info(f" {query} 查询对应的数据集==> {data_trace}")
        logger.info("=================================================================")
        query_data["data_trace"] = data_trace
        query_data["valid"] = True

        # 文本版：使用统计结果或未聚合的原始明细，便于 LLM 阅读（中文列名）。
        prompt_text = str(query_data["rows"])
        return prompt_text, query_data
    except Exception as e:
        logger.error(f'DataHub数据提取异常：{e}')
        return '获取数据异常，未查询到结果', None

def _tool_to_openai_function(tool: Tool) -> dict:
    """将自定义 Tool 转换为 bind_tools 兼容的 OpenAI function calling 格式。"""
    properties = {}
    required = []
    for arg in tool.args:
        properties[arg.name] = {
            "type": arg.arg_type if arg.arg_type else "string",
            "description": arg.description if arg.description else "",
        }
        if arg.required:
            required.append(arg.name)

    return {
        "type": "function",
        "function": {
            "name": tool.name,
            "description": tool.description,
            "parameters": {
                "type": "object",
                "properties": properties,
                "required": required,
            },
        },
    }


# 抽取自定义Tool调用的参数
async def _extract_tool_params(
        query: str,
        env: Env,
        tools: List[Tool],
        conversation_id: str,
        trace_id: str
) -> List[Tuple[Tool, dict]]:
    """为每个工具单独调用 LLM 提取参数，失败的工具跳过。"""
    results: List[Tuple[Tool, dict]] = []

    for tool in tools:
        logger.info(f'开始执行工具调用...... {conversation_id}, {trace_id}, [{tool.name}]提取参数，URL：{tool.url}')
        prompt = await _build_tool_param_extraction_prompt(tool, query, env)
        # logger.info(
        #     f'conv_id={conversation_id}, \r\n '
        #     f'trace_id={trace_id}, \r\n'
        #     f'prompt={prompt}\r\n'
        # )
        params = {}
        try:
            system_prompt: AIMessage = AIMessage(prompt)
            user_prompt: HumanMessage = HumanMessage(query)
            llm: ChatOpenAI = LlmFactory.create_llm(stream_output=True)
            tool_schema = _tool_to_openai_function(tool)
            llm_with_func_call = llm.bind_tools([tool_schema])
            response = llm_with_func_call.invoke([system_prompt, user_prompt])
            if response.tool_calls:
                params = response.tool_calls[0]["args"]
            if params:
                results.append((tool, params))
            else:
                logger.warning(f'工具[{tool.name}]未提取到参数，跳过执行，相关入参如下：system_prompt={prompt}, \r\n '
                               f'user_prompt={query}')
        except Exception as e:
            logger.error(f'为工具[{tool.name}]提取参数异常: {e}', exc_info=True)
    return results


async def _build_tool_param_extraction_prompt(
    tool: Tool,
    query: str,
    env: Env,
) -> str:
    """渲染工具参数抽取专用 prompt。"""
    system_date = date.today().strftime('%Y-%m-%d')
    # 调用TOOL抽取抽取参数的prompt
    _TOOL_PARAM_EXTRACTION_TMPL = 'tool_param_extraction_prompt.md'
    # system_prompt = SystemMessage(load_prompt("sys_nxin_intent_recognition_prompt.md"))
    prompt_tmp = await jinja_env.get_template(_TOOL_PARAM_EXTRACTION_TMPL).render_async({
        'query': query,
        'global_param': json.dumps(
            env.model_dump(by_alias=True), ensure_ascii=False
        ),
        'tool_info': _format_tool_info(tool),
        'system_date': system_date,
        'tool_name': tool.name,
        'has_date_params': _tool_has_date_params(tool),
    })

    return prompt_tmp

def _format_tool_info(tool: Tool) -> str:
    """将 Tool.args 格式化为可读 parameters.properties schema。"""
    lines = []
    for arg in tool.args:
        default = arg.default if arg.default not in (None, '') else '(无)'
        lines.append(
            f'- name={arg.name} | type={arg.arg_type} | required={arg.required} '
            f'| description={arg.description} | default={default}'
        )
    return '\n'.join(lines) if lines else '(无参数)'

def _tool_has_date_params(tool: Tool) -> bool:
    """检测工具是否包含日期/时间相关参数。"""
    _DATE_PARAM_KEYWORDS = ('date', 'time', '日期', '时间')
    for arg in tool.args:
        name_lower = arg.name.lower()
        desc_lower = (arg.description or '').lower()
        if any(kw in name_lower or kw in desc_lower for kw in _DATE_PARAM_KEYWORDS):
            return True
    return False

def build_system_prompt(request: ChatRequest, data: str) -> str:
    """构建 system_prompt：角色设定 + 系统日期 + DataHub 取数结果。"""
    return (
        f"{request.agent_data.role_settings}\n{get_time_msg()}\n\n"
        f"以下是从数据中台查询到的数据，请据此回答用户问题：\n{data}"
    )
