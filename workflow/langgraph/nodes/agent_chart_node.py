from typing import Literal

from langchain_core.messages import AIMessage
from langgraph.constants import END
from langgraph.types import Command

from ..langgraph_state import LangGraphState
from ..planner import ExecutionPlan
import logging
from utils.chart_util import build_chart_markdown

logger = logging.getLogger(__name__)

NO_CHART_DATA_MESSAGE = "当前没有用于绘制的数据，建议先查询数据再绘制。"


async def chart_node(state: LangGraphState) -> Command[Literal["__end__"]]:
    """根据 Planner 计划把 last_query_data 生成为 ECharts Markdown。"""

    logger.info(">>> 进入 chart_node...")
    plan = ExecutionPlan.model_validate(state.execution_plan)
    query_data = state.last_query_data
    if not query_data or not query_data.get("valid"):
        markdown = NO_CHART_DATA_MESSAGE
    else:
        try:
            # 暂时不提供可视化绘制功能
            # markdown = build_chart_markdown(
            #     query_data,
            #     chart_type=plan.chart_type.value,
            # )

            markdown = "数据可视化功能暂不可用，请稍后重试！"
        except ValueError as exc:
            markdown = f"无法绘制图表：{exc}。"

    return Command(
        update={
            "messages": [AIMessage(content=markdown)],
            "rendered_output": markdown,
        },
        goto=END,
    )
