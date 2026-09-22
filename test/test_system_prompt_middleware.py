"""Tests for transient system prompt middleware."""

from __future__ import annotations

import unittest

from langchain.agents.middleware.types import ModelRequest, ModelResponse
from langchain_core.messages import AIMessage, HumanMessage, SystemMessage

from filtered_skills_middleware import FilteredSkillsMiddleware
from system_prompt_middleware import SystemPromptMiddleware, system_prompt_scope


class TestSystemPromptMiddleware(unittest.TestCase):
    def test_appends_language_and_selected_skill_prompt_from_config(self) -> None:
        middleware = SystemPromptMiddleware()
        captured: dict[str, str] = {}

        def handler(request: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = request.system_prompt or ""
            return ModelResponse(result=[])

        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
        )
        middleware.wrap_model_call(
            request,
            handler,
            config={
                "configurable": {
                    "system_prompt_language": "zh-CN",
                    "session_start_prompt_append": "Session started at 2026-06-08T13:00:00+08:00",
                    "selected_skill_prompt_append": "Selected skill docs",
                }
            },
        )

        self.assertIn("Base prompt", captured["system_prompt"])
        self.assertIn("## 文件路径策略", captured["system_prompt"])
        self.assertIn("长期保留的文件时，必须写入 /workspace", captured["system_prompt"])
        self.assertIn("临时脚本、中间产物、缓存或可丢弃文件必须写入 /tmp", captured["system_prompt"])
        self.assertIn("不要使用 /report.json", captured["system_prompt"])
        self.assertIn("## 表格文件读法", captured["system_prompt"])
        self.assertIn("第 1 行常常是查询元数据", captured["system_prompt"])
        self.assertIn("一整段 JSON", captured["system_prompt"])
        self.assertIn("必须整行跳过", captured["system_prompt"])
        self.assertIn("Session started at 2026-06-08T13:00:00+08:00", captured["system_prompt"])
        self.assertIn("Selected skill docs", captured["system_prompt"])
        self.assertIn("## 回复语言", captured["system_prompt"])
        self.assertIn("面向用户可见的文字均须使用中文", captured["system_prompt"])
        self.assertIn("### 用语通俗化", captured["system_prompt"])
        self.assertIn("Python → 代码", captured["system_prompt"])
        self.assertIn("csv.DictReader → 读取表格字典", captured["system_prompt"])
        self.assertIn("## 输出格式", captured["system_prompt"])
        self.assertIn("必须逐行核对并完整输出所有结果", captured["system_prompt"])
        self.assertIn("不得因数量少、数值小、占比低或看似不重要而省略", captured["system_prompt"])
        self.assertIn("明细数据量过大或获取结果已被截断", captured["system_prompt"])
        self.assertIn("询问用户需要何种汇总数据", captured["system_prompt"])
        self.assertIn("除非用户明确要求，否则不要使用 Markdown 围栏代码块", captured["system_prompt"])
        self.assertIn("不要在会话中直接输出 HTML", captured["system_prompt"])
        self.assertLess(
            captured["system_prompt"].index("## 文件路径策略"),
            captured["system_prompt"].index("## 表格文件读法"),
        )
        self.assertLess(
            captured["system_prompt"].index("## 表格文件读法"),
            captured["system_prompt"].index("Selected skill docs"),
        )
        self.assertLess(
            captured["system_prompt"].index("Selected skill docs"),
            captured["system_prompt"].index("Session started at 2026-06-08T13:00:00+08:00"),
        )
        self.assertLess(
            captured["system_prompt"].index("Session started at 2026-06-08T13:00:00+08:00"),
            captured["system_prompt"].index("## 回复语言"),
        )
        self.assertLess(
            captured["system_prompt"].index("## 回复语言"),
            captured["system_prompt"].index("## 输出格式"),
        )

    def test_contextvar_fallback(self) -> None:
        middleware = SystemPromptMiddleware()
        captured: dict[str, str] = {}

        def handler(request: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = request.system_prompt or ""
            return ModelResponse(result=[])

        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
        )
        with system_prompt_scope(
            language="zh-CN",
            selected_skill_prompt_append="Scoped selected docs",
            session_start_prompt_append="Scoped session start",
        ):
            middleware.wrap_model_call(request, handler)

        self.assertIn("Scoped session start", captured["system_prompt"])
        self.assertIn("Scoped selected docs", captured["system_prompt"])
        self.assertIn("## 回复语言", captured["system_prompt"])
        self.assertLess(
            captured["system_prompt"].index("Scoped selected docs"),
            captured["system_prompt"].index("Scoped session start"),
        )
        self.assertLess(
            captured["system_prompt"].index("Scoped session start"),
            captured["system_prompt"].index("## 回复语言"),
        )

    def test_preserves_skills_section_when_agent_role_settings_present(self) -> None:
        class DummyBackend:
            pass

        skills_middleware = FilteredSkillsMiddleware(
            backend=DummyBackend(),
            sources=["/app/skills/"],
        )
        system_middleware = SystemPromptMiddleware()
        captured: dict[str, str] = {}

        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
            state={
                "messages": [],
                "skills_metadata": [
                    {
                        "name": "fast-search",
                        "description": "快速搜索技能",
                        "path": "/app/skills/fast-search/SKILL.md",
                        "allowed_tools": None,
                        "metadata": {},
                    }
                ],
            },
        )

        def final_handler(req: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = req.system_prompt or ""
            return ModelResponse(result=[])

        def system_handler(req: ModelRequest) -> ModelResponse:
            return system_middleware.wrap_model_call(
                req,
                final_handler,
                config={
                    "configurable": {
                        "agent_role_settings": "牛羊交易-商城交易助手核心定位",
                        "system_prompt_language": "zh-CN",
                    }
                },
            )

        skills_middleware.wrap_model_call(request, system_handler)

        system_prompt = captured["system_prompt"]
        self.assertIn("牛羊交易-商城交易助手核心定位", system_prompt)
        self.assertNotIn("Base prompt", system_prompt)
        self.assertIn("## 技能系统", system_prompt)
        self.assertIn("fast-search", system_prompt)
        self.assertIn("快速搜索技能", system_prompt)
        self.assertLess(
            system_prompt.find("牛羊交易-商城交易助手核心定位"),
            system_prompt.find("## 技能系统"),
        )

    def test_replaces_base_prompt_when_agent_role_settings_present(self) -> None:
        middleware = SystemPromptMiddleware()
        captured: dict[str, str] = {}

        def handler(request: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = request.system_prompt or ""
            return ModelResponse(result=[])

        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
        )
        middleware.wrap_model_call(
            request,
            handler,
            config={
                "configurable": {
                    "agent_role_settings": "牛羊交易-商城交易助手核心定位",
                    "system_prompt_language": "zh-CN",
                }
            },
        )

        self.assertIn("牛羊交易-商城交易助手核心定位", captured["system_prompt"])
        self.assertNotIn("Base prompt", captured["system_prompt"])
        self.assertIn("## 回复语言", captured["system_prompt"])

    def test_before_agent_persists_selected_skill_union(self) -> None:
        middleware = SystemPromptMiddleware()

        update = middleware.before_agent(
            {"messages": [], "injected_selected_skills": ["fast-search"]},
            runtime=None,  # type: ignore[arg-type]
            config={
                "configurable": {
                    "selected_skills": ["fast-search", "weather"],
                }
            },
        )

        self.assertEqual(
            update,
            {"injected_selected_skills": ["fast-search", "weather"]},
        )

    def test_before_agent_does_not_remove_unselected_skills(self) -> None:
        middleware = SystemPromptMiddleware()

        update = middleware.before_agent(
            {"messages": [], "injected_selected_skills": ["fast-search", "weather"]},
            runtime=None,  # type: ignore[arg-type]
            config={"configurable": {"selected_skills": ["fast-search"]}},
        )

        self.assertIsNone(update)

    def test_after_model_accumulates_deepseek_cache_usage(self) -> None:
        middleware = SystemPromptMiddleware()
        message = AIMessage(
            content="ok",
            id="run-1",
            response_metadata={
                "token_usage": {
                    "prompt_tokens": 100,
                    "completion_tokens": 20,
                    "total_tokens": 120,
                    "prompt_cache_hit_tokens": 80,
                    "prompt_cache_miss_tokens": 20,
                }
            },
        )

        update = middleware.after_model(
            {"messages": [message]},
            runtime=None,  # type: ignore[arg-type]
        )

        self.assertIsNotNone(update)
        self.assertEqual(update["token_usage"]["input_tokens"], 100)  # type: ignore[index]
        self.assertEqual(update["token_usage"]["output_tokens"], 20)  # type: ignore[index]
        self.assertEqual(update["token_usage"]["cache_hit_tokens"], 80)  # type: ignore[index]
        self.assertEqual(update["token_usage"]["cache_miss_tokens"], 20)  # type: ignore[index]
        self.assertEqual(update["token_usage_message_ids"], ["run-1"])  # type: ignore[index]

    def test_system_prompt_middleware_runs_after_skills_middleware(self) -> None:
        class DummyBackend:
            pass

        skills_middleware = FilteredSkillsMiddleware(
            backend=DummyBackend(),
            sources=["/app/skills/"],
        )
        system_middleware = SystemPromptMiddleware()
        captured: dict[str, str] = {}

        request = ModelRequest(
            model=object(),  # type: ignore[arg-type]
            messages=[HumanMessage(content="hi")],
            system_message=SystemMessage(content="Base prompt"),
            state={
                "messages": [],
                "skills_metadata": [
                    {
                        "name": "generate-charts-skills",
                        "description": "画图技能",
                        "path": "/app/skills/generate-charts-skills/SKILL.md",
                        "allowed_tools": None,
                        "metadata": {},
                    }
                ],
            },
        )

        def final_handler(req: ModelRequest) -> ModelResponse:
            captured["system_prompt"] = req.system_prompt or ""
            return ModelResponse(result=[])

        def system_handler(req: ModelRequest) -> ModelResponse:
            return system_middleware.wrap_model_call(
                req,
                final_handler,
                config={
                    "configurable": {
                        "system_prompt_language": "zh-CN",
                        "selected_skill_prompt_append": "## 已选技能上下文\n\nSelected docs",
                    }
                },
            )

        skills_middleware.wrap_model_call(request, system_handler)

        system_prompt = captured["system_prompt"]
        self.assertLess(
            system_prompt.find("## 技能系统"),
            system_prompt.find("## 文件路径策略"),
        )
        self.assertLess(
            system_prompt.find("## 文件路径策略"),
            system_prompt.find("## 表格文件读法"),
        )
        self.assertLess(
            system_prompt.find("## 技能系统"),
            system_prompt.find("## 已选技能上下文"),
        )
        self.assertLess(
            system_prompt.find("## 已选技能上下文"),
            system_prompt.find("## 回复语言"),
        )


if __name__ == "__main__":
    unittest.main()
