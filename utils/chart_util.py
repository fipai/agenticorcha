from __future__ import annotations
"""把 DataHub 结构化结果转换为前端可识别的 ECharts Markdown。"""
import json
import re
from typing import Any


TIME_FIELD_HINTS = (
    "日期", "时间", "月份", "年月", "年度", "周", "date", "time", "month", "year",
)


def build_chart_markdown(query_data: dict, chart_type: str = "auto") -> str:
    rows = query_data.get("rows") or []
    if not rows:
        raise ValueError("没有用于绘制的数据")

    columns = list(rows[0].keys())
    numeric_columns = [column for column in columns if _is_numeric_column(rows, column)]
    category_columns = [column for column in columns if column not in numeric_columns]
    if not numeric_columns:
        raise ValueError("查询数据中没有可绘制的数值字段")

    x_field = _select_x_field(columns, category_columns)
    value_fields = [column for column in numeric_columns if column != x_field]
    if not value_fields:
        raise ValueError("查询数据中缺少可作为纵轴的数值字段")

    resolved_type = _resolve_chart_type(chart_type, x_field)
    if resolved_type == "pie":
        option = _build_pie_option(rows, x_field, value_fields[0])
    else:
        option = _build_axis_option(rows, x_field, value_fields, resolved_type)

    option["animation"] = False
    return f"```chart\n{json.dumps(option, ensure_ascii=False)}\n```"


def _select_x_field(columns: list[str], category_columns: list[str]) -> str:
    for column in columns:
        if any(hint in column.lower() for hint in TIME_FIELD_HINTS):
            return column
    if category_columns:
        return category_columns[0]
    return columns[0]


def _resolve_chart_type(chart_type: str, x_field: str) -> str:
    if chart_type in ("line", "bar", "pie"):
        return chart_type
    if any(hint in x_field.lower() for hint in TIME_FIELD_HINTS):
        return "line"
    return "bar"


def _build_axis_option(
        rows: list[dict],
        x_field: str,
        value_fields: list[str],
        chart_type: str,
) -> dict:
    x_data = [_display_value(row.get(x_field)) for row in rows]
    series = []
    for field in value_fields:
        item = {
            "name": field,
            "type": chart_type,
            "data": [_to_number(row.get(field)) for row in rows],
        }
        if chart_type == "bar":
            item["label"] = {"show": True, "position": "top"}
        series.append(item)

    return {
        "title": {"text": _build_title(value_fields, chart_type)},
        "tooltip": {"trigger": "axis"},
        "legend": {"data": value_fields},
        "xAxis": {"type": "category", "data": x_data},
        "yAxis": {"type": "value"},
        "series": series,
    }


def _build_pie_option(rows: list[dict], name_field: str, value_field: str) -> dict:
    return {
        "title": {"text": f"{value_field}分布"},
        "tooltip": {"trigger": "item"},
        "legend": {},
        "series": [{
            "name": value_field,
            "type": "pie",
            "data": [
                {
                    "name": _display_value(row.get(name_field)),
                    "value": _to_number(row.get(value_field)),
                }
                for row in rows
            ],
            "label": {"show": True},
        }],
    }


def _is_numeric_column(rows: list[dict], column: str) -> bool:
    found = False
    for row in rows[:50]:
        value = row.get(column)
        if value is None or value == "":
            continue
        found = True
        try:
            _to_number(value)
        except ValueError:
            return False
    return found


def _to_number(value: Any) -> int | float | None:
    if value is None or value == "":
        return None
    if isinstance(value, bool):
        raise ValueError("布尔值不是图表数值")
    if isinstance(value, (int, float)):
        return value
    text = str(value).strip().replace(",", "")
    text = re.sub(r"[%％]$", "", text)
    number = float(text)
    return int(number) if number.is_integer() else number


def _display_value(value: Any) -> str:
    return "" if value is None else str(value)


def _build_title(value_fields: list[str], chart_type: str) -> str:
    suffix = "趋势" if chart_type == "line" else "对比"
    return f"{'、'.join(value_fields[:3])}{suffix}"
