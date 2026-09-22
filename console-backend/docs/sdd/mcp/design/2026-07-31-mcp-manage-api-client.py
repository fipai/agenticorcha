#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
根据 mcp_services 配置直连调用 MCP 服务

对应 ZXH2 等通道下发的顶层字段 mcp_services[]（见
docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md §7）。
本脚本不走 agenticorcha-console-service 管理端代理，而是用条目内的 url / headers /
auth_type / auth_config 做 JSON-RPC：initialize → tools/list → tools/call。

依赖：
  pip install requests

用法：
  # 从文件加载 mcp_services（整段数组，或含 mcp_services 的 JSON 对象）
  python 2026-07-31-mcp-manage-api-client.py tools --config mcp_services.json
  python 2026-07-31-mcp-manage-api-client.py tools --config mcp_services.json --name web_search

  # 内联 JSON
  python 2026-07-31-mcp-manage-api-client.py tools --config-json '[{"name":"web_search","url":"https://...","auth_type":"bearer","auth_config":{"token":"xxx"}}]'

  # 调用工具取数
  python 2026-07-31-mcp-manage-api-client.py call --config mcp_services.json --name web_search \\
      --tool web-search --args '{"query":"猪价"}'

  # 从 stdin 读配置
  echo '...' | python 2026-07-31-mcp-manage-api-client.py tools --config -

样例 mcp_services.json（测试库，与 2026-07-31-mcp-sample-web-search.sql 一致）：
  同目录 2026-07-31-mcp_services.json
"""

from __future__ import annotations

import argparse
import json
import sys
from typing import Any, Dict, List, Optional


PROTOCOL_VERSION = "2024-11-05"


def _requests():
    try:
        import requests  # type: ignore
    except ImportError as exc:
        raise SystemExit("请先安装: pip install requests") from exc
    return requests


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


def pick_service(
    services: List[Dict[str, Any]],
    name: Optional[str],
    alias: Optional[str],
    index: Optional[int],
) -> Dict[str, Any]:
    enabled = [s for s in services if s.get("enabled", True) is not False]
    pool = enabled if enabled else services

    if name:
        for s in pool:
            if str(s.get("name") or "") == name:
                return s
        raise SystemExit(f"未找到 name={name} 的 MCP（已启用条目数={len(pool)}）")

    if alias:
        for s in pool:
            if str(s.get("alias") or "") == alias:
                return s
        raise SystemExit(f"未找到 alias={alias} 的 MCP（已启用条目数={len(pool)}）")

    if index is not None:
        if index < 0 or index >= len(pool):
            raise SystemExit(f"--index 越界，有效范围 0..{len(pool) - 1}")
        return pool[index]

    if len(pool) == 1:
        return pool[0]

    names = [str(s.get("name") or s.get("alias") or "?") for s in pool]
    raise SystemExit(
        "配置中有多个 MCP，请指定 --name 或 --index。可选: " + ", ".join(names)
    )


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

    if "Authorization" not in headers and token and auth_type in ("api_key", "none", ""):
        headers["Authorization"] = f"Bearer {token}"

    headers.setdefault("Content-Type", "application/json")
    headers.setdefault("Accept", "application/json")
    return headers


def timeout_seconds(service: Dict[str, Any]) -> int:
    advanced = service.get("advanced_config") or {}
    if isinstance(advanced, dict) and advanced.get("timeout") is not None:
        try:
            t = int(advanced["timeout"])
            return t if t > 0 else 30
        except (TypeError, ValueError):
            return 30
    return 30


class McpClient:
    """对齐 agenticorcha-console-service McpProtocolClient / ClawAgent McpHttpClient。"""

    def __init__(self, url: str, headers: Dict[str, str], timeout: int) -> None:
        self.url = url
        self.headers = headers
        self.timeout = timeout
        self._next_id = 1
        self._requests = _requests()

    def initialize(self) -> Dict[str, Any]:
        return self.rpc(
            "initialize",
            {
                "protocolVersion": PROTOCOL_VERSION,
                "capabilities": {},
                "clientInfo": {"name": "mcp-services-client", "version": "1.0"},
            },
        )

    def list_tools(self) -> List[Dict[str, Any]]:
        result = self.rpc("tools/list", {})
        tools = result.get("tools") if isinstance(result, dict) else None
        if not isinstance(tools, list):
            return []
        return [t for t in tools if isinstance(t, dict) and t.get("name")]

    def call_tool(self, name: str, arguments: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        return self.rpc(
            "tools/call",
            {"name": name, "arguments": arguments or {}},
        )

    def rpc(self, method: str, params: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        body = {
            "jsonrpc": "2.0",
            "id": self._next_id,
            "method": method,
            "params": params if params is not None else {},
        }
        self._next_id += 1
        resp = self._requests.post(
            self.url,
            headers=self.headers,
            data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
            timeout=self.timeout,
        )
        if resp.status_code < 200 or resp.status_code >= 300:
            raise SystemExit(f"MCP HTTP {resp.status_code} for {method}: {resp.text[:500]}")
        if not resp.text or not resp.text.strip():
            raise SystemExit(f"MCP 空响应: {method}")
        try:
            root = resp.json()
        except Exception as exc:
            raise SystemExit(f"MCP 响应非 JSON ({method}): {resp.text[:500]}") from exc
        if not isinstance(root, dict):
            raise SystemExit(f"MCP 响应格式错误: {root}")
        if root.get("error") is not None:
            err = root["error"]
            msg = err.get("message") if isinstance(err, dict) else str(err)
            raise SystemExit(f"MCP error: {msg}")
        result = root.get("result")
        return result if isinstance(result, dict) else {}


def extract_content_text(result: Dict[str, Any]) -> str:
    content = result.get("content")
    if not isinstance(content, list) or not content:
        return json.dumps(result, ensure_ascii=False)
    parts: List[str] = []
    for item in content:
        if isinstance(item, dict) and item.get("text"):
            parts.append(str(item["text"]))
    return "\n".join(parts) if parts else json.dumps(result, ensure_ascii=False)


def make_client(service: Dict[str, Any]) -> McpClient:
    url = str(service.get("url") or "").strip()
    if not url:
        raise SystemExit("所选 MCP 缺少 url")
    transport = str(service.get("transport_type") or "").lower()
    if transport and transport not in ("http-streamable", "sse"):
        raise SystemExit(f"不支持的 transport_type: {transport}")
    return McpClient(url, build_headers(service), timeout_seconds(service))


def cmd_list_services(services: List[Dict[str, Any]]) -> int:
    summary = []
    for i, s in enumerate(services):
        summary.append(
            {
                "index": i,
                "id": s.get("id"),
                "alias": s.get("alias"),
                "name": s.get("name"),
                "enabled": s.get("enabled", True),
                "transport_type": s.get("transport_type"),
                "url": s.get("url"),
                "auth_type": s.get("auth_type"),
                "description": s.get("description"),
            }
        )
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


def cmd_tools(service: Dict[str, Any]) -> int:
    client = make_client(service)
    client.initialize()
    tools = client.list_tools()
    out = {
        "alias": service.get("alias"),
        "name": service.get("name"),
        "url": service.get("url"),
        "tools": tools,
    }
    print(json.dumps(out, ensure_ascii=False, indent=2))
    return 0


def cmd_call(service: Dict[str, Any], tool: str, args_json: str) -> int:
    try:
        arguments = json.loads(args_json) if args_json else {}
    except json.JSONDecodeError as exc:
        raise SystemExit(f"--args 不是合法 JSON: {exc}") from exc
    if not isinstance(arguments, dict):
        raise SystemExit('--args 必须是 JSON object，例如 \'{"query":"猪价"}\'')

    client = make_client(service)
    client.initialize()
    result = client.call_tool(tool, arguments)
    text = extract_content_text(result)
    out = {
        "alias": service.get("alias"),
        "tool": tool,
        "isError": bool(result.get("isError")),
        "text": text,
        "raw": result,
    }
    print(json.dumps(out, ensure_ascii=False, indent=2))
    if out["isError"]:
        print("\n----- DATA TEXT -----", file=sys.stderr)
        print(text, file=sys.stderr)
        return 1
    print("\n----- DATA TEXT -----", file=sys.stderr)
    print(text, file=sys.stderr)
    return 0


def build_parser() -> argparse.ArgumentParser:
    shared = argparse.ArgumentParser(add_help=False)
    shared.add_argument("--config", help="mcp_services JSON 文件路径，或 - 表示 stdin")
    shared.add_argument("--config-json", help="内联 mcp_services JSON 字符串")
    shared.add_argument("--name", help="按英文 name 选择服务（推荐）")
    shared.add_argument("--alias", help="按展示别名选择（兼容）")
    shared.add_argument("--index", type=int, help="按数组下标选择服务（过滤 disabled 后）")

    p = argparse.ArgumentParser(
        description="根据 mcp_services 配置直连调用 MCP（initialize / tools/list / tools/call）"
    )
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("list", parents=[shared], help="列出配置中的 MCP 元数据（不发起连接）")
    sub.add_parser("tools", parents=[shared], help="initialize + tools/list")
    s = sub.add_parser("call", parents=[shared], help="initialize + tools/call 取数")
    s.add_argument("--tool", required=True, help="远端工具名")
    s.add_argument("--args", default="{}", help='工具入参 JSON object，默认 {}')
    return p


def main(argv: Optional[list] = None) -> int:
    args = build_parser().parse_args(argv)
    services = load_mcp_services(args.config, args.config_json)

    if args.cmd == "list":
        return cmd_list_services(services)

    service = pick_service(services, args.name, args.alias, args.index)
    if args.cmd == "tools":
        return cmd_tools(service)
    if args.cmd == "call":
        return cmd_call(service, args.tool, args.args)
    return 1


if __name__ == "__main__":
    sys.exit(main())
