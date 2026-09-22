from __future__ import annotations
from enum import Enum

from pydantic import BaseModel, Field, model_validator


class Scene(str, Enum):
    BUSINESS_DATA = "business_data"
    DOMAIN_KNOWLEDGE = "domain_knowledge"
    GENERAL = "general"


class DataAction(str, Enum):
    QUERY = "query"
    REUSE = "reuse"
    NONE = "none"


class RetrievalAction(str, Enum):
    KNOWLEDGE_BASE = "knowledge_base"
    WEB_SEARCH = "web_search"
    KNOWLEDGE_AND_WEB = "knowledge_and_web"
    NONE = "none"


class OutputAction(str, Enum):
    TEXT = "text"
    CHART = "chart"


class ChartType(str, Enum):
    LINE = "line"
    BAR = "bar"
    PIE = "pie"
    AUTO = "auto"


class ExecutionPlan(BaseModel):
    """Planner 对当前轮次生成的唯一主执行计划。"""

    scene: Scene
    data_action: DataAction = DataAction.NONE
    retrieval_action: RetrievalAction = RetrievalAction.NONE
    output_actions: list[OutputAction] = Field(min_length=1)
    chart_type: ChartType = ChartType.AUTO

    @model_validator(mode="after")
    def validate_action_combination(self):
        if self.scene == Scene.BUSINESS_DATA:
            if self.data_action == DataAction.NONE:
                raise ValueError("business_data 必须选择 query 或 reuse")
            if self.retrieval_action != RetrievalAction.NONE:
                raise ValueError("business_data 不允许知识检索动作")
        elif self.scene == Scene.DOMAIN_KNOWLEDGE:
            if self.data_action != DataAction.NONE:
                raise ValueError("domain_knowledge 不允许业务数据动作")
            if OutputAction.CHART in self.output_actions:
                raise ValueError("domain_knowledge 首期不支持图表输出")
        else:
            if self.data_action != DataAction.NONE:
                raise ValueError("general 不允许业务数据动作")
            if self.retrieval_action != RetrievalAction.NONE:
                raise ValueError("general 不允许知识检索动作")
            if self.output_actions != [OutputAction.TEXT]:
                raise ValueError("general 仅支持 text 输出")

        if OutputAction.CHART in self.output_actions and self.data_action not in (
            DataAction.QUERY,
            DataAction.REUSE,
        ):
            raise ValueError("chart 必须基于 query 或 reuse 数据")
        return self

    def to_state(self) -> dict:
        return self.model_dump(mode="json")


FALLBACK_PLAN = ExecutionPlan(
    scene=Scene.GENERAL,
    data_action=DataAction.NONE,
    retrieval_action=RetrievalAction.NONE,
    output_actions=[OutputAction.TEXT],
)
