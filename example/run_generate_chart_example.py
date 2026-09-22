"""Agent example: generate a chart using generate-charts-skills in the sandbox.

Prerequisites:
1. Local sandbox running at http://localhost:44772 (or set SANDBOX_BASE_URL)
2. Local skills under ./skills/ (discovered from host, not sandbox)
3. Local LLM configured via env vars (see local_model.py)
4. pip install langchain-openai

Usage:
    export LOCAL_MODEL_BASE_URL=http://localhost:8000/v1
    export LOCAL_MODEL_NAME=your-model-name
    export LOCAL_MODEL_API_KEY=not-needed
    export AGENT_STREAM_DEBUG=1   # optional verbose logs
    .venv-cursor/bin/python run_generate_chart_example.py
"""

from __future__ import annotations

import asyncio
import sys

from agent_factory import create_sandbox_agent
from agent_stream import stream_agent
from shared.stream_log import StreamLog, debug_enabled

PROMPT = """请根据 generate-charts-skills 技能，画一张折线图：
- X 轴：1月、2月、3月、4月、5月、6月
- Y 轴：380, 385, 392, 388, 395, 402
- 标题：母猪存栏变化趋势
"""

# Per-event log size limit. -1 keeps full output; e.g. 500 truncates read_file results.
MAX_OUTPUT_CHARS = 500


async def main() -> int:
    is_debug = debug_enabled()
    stream_log = StreamLog(debug=is_debug)
    agent, sandbox = create_sandbox_agent(
        stream_output=True,
        stream_log=stream_log,
        sandbox_envs={"https_proxy":"", "http_proxy":"", "HTTPS_PROXY":"", "HTTP_PROXY":""},
    )

    print("Running agent task: generate chart via generate-charts-skills", flush=True)
    exit_code = await stream_agent(
        agent,
        PROMPT,
        log=stream_log,
        live_execute_output=True,
        max_output_chars=MAX_OUTPUT_CHARS if not is_debug else -1,
        sandbox=sandbox,
        debug=is_debug,
    )
    if exit_code != 0:
        print("\nAborted: sandbox unavailable.", flush=True)
        return exit_code
    print("\nDone.", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
