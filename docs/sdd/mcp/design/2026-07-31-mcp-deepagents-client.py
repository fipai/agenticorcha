#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
将 agenticorcha-console-service 下发的 mcp_services 接入 Deep Agents / LangChain MCP

设计：docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md §7
Deep Agents MCP：https://docs.langchain.com/oss/python/deepagents/tools

本服务注册 MCP → ZXH2 下发 mcp_services[] → 本脚本转为 MultiServerMCPClient
配置 → get_tools() →（可选）create_deep_agent。

依赖：
  pip install langchain-mcp-adapters
  # 可选 Deep Agents 对话：
  pip install deepagents langchain-openai   # 或其它 model provider

用法：
  # 1) 把 mcp_services 转成 Deep Agents 服务器配置并打印
  python 2026-07-31-mcp-deepagents-client.py dump --config 2026-07-31-mcp_services.json

  # 2) 仅拉取 MCP tools（不启 Agent）
  python 2026-07-31-mcp-deepagents-client.py tools --config 2026-07-31-mcp_services.json

  # 3) 直接调用某个工具（经 langchain-mcp-adapters）
  python 2026-07-31-mcp-deepagents-client.py call --config 2026-07-31-mcp_services.json \\
      --tool web-search --args '{"content":"猪价","top_k":5}'

  # 4) 启动 Deep Agent 跑一轮（需配置模型环境变量，见 --model）
  python 2026-07-31-mcp-deepagents-client.py agent --config 2026-07-31-mcp_services.json \\
      --model openai:gpt-4o-mini --prompt "帮我搜索一下近期猪价"
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import sys
from typing import Any, Dict, List, Optional


def _load_json(text: str) -> Any:
    try:
        return json.loads(text)
    except json.JSONDecodeError as exc:
        raise SystemExit(f"配置不是合法 JSON: {exc}") from exc


def load_mcp_services(config_path: Optional[str], config_json: Optional[str]) -> List[Dict[str, Any]]:
    if config_json:
        raw = _load_json(config_json)
    elif config_path:
        if config_path == "-":
            raw = _load_json(sys.stdin.read())
        else:
            with open(config_path, "r", encoding="utf-8") as f:
                raw = _load_json(f.read())
    else:
        raise SystemExit("请指定 --config 或 --config-json")

    if isinstance(raw, dict) and "mcp_services" in raw:
        services = raw.get("mcp_services")
    else:
        services = raw

    if not isinstance(services, list) or not services:
        raise SystemExit("配置须为非空 mcp_services 数组，或含 mcp_services 字段的对象")
    out: List[Dict[str, Any]] = []
    for i, item in enumerate(services):
        if not isinstance(item, dict):
            raise SystemExit(f"mcp_services[{i}] 必须是 object")
        out.append(item)
    return out


def build_headers(service: Dict[str, Any]) -> Dict[str, str]:
    headers: Dict[str, str] = {}
    raw_headers = service.get("headers") or {}
    if isinstance(raw_headers, dict):
        for k, v in raw_headers.items():
            if k is not None and str(k).strip():
                headers[str(k)] = "" if v is None else str(v)

    auth_type = str(service.get("auth_type") or "none").lower().strip()
    auth = service.get("auth_config") or {}
    if not isinstance(auth, dict):
        auth = {}

    api_key = str(auth.get("api_key") or "").strip() or None
    token = str(auth.get("token") or "").strip() or None

    if auth_type == "api_key":
        secret = api_key or token
        if secret:
            header_name = str(auth.get("api_key_header") or "X-API-Key").strip() or "X-API-Key"
            if header_name.lower() == "authorization" and not secret.lower().startswith("bearer "):
                headers["Authorization"] = f"Bearer {secret}"
            else:
                headers[header_name] = secret
    elif auth_type == "bearer":
        secret = token or api_key
        if secret:
            if secret.lower().startswith("bearer "):
                headers["Authorization"] = secret
            else:
                headers["Authorization"] = f"Bearer {secret}"

    # 兜底：有 token 却未带 Authorization（auth_type 误配为 api_key/none 时）
    if "Authorization" not in headers and token and auth_type in ("api_key", "none", ""):
        headers["Authorization"] = f"Bearer {token}"
    return headers


def to_deepagents_servers(mcp_services: List[Dict[str, Any]]) -> Dict[str, Dict[str, Any]]:
    """
    mcp_services[] → MultiServerMCPClient 构造参数。

    transport_type:
      http-streamable → transport=http
      sse             → transport=sse
    """
    out: Dict[str, Dict[str, Any]] = {}
    for s in mcp_services:
        if s.get("enabled", True) is False:
            continue
        name = str(s.get("name") or "").strip()
        url = str(s.get("url") or "").strip()
        if not name:
            raise SystemExit(f"MCP 缺少英文 name: {s}")
        if not url:
            raise SystemExit(f"MCP {name} 缺少 url")

        transport_type = str(s.get("transport_type") or "http-streamable").lower()
        if transport_type == "sse":
            transport = "sse"
        elif transport_type in ("http-streamable", "http", "streamable-http", "streamable_http"):
            transport = "http"
        else:
            raise SystemExit(f"不支持的 transport_type={transport_type}（name={name}）")

        cfg: Dict[str, Any] = {"transport": transport, "url": url}
        headers = build_headers(s)
        if headers:
            cfg["headers"] = headers
        out[name] = cfg
    if not out:
        raise SystemExit("没有可用的 enabled MCP")
    return out


def _import_mcp_client():
    try:
        from langchain_mcp_adapters.client import MultiServerMCPClient  # type: ignore
    except ImportError as exc:
        raise SystemExit(
            "请先安装: pip install langchain-mcp-adapters\n"
            "可选 Deep Agents: pip install deepagents"
        ) from exc
    return MultiServerMCPClient


async def get_tools(servers: Dict[str, Dict[str, Any]]):
    MultiServerMCPClient = _import_mcp_client()
    client = MultiServerMCPClient(servers)
    return await client.get_tools()


def tool_meta(tool: Any) -> Dict[str, Any]:
    name = getattr(tool, "name", None) or getattr(tool, "__name__", str(tool))
    desc = getattr(tool, "description", "") or ""
    schema = None
    for attr in ("args_schema", "tool_call_schema", "input_schema"):
        val = getattr(tool, attr, None)
        if val is None:
            continue
        try:
            if hasattr(val, "model_json_schema"):
                schema = val.model_json_schema()
            elif isinstance(val, dict):
                schema = val
            else:
                schema = str(val)
        except Exception:
            schema = str(val)
        break
    return {"name": name, "description": desc, "schema": schema}


async def ainvoke_tool(tool: Any, arguments: Dict[str, Any]) -> Any:
    if hasattr(tool, "ainvoke"):
        return await tool.ainvoke(arguments)
    if hasattr(tool, "invoke"):
        return tool.invoke(arguments)
    if callable(tool):
        return tool(**arguments)
    raise SystemExit(f"无法调用工具: {tool}")


def cmd_dump(services: List[Dict[str, Any]]) -> int:
    servers = to_deepagents_servers(services)
    print(json.dumps(servers, ensure_ascii=False, indent=2))
    return 0


async def cmd_tools(services: List[Dict[str, Any]]) -> int:
    servers = to_deepagents_servers(services)
    tools = await get_tools(servers)
    print(json.dumps([tool_meta(t) for t in tools], ensure_ascii=False, indent=2))
    return 0


async def cmd_call(services: List[Dict[str, Any]], tool_name: str, args_json: str) -> int:
    try:
        arguments = json.loads(args_json) if args_json else {}
    except json.JSONDecodeError as exc:
        raise SystemExit(f"--args 不是合法 JSON: {exc}") from exc
    if not isinstance(arguments, dict):
        raise SystemExit("--args 必须是 JSON object")

    servers = to_deepagents_servers(services)
    tools = await get_tools(servers)
    matched = None
    for t in tools:
        if getattr(t, "name", None) == tool_name:
            matched = t
            break
    if matched is None:
        names = [getattr(t, "name", "?") for t in tools]
        raise SystemExit(f"未找到工具 {tool_name}，可选: {', '.join(names)}")

    result = await ainvoke_tool(matched, arguments)
    if isinstance(result, (dict, list)):
        print(json.dumps(result, ensure_ascii=False, indent=2))
    else:
        print(result)
    return 0


async def cmd_agent(services: List[Dict[str, Any]], model: str, prompt: str, thread_id: str) -> int:
    try:
        from deepagents import create_deep_agent  # type: ignore
    except ImportError as exc:
        raise SystemExit("请先安装: pip install deepagents") from exc

    servers = to_deepagents_servers(services)
    tools = await get_tools(servers)
    agent = create_deep_agent(model=model, tools=tools)
    result = await agent.ainvoke(
        {"messages": [{"role": "user", "content": prompt}]},
        config={"configurable": {"thread_id": thread_id}},
    )
    # 尽量打印可读结果
    if isinstance(result, dict) and "messages" in result:
        messages = result["messages"]
        last = messages[-1] if messages else None
        content = getattr(last, "content", None) if last is not None else None
        if content is not None:
            print(content if isinstance(content, str) else json.dumps(content, ensure_ascii=False, indent=2))
            return 0
    print(json.dumps(result, ensure_ascii=False, indent=2, default=str))
    return 0


def build_parser() -> argparse.ArgumentParser:
    shared = argparse.ArgumentParser(add_help=False)
    shared.add_argument("--config", help="mcp_services JSON 文件，或 - 表示 stdin")
    shared.add_argument("--config-json", help="内联 mcp_services JSON")

    p = argparse.ArgumentParser(
        description="mcp_services → Deep Agents / langchain-mcp-adapters"
    )
    sub = p.add_subparsers(dest="cmd", required=True)

    sub.add_parser("dump", parents=[shared], help="打印 MultiServerMCPClient 配置")
    sub.add_parser("tools", parents=[shared], help="拉取 MCP 工具列表")

    s = sub.add_parser("call", parents=[shared], help="调用单个 MCP 工具")
    s.add_argument("--tool", required=True, help="工具名，如 web-search")
    s.add_argument(
        "--args",
        default="{}",
        help='工具入参 JSON，测试库 web-search 例: \'{"content":"猪价","top_k":5}\'',
    )

    s = sub.add_parser("agent", parents=[shared], help="创建 Deep Agent 并跑一轮对话")
    s.add_argument(
        "--model",
        default=os.environ.get("DEEPAGENTS_MODEL", "openai:gpt-4o-mini"),
        help="Deep Agents model，如 openai:gpt-4o-mini / anthropic:claude-sonnet-4-6",
    )
    s.add_argument("--prompt", required=True, help="用户问题")
    s.add_argument("--thread-id", default="mcp-demo-1", help="会话 thread_id")
    return p


def main(argv: Optional[list] = None) -> int:
    args = build_parser().parse_args(argv)
    services = load_mcp_services(args.config, args.config_json)

    if args.cmd == "dump":
        return cmd_dump(services)
    if args.cmd == "tools":
        return asyncio.run(cmd_tools(services))
    if args.cmd == "call":
        return asyncio.run(cmd_call(services, args.tool, args.args))
    if args.cmd == "agent":
        return asyncio.run(cmd_agent(services, args.model, args.prompt, args.thread_id))
    return 1


if __name__ == "__main__":
    sys.exit(main())
