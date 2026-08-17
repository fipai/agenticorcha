"""
FIPAI Gateway 测试页面 - Gradio UI

使用方法:
    cd /Users/wangsheng/fipai-gateway
    pip install gradio
    python -m gateway.test_ui

然后访问 http://localhost:7860
"""
from __future__ import annotations
import gradio as gr
import httpx
import json
import logging
from typing import Optional

# ============== 配置 ==============

GATEWAY_BASE = "http://127.0.0.1:8000"
TIMEOUT = 60.0

logger = logging.getLogger(__name__)
logging.basicConfig(level=logging.INFO)


# ============== 底层调用 ==============

def call_gateway(endpoint: str, payload: dict = None, method: str = "POST") -> dict:
    """调用 gateway API"""
    url = f"{GATEWAY_BASE}{endpoint}"
    try:
        with httpx.Client(timeout=TIMEOUT) as client:
            if method == "GET":
                r = client.get(url, params=payload)
            else:
                r = client.post(url, json=payload)
            r.raise_for_status()
            return {"status": "success", "data": r.json()}
    except httpx.HTTPStatusError as e:
        return {"status": "error", "error": f"HTTP {e.response.status_code}: {e.response.text[:300]}"}
    except Exception as e:
        return {"status": "error", "error": str(e)}


# ============== Gateway 测试函数 ==============

def test_route_explain(message: str) -> str:
    """测试路由解释"""
    result = call_gateway("/api/v1/route/explain/", {"message": message}, method="GET")
    if result["status"] == "error":
        return f"❌ 错误: {result['error']}"

    data = result["data"]
    lines = [
        f"**消息**: {message}",
        f"",
        f"**路由决策**: `{data.get('decision', 'unknown')}`",
        f"**消息长度**: {data.get('message_length', 0)}",
    ]

    matched = data.get("matched_rules", [])
    if matched:
        lines.append(f"**匹配规则** ({len(matched)} 条):")
        for rule in matched:
            lines.append(f"  - `{rule['name']}` → `{rule['channel']}` (优先级 {rule['priority']})")
    else:
        lines.append("**匹配规则**: 无（走默认 direct_llm）")

    if data.get("force_channel"):
        lines.append(f"**强制通道**: `{data['force_channel']}`")

    return "\n".join(lines)


def test_auto_chat(message: str, session_id: str, channel_hint: str) -> str:
    """自动路由聊天"""
    payload = {
        "message": message,
        "session_id": session_id or None,
        "channel_hint": channel_hint if channel_hint != "auto" else "auto",
    }
    result = call_gateway("/api/v1/chat/", payload)
    return format_chat_result(result, "自动路由")


def test_channel1(message: str, session_id: str, model: str, temperature: float) -> str:
    """通道一：直接 LLM"""
    payload = {
        "message": message,
        "session_id": session_id or None,
        "model": model or None,
        "temperature": temperature,
    }
    result = call_gateway("/api/v1/channels/direct_llm/", payload)
    return format_chat_result(result, "通道一 (direct_llm)")


def test_channel2(message: str, session_id: str) -> str:
    """通道二：单智能体 + 技能"""
    payload = {
        "message": message,
        "session_id": session_id or None,
    }
    result = call_gateway("/api/v1/channels/single_agent/", payload)
    return format_chat_result(result, "通道二 (single_agent)")


def test_channel3(message: str, session_id: str, user_id: str, tenant_id: str) -> str:
    """通道三：多智能体"""
    payload = {
        "message": message,
        "session_id": session_id or None,
        "user_id": user_id or None,
        "tenant_id": tenant_id or None,
    }
    result = call_gateway("/api/v1/channels/multi_agent/", payload)
    return format_chat_result(result, "通道三 (multi_agent → RuntimeEngine)")


def format_chat_result(result: dict, label: str) -> str:
    """格式化聊天结果"""
    if result["status"] == "error":
        return f"❌ 错误:\n{result['error']}"

    data = result["data"]
    channel = data.get("channel", "?")
    content = data.get("content", "")
    error = data.get("error")
    metadata = data.get("metadata", {})

    lines = [
        f"**{label}**",
        f"",
        f"**实际通道**: `{channel}`",
        f"",
    ]

    if error:
        lines.append(f"❌ **错误**: {error}")
    else:
        lines.append(f"**回复**:\n{content}")

    if metadata:
        lines.append(f"")
        lines.append(f"**元数据**:")
        for k, v in metadata.items():
            if v and k != "fipai_response":
                lines.append(f"  - {k}: `{v}`")

        if "fipai_response" in metadata:
            fr = metadata["fipai_response"]
            lines.append(f"  - fipai_response.success: `{fr.get('success')}`")
            lines.append(f"  - fipai_response.loops: `{fr.get('loops')}`")

    return "\n".join(lines)


def test_health() -> str:
    """健康检查"""
    result = call_gateway("/api/v1/health/", method="GET")
    if result["status"] == "error":
        return f"❌ Gateway 无法访问: {result['error']}\n\n请确保 Gateway 运行在 {GATEWAY_BASE}"

    data = result["data"]
    lines = [
        f"**Gateway 健康检查**",
        f"",
        f"**状态**: ✅ OK" if data.get("status") == "ok" else f"**状态**: ❌ {data.get('status')}",
        f"**服务**: {data.get('service')}",
        f"",
        f"**通道状态**:",
    ]

    channels = data.get("channels", {})
    for name, health in channels.items():
        status = "✅" if health else "❌"
        lines.append(f"  {status} `{name}`: {'健康' if health else '不可用'}")

    return "\n".join(lines)


def test_list_channels() -> str:
    """列出所有通道"""
    result = call_gateway("/api/v1/channels/", method="GET")
    if result["status"] == "error":
        return f"❌ 错误: {result['error']}"

    data = result["data"]
    channels = data.get("channels", [])
    lines = [f"**可用通道** ({len(channels)} 条):", ""]
    for ch in channels:
        status = "✅" if ch.get("health") else "❌"
        lines.append(f"  {status} `{ch['name']}`")
    return "\n".join(lines)


def test_list_skills() -> str:
    """列出所有技能"""
    result = call_gateway("/api/v1/skills/", method="GET")
    if result["status"] == "error":
        return f"❌ 错误: {result['error']}"

    data = result["data"]
    skills = data.get("skills", [])
    lines = [f"**技能列表** ({len(skills)} 条):", ""]
    for s in skills:
        lines.append(f"  - `{s['name']}`: {s.get('description', '')}")
        if s.get("keywords"):
            lines.append(f"    关键词: {', '.join(s['keywords'])}")
    return "\n".join(lines)


def test_list_workflows() -> str:
    """列出所有工作流"""
    result = call_gateway("/api/v1/workflows/", method="GET")
    if result["status"] == "error":
        return f"❌ 错误: {result['error']}"

    data = result["data"]
    workflows = data.get("workflows", [])
    lines = [f"**工作流列表** ({len(workflows)} 条):", ""]
    for wf in workflows:
        lines.append(f"  - `{wf['workflow_id']}`: {wf.get('description', '')}")
        steps = wf.get("steps", [])
        if steps:
            lines.append(f"    步骤: {' → '.join(s['skill_name'] for s in steps)}")
    return "\n".join(lines)


# ============== 测试用例 ==============

TEST_CASES = {
    "通道一 (direct_llm) - 简单问答": [
        ("你好", None, "auto"),
        ("什么是光合作用？", None, "auto"),
        ("今天天气怎么样？", None, "auto"),
        ("再见", None, "auto"),
    ],
    "通道一 (direct_llm) - 强制指定": [
        ("复杂任务分析", None, "direct_llm"),
    ],
    "通道二 (single_agent) - 技能调用": [
        ("帮我搜索最新的AI新闻", None, "auto"),
        ("计算 123 * 456", None, "auto"),
        ("北京今天天气", None, "auto"),
        ("请搜索：Python教程", None, "auto"),
    ],
    "通道二 (single_agent) - 工作流": [
        ("帮我搜索并总结最新AI新闻", None, "auto"),
        ("搜索并计算我的投资回报", None, "auto"),
    ],
    "通道三 (multi_agent) - 多智能体": [
        ("帮我分析一下今年的AI发展趋势", None, "auto"),
        ("我需要规划一个产品上线任务", None, "auto"),
        ("帮我拆解这个项目的技术难点", None, "auto"),
        ("讨论一下远程办公的优缺点", None, "auto"),
    ],
    "通道三 (multi_agent) - 强制指定": [
        ("你好", None, "multi_agent"),
    ],
    "路由边界测试": [
        ("分析", None, "auto"),           # 短消息含"分析"关键词 → channel3
        ("帮我搜索", None, "auto"),       # 中等长度 + 搜索 → channel2
        ("hi", None, "auto"),             # 超短 → channel1
        ("搜索并分析量子计算最新进展", None, "auto"),  # 长消息 + 分析 + 搜索
    ],
}


def run_test_case(case_name: str, case_tuple: tuple) -> str:
    """运行单个测试用例"""
    message, session_id, channel_hint = case_tuple
    payload = {
        "message": message,
        "session_id": session_id,
        "channel_hint": channel_hint,
    }
    result = call_gateway("/api/v1/chat/", payload)
    data = result.get("data", {})
    channel = data.get("channel", "?")
    error = data.get("error")
    content = data.get("content", "")[:100] if data.get("content") else ""

    status = "❌" if error else "✅"
    return f"{status} `{channel}` | {message[:30]}..." if len(message) > 30 else f"{status} `{channel}` | {message}"


def run_all_tests(category: str) -> str:
    """运行某个分类的所有测试"""
    if category not in TEST_CASES:
        return "未知分类"

    lines = [f"## {category}", ""]
    cases = TEST_CASES[category]
    for i, case in enumerate(cases):
        result = run_test_case(f"{category} #{i+1}", case)
        lines.append(result)
    return "\n".join(lines)


# ============== 构建 Gradio 界面 ==============

def build_ui():
    with gr.Blocks(
        title="FIPAI Gateway 测试工具",
        theme=gr.themes.Soft(),
    ) as demo:
        gr.Markdown("# FIPAI Gateway 测试工具")
        gr.Markdown(f"Gateway 地址: `{GATEWAY_BASE}`")

        with gr.Tabs():
            # ============== Tab 1: 路由测试 ==============
            with gr.TabItem("🔀 路由测试"):
                gr.Markdown("### 路由解释 - 看看消息会走哪个通道")
                with gr.Row():
                    route_message = gr.Textbox(label="消息", placeholder="输入要测试的消息...", lines=2)
                route_btn = gr.Button("🔍 分析路由", variant="primary")
                route_output = gr.Markdown(label="路由结果")

                route_btn.click(
                    fn=test_route_explain,
                    inputs=[route_message],
                    outputs=[route_output],
                )

                gr.Markdown("---")
                gr.Markdown("### 快速测试用例")
                gr.Markdown("点击按钮查看该消息会走哪个通道")

                for category, cases in TEST_CASES.items():
                    gr.Markdown(f"**{category}**")
                    with gr.Row():
                        for message, session_id, channel_hint in cases[:2]:  # 每类只显示2个
                            display = message[:25] + "..." if len(message) > 25 else message
                            btn = gr.Button(display, size="sm")
                            output = gr.Markdown()
                            btn.click(
                                fn=test_route_explain,
                                inputs=[gr.State(value=message)],
                                outputs=[output],
                            )

            # ============== Tab 2: 通道测试 ==============
            with gr.TabItem("📡 通道测试"):
                with gr.Row():
                    with gr.Column():
                        gr.Markdown("### 通道一: 直接 LLM")
                        ch1_message = gr.Textbox(label="消息", placeholder="输入消息...", lines=2)
                        with gr.Row():
                            ch1_session = gr.Textbox(label="session_id", value="test_session")
                            ch1_model = gr.Textbox(label="model", value="gpt-4o-mini")
                            ch1_temp = gr.Slider(0.0, 2.0, value=0.7, step=0.1, label="temperature")
                        ch1_btn = gr.Button("🚀 发送", variant="primary")
                        ch1_output = gr.Markdown()

                        ch1_btn.click(
                            fn=test_channel1,
                            inputs=[ch1_message, ch1_session, ch1_model, ch1_temp],
                            outputs=[ch1_output],
                        )

                    with gr.Column():
                        gr.Markdown("### 通道二: 单智能体 + 技能")
                        ch2_message = gr.Textbox(label="消息", placeholder="输入消息...", lines=2)
                        ch2_session = gr.Textbox(label="session_id", value="test_session")
                        ch2_btn = gr.Button("🚀 发送", variant="primary")
                        ch2_output = gr.Markdown()

                        ch2_btn.click(
                            fn=test_channel2,
                            inputs=[ch2_message, ch2_session],
                            outputs=[ch2_output],
                        )

                    with gr.Column():
                        gr.Markdown("### 通道三: 多智能体")
                        ch3_message = gr.Textbox(label="消息", placeholder="输入消息...", lines=2)
                        with gr.Row():
                            ch3_session = gr.Textbox(label="session_id", value="test_session")
                            ch3_user = gr.Textbox(label="user_id", value="123")
                            ch3_tenant = gr.Textbox(label="tenant_id", value="1")
                        ch3_btn = gr.Button("🚀 发送", variant="primary")
                        ch3_output = gr.Markdown()

                        ch3_btn.click(
                            fn=test_channel3,
                            inputs=[ch3_message, ch3_session, ch3_user, ch3_tenant],
                            outputs=[ch3_output],
                        )

            # ============== Tab 3: 自动路由 ==============
            with gr.TabItem("🎯 自动路由聊天"):
                gr.Markdown("### 自动路由 - 让 Gateway 自动选择通道")
                chat_message = gr.Textbox(label="消息", placeholder="输入消息...", lines=3)
                with gr.Row():
                    chat_session = gr.Textbox(label="session_id", value="test_session")
                    chat_hint = gr.Dropdown(
                        ["auto", "direct_llm", "single_agent", "multi_agent"],
                        value="auto",
                        label="channel_hint (留空=auto)"
                    )
                chat_btn = gr.Button("💬 发送", variant="primary", size="lg")
                chat_output = gr.Markdown()

                chat_btn.click(
                    fn=test_auto_chat,
                    inputs=[chat_message, chat_session, chat_hint],
                    outputs=[chat_output],
                )

            # ============== Tab 4: 批量测试 ==============
            with gr.TabItem("🧪 批量测试"):
                gr.Markdown("### 批量测试 - 一键测试所有用例")
                gr.Markdown("点击分类按钮，运行该分类下的所有测试用例")

                test_categories = list(TEST_CASES.keys())
                test_btns = []
                for cat in test_categories:
                    btn = gr.Button(f"▶️ {cat}", size="sm")
                    output = gr.Markdown()
                    test_btns.append((btn, cat, output))

                gr.Markdown("---")
                gr.Markdown("### 全量测试报告")
                all_test_btn = gr.Button("🚀 运行所有测试", variant="primary", size="lg")
                all_test_output = gr.JSON()

                def run_all():
                    report = {}
                    for cat in test_categories:
                        report[cat] = []
                        for message, session_id, channel_hint in TEST_CASES[cat]:
                            result = call_gateway("/api/v1/chat/", {
                                "message": message,
                                "session_id": session_id,
                                "channel_hint": channel_hint,
                            })
                            data = result.get("data", {})
                            report[cat].append({
                                "message": message[:50],
                                "channel": data.get("channel"),
                                "error": data.get("error"),
                            })
                    return report

                all_test_btn.click(
                    fn=run_all,
                    inputs=[],
                    outputs=[all_test_output],
                )

                for btn, cat, output in test_btns:
                    def make_runner(cat):
                        def runner():
                            return run_all_tests(cat)
                        return runner
                    btn.click(
                        fn=make_runner(cat),
                        inputs=[],
                        outputs=[output],
                    )

            # ============== Tab 5: 状态查看 ==============
            with gr.TabItem("📊 状态查看"):
                gr.Markdown("### Gateway 状态")
                health_btn = gr.Button("🔍 检查健康状态", variant="primary")
                health_output = gr.Markdown()
                health_btn.click(fn=test_health, inputs=[], outputs=[health_output])

                gr.Markdown("### 可用通道")
                channels_btn = gr.Button("📡 列出通道", variant="secondary")
                channels_output = gr.Markdown()
                channels_btn.click(fn=test_list_channels, inputs=[], outputs=[channels_output])

                gr.Markdown("### 可用技能")
                skills_btn = gr.Button("🛠️ 列出技能", variant="secondary")
                skills_output = gr.Markdown()
                skills_btn.click(fn=test_list_skills, inputs=[], outputs=[skills_output])

                gr.Markdown("### 可用工作流")
                workflows_btn = gr.Button("⚙️ 列出工作流", variant="secondary")
                workflows_output = gr.Markdown()
                workflows_btn.click(fn=test_list_workflows, inputs=[], outputs=[workflows_output])

        gr.Markdown("---")
        gr.Markdown("### 启动 Gateway")
        gr.Markdown(f"""
        如果 Gateway 未运行，请先启动：

        ```bash
        cd /Users/wangsheng/fipai-gateway
        source venv/bin/activate
        python -m gateway.main
        ```

        然后访问 http://localhost:8000/docs 查看 API 文档
        """)

    return demo


if __name__ == "__main__":
    print("=" * 60)
    print("FIPAI Gateway 测试工具")
    print("=" * 60)
    print(f"Gateway: {GATEWAY_BASE}")
    print()
    print("正在启动 Gradio...")
    demo = build_ui()
    demo.launch(
        server_name="127.0.0.1",
        server_port=7860,
        share=False,
    )
