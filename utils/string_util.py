import uuid
from json import dumps
from typing import Any, Mapping, Optional
from pydantic import BaseModel


def get_uuid() -> str:
    """生成无连字符的大写 UUID 字符串。"""
    return str(uuid.uuid4()).replace('-', '').upper()


def convert_obj_to_str(value: Any) -> str:
    """将任意对象安全转换为字符串。

    支持 str、int/float/bool、Pydantic BaseModel、Mapping、
    list/tuple/set，以及其它可通过 json.dumps 序列化的类型。
    """
    if value is None:
        return ''
    if isinstance(value, str):
        return value
    if isinstance(value, (int, float, bool)):
        return str(value)
    if isinstance(value, BaseModel):
        return value.model_dump_json(by_alias=True)
    if isinstance(value, Mapping):
        return dumps(dict(value), ensure_ascii=False)
    if isinstance(value, (list, tuple, set)):
        return dumps(list(value), ensure_ascii=False)
    try:
        return dumps(value, ensure_ascii=False)
    except (TypeError, ValueError):
        return str(value)


def _is_arg_empty(value: Any) -> bool:
    """判断参数值是否为空（None 或空字符串）。"""
    return value is None or value == ''


def substr(content: Optional[str], first: int, length: int) -> str:
    """安全截取字符串子串。

    Python 切片自动处理越界，无需手动判断边界。
    """
    if content is None:
        return ''
    return content[first:first + length]