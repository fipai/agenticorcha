from typing import Literal

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_core.output_parsers import PydanticOutputParser
from langgraph.runtime import Runtime
from langgraph.types import Command
from config.env_config import MAX_RETRY_NUM

from ..langgraph_state import LangGraphState
from ..planner import (
    ExecutionPlan,
    FALLBACK_PLAN,
    RetrievalAction,
    Scene,
)
import logging
from config.env_config import LlmFactory
from entity.dh_model import BaseDigitalHuman
from utils.prompt_loader import load_prompt

logger = logging.getLogger(__name__)


async def planner_node(
        state: LangGraphState,
        runtime: Runtime,
) -> Command[Literal["default_node", "data_query_node", "knowledge_rag_node"]]:
    """生成本轮执行计划；非法输出重试一次，仍失败则回退 default_node。"""

    logger.info(">>> 进入 planner_node, 生成本轮执行计划...")
    digital_human: BaseDigitalHuman = runtime.context["digital_human"]
    query = digital_human.get_current_query()
    has_knowledge = digital_human.have_zsk_knowledge()
    web_search_enabled = digital_human.enable_web_search()
    has_query_data = bool(state.last_query_data and state.last_query_data.get("valid"))

    plan = None
    previous_error = ""
    for attempt in range(MAX_RETRY_NUM):
        plan, parse_error = await _create_plan(
            query=query,
            has_knowledge=has_knowledge,
            web_search_enabled=web_search_enabled,
            has_query_data=has_query_data,
            previous_error=previous_error,
        )
        if plan is None:
            previous_error = parse_error
            logger.warning(f"Planner 第 {attempt + 1} 次输出解析失败：{previous_error}")
            continue
        availability_error = _validate_available_capabilities(
            plan,
            has_knowledge=has_knowledge,
            web_search_enabled=web_search_enabled,
        )
        if not availability_error:
            break
        previous_error = availability_error
        plan = None
        logger.warning(f"Planner 第 {attempt + 1} 次能力校验失败：{previous_error}")

    if plan is None:
        logger.error("Planner 连续两次输出非法，回退 default_node")
        return Command(
            update={"execution_plan": FALLBACK_PLAN.to_state()},
            goto="default_node",
        )

    logger.info(f"Planner 执行计划：{plan.model_dump_json()}")
    target = _route_plan(plan)
    return Command(update={"execution_plan": plan.to_state()}, goto=target)


async def _create_plan(
        query: str,
        has_knowledge: bool,
        web_search_enabled: bool,
        has_query_data: bool,
        previous_error: str = "",
) -> tuple[ExecutionPlan | None, str]:
    parser = PydanticOutputParser(pydantic_object=ExecutionPlan)
    system_prompt = load_prompt("sys_execution_planner_prompt.md")
    availability = (
        f"\n\n当前可用能力：\n"
        f"- 指定知识库：{'可用' if has_knowledge else '不可用'}\n"
        f"- 联网搜索：{'可用' if web_search_enabled else '不可用'}\n"
        f"- 历史业务数据：{'存在' if has_query_data else '不存在'}\n"
        f"\n输出格式要求：\n{parser.get_format_instructions()}"
    )
    llm = LlmFactory.create_llm(stream_output=False)
    correction = ""
    if previous_error:
        correction = (
            f"\n\n上一次计划非法：{previous_error}\n"
            "请修正后重新输出完整计划。"
        )
    try:
        response = await llm.ainvoke([
            SystemMessage(content=system_prompt + availability + correction),
            HumanMessage(content=query),
        ])
        return parser.parse(response.content), ""
    except Exception as exc:
        return None, str(exc)


def _validate_available_capabilities(
        plan: ExecutionPlan,
        has_knowledge: bool,
        web_search_enabled: bool,
) -> str:
    if plan.scene == Scene.DOMAIN_KNOWLEDGE:
        if has_knowledge and web_search_enabled:
            expected = RetrievalAction.KNOWLEDGE_AND_WEB
        elif has_knowledge:
            expected = RetrievalAction.KNOWLEDGE_BASE
        elif web_search_enabled:
            expected = RetrievalAction.WEB_SEARCH
        else:
            expected = RetrievalAction.NONE
        if plan.retrieval_action != expected:
            return f"当前检索能力要求 retrieval_action={expected.value}"

    knowledge_actions = {
        RetrievalAction.KNOWLEDGE_BASE,
        RetrievalAction.KNOWLEDGE_AND_WEB,
    }
    web_actions = {
        RetrievalAction.WEB_SEARCH,
        RetrievalAction.KNOWLEDGE_AND_WEB,
    }
    if plan.retrieval_action in knowledge_actions and not has_knowledge:
        return "用户当前未指定可用知识库"
    if plan.retrieval_action in web_actions and not web_search_enabled:
        return "用户当前未开启联网搜索"
    if plan.scene != Scene.DOMAIN_KNOWLEDGE and plan.retrieval_action != RetrievalAction.NONE:
        return "仅 domain_knowledge 允许检索动作"
    return ""


def _route_plan(plan: ExecutionPlan) -> str:
    if plan.scene == Scene.BUSINESS_DATA:
        return "data_query_node"
    if (
        plan.scene == Scene.DOMAIN_KNOWLEDGE
        and plan.retrieval_action != RetrievalAction.NONE
    ):
        return "knowledge_rag_node"
    return "default_node"
