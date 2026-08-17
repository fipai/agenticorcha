"""
Safe expression evaluation for workflow conditions/transforms.
"""

import ast
import operator
import re
from typing import Any


_ALLOWED_BIN_OPS = {
    ast.Add: operator.add,
    ast.Sub: operator.sub,
    ast.Mult: operator.mul,
    ast.Div: operator.truediv,
    ast.Mod: operator.mod,
}

_ALLOWED_CMP_OPS = {
    ast.Eq: operator.eq,
    ast.NotEq: operator.ne,
    ast.Lt: operator.lt,
    ast.LtE: operator.le,
    ast.Gt: operator.gt,
    ast.GtE: operator.ge,
    ast.In: lambda a, b: a in b,
    ast.NotIn: lambda a, b: a not in b,
}


def normalize_expression(expression: str) -> str:
    """Normalize common JSON-like literals into Python literals."""
    normalized = re.sub(r"\btrue\b", "True", expression, flags=re.IGNORECASE)
    normalized = re.sub(r"\bfalse\b", "False", normalized, flags=re.IGNORECASE)
    normalized = re.sub(r"\bnull\b", "None", normalized, flags=re.IGNORECASE)
    return normalized


def safe_eval_expression(expression: str, context: dict[str, Any]) -> Any:
    """Safely evaluate a limited expression set for workflow conditions/transforms."""
    parsed = ast.parse(normalize_expression(expression), mode="eval")

    def _eval(node: ast.AST) -> Any:
        if isinstance(node, ast.Expression):
            return _eval(node.body)
        if isinstance(node, ast.Constant):
            return node.value
        if isinstance(node, ast.Name):
            if node.id not in context:
                raise KeyError(f"name '{node.id}' is not defined")
            return context[node.id]
        if isinstance(node, ast.Dict):
            return {_eval(k): _eval(v) for k, v in zip(node.keys, node.values)}
        if isinstance(node, ast.List):
            return [_eval(e) for e in node.elts]
        if isinstance(node, ast.Tuple):
            return tuple(_eval(e) for e in node.elts)
        if isinstance(node, ast.UnaryOp):
            operand = _eval(node.operand)
            if isinstance(node.op, ast.Not):
                return not operand
            if isinstance(node.op, ast.UAdd):
                return +operand
            if isinstance(node.op, ast.USub):
                return -operand
            raise ValueError("unsupported unary operation")
        if isinstance(node, ast.BoolOp):
            if isinstance(node.op, ast.And):
                return all(_eval(v) for v in node.values)
            if isinstance(node.op, ast.Or):
                return any(_eval(v) for v in node.values)
            raise ValueError("unsupported boolean operation")
        if isinstance(node, ast.BinOp):
            op = _ALLOWED_BIN_OPS.get(type(node.op))
            if op is None:
                raise ValueError("unsupported binary operation")
            return op(_eval(node.left), _eval(node.right))
        if isinstance(node, ast.Compare):
            left = _eval(node.left)
            for op_node, comparator in zip(node.ops, node.comparators):
                op = _ALLOWED_CMP_OPS.get(type(op_node))
                if op is None:
                    raise ValueError("unsupported comparison operation")
                right = _eval(comparator)
                if not op(left, right):
                    return False
                left = right
            return True
        if isinstance(node, ast.Subscript):
            value = _eval(node.value)
            index = _eval(node.slice)
            return value[index]
        if isinstance(node, ast.Attribute):
            value = _eval(node.value)
            if isinstance(value, dict) and node.attr in value:
                return value[node.attr]
            raise ValueError("attribute access is limited to dict keys")
        if isinstance(node, ast.Call):
            if not isinstance(node.func, ast.Attribute):
                raise ValueError("only method calls are supported")
            target = _eval(node.func.value)
            if node.func.attr != "get" or not isinstance(target, dict):
                raise ValueError("only dict.get() calls are supported")
            if len(node.args) not in (1, 2) or node.keywords:
                raise ValueError("dict.get() supports one or two positional args")
            key = _eval(node.args[0])
            default = _eval(node.args[1]) if len(node.args) == 2 else None
            return target.get(key, default)
        raise ValueError(f"unsupported expression node: {type(node).__name__}")

    return _eval(parsed)
