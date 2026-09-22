"""Agent example: write a Python hello-world script in the sandbox and run it.

Prerequisites:
1. Local sandbox running at http://localhost:44772
2. Local LLM configured via env vars (see local_model.py)
3. pip install langchain-openai

Usage:
    export LOCAL_MODEL_BASE_URL=http://localhost:8000/v1
    export LOCAL_MODEL_NAME=your-model-name
    export LOCAL_MODEL_API_KEY=not-needed
    export AGENT_STREAM_DEBUG=1   # optional verbose logs
    .venv-cursor/bin/python run_hello_world_example.py
"""

from __future__ import annotations

import asyncio
import os
import sys

from agent_stream import stream_agent
from deepagents import create_deep_agent
from local_command_sandbox import LocalCommandSandbox
from local_model import create_local_model
from shared.stream_log import StreamLog, debug_enabled

PROMPT = """在沙盒中完成以下任务：
1. 创建 Python 脚本 /tmp/hello.py，内容为：print("Hello, World!")
2. 使用 python3 执行 /tmp/hello.py
3. 告诉我脚本内容和命令执行输出
"""


async def main() -> int:
    is_debug = debug_enabled()
    stream_log = StreamLog(debug=is_debug)
    backend = LocalCommandSandbox(
        base_url="http://localhost:44772",
        access_token=os.environ.get("SANDBOX_ACCESS_TOKEN", "dev"),
        stream_output=True,
        stream_log=stream_log,
    )
    agent = create_deep_agent(
        model=create_local_model(),
        backend=backend,
    )

    print("Running agent task: create and execute /tmp/hello.py", flush=True)
    exit_code = await stream_agent(
        agent,
        PROMPT,
        log=stream_log,
        live_execute_output=True,
        sandbox=backend,
        debug=is_debug,
    )
    if exit_code != 0:
        print("\nAborted: sandbox unavailable.", flush=True)
        return exit_code
    print("\nDone.", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
