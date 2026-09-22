"""Tests for partner chat request mapping, req.json, and SSE adaptation."""

from __future__ import annotations

import json
import unittest
from unittest.mock import MagicMock

from partner_request import (
    AtGeneralSkillInfo,
    GeneralSkillInfo,
    PartnerChatRequest,
    PartnerEnv,
    UserChat,
    build_req_json,
    build_skill_display_name_map,
    extract_dataset_token,
    extract_image_urls,
    is_aicore_model_type,
    is_partner_image_file_type,
    map_partner_chat,
    partner_question_id,
    resolve_aicore_model_name,
    resolve_owned_skills,
    resolve_private_skill_owners,
    resolve_selected_skills,
    skill_logical_name,
    strip_aicore_model_suffix,
    validate_aicore_partner_request,
)
from partner_sse import PartnerSseAdapter, describe_tool_call, describe_tool_result


def _sample_partner_body(**overrides: object) -> PartnerChatRequest:
    payload = {
        "conversation_id": "conv-1",
        "env": {
            "userId": "2411238",
            "enterpriseId": "866472692097073",
            "groupId": "957088881000000",
            "expert_channel": "0",
        },
        "user_chats": [
            {
                "role": "user",
                "content": "first ignored",
                "sourceKey": "old",
                "datasetToken": "old-token",
            },
            {
                "role": "user",
                "content": "hello partner",
                "sourceKey": "ai_brain",
                "datasetToken": "dataset-1",
                "expert_channel": "1",
            },
        ],
        "general_skills_info": [
            {"name": "fast-search", "owner_type": 1, "owner_id": "0"},
            {"name": "my-skill", "owner_type": 2, "owner_id": "241212"},
        ],
        "at_general_skill_info": {"name": "my-skill"},
    }
    payload.update(overrides)
    return PartnerChatRequest.model_validate(payload)


class TestPartnerAicoreMapping(unittest.TestCase):
    def test_is_aicore_model_type(self) -> None:
        self.assertTrue(is_aicore_model_type("2"))
        self.assertTrue(is_aicore_model_type(2))
        self.assertFalse(is_aicore_model_type("1"))
        self.assertFalse(is_aicore_model_type(""))

    def test_strip_aicore_model_suffix(self) -> None:
        self.assertEqual(
            strip_aicore_model_suffix("deepseek-v4-flash-aicore"),
            "deepseek-v4-flash",
        )
        self.assertEqual(
            strip_aicore_model_suffix("deepseek-v4-flash"),
            "deepseek-v4-flash",
        )

    def test_map_partner_chat_aicore_fields(self) -> None:
        body = _sample_partner_body(
            ext_config={"system_id": "20"},
            agent_data={
                "model_type": "2",
                "model_name": "deepseek-v4-flash-aicore",
            },
            feedback_id="trace-123",
        )
        mapped = map_partner_chat(body)
        self.assertTrue(mapped.is_aicore)
        self.assertEqual(mapped.aicore_model_name, "deepseek-v4-flash")
        self.assertEqual(mapped.aicore_system_id, "20")
        self.assertEqual(mapped.aicore_dataset_token, "dataset-1")
        self.assertEqual(mapped.aicore_trace_id, "trace-123")
        self.assertEqual(mapped.aicore_session_id, "conv-1")

    def test_map_partner_chat_aicore_accepts_numeric_model_type_and_system_id(self) -> None:
        body = _sample_partner_body(
            ext_config={"system_id": 20},
            agent_data={
                "model_type": 2,
                "model_name": "deepseek-v4-flash-aicore",
            },
        )
        mapped = map_partner_chat(body)
        self.assertTrue(mapped.is_aicore)
        self.assertEqual(mapped.aicore_system_id, "20")

    def test_map_partner_chat_non_aicore_defaults(self) -> None:
        mapped = map_partner_chat(_sample_partner_body())
        self.assertFalse(mapped.is_aicore)
        self.assertEqual(mapped.aicore_model_name, "")

    def test_validate_aicore_requires_dataset_token(self) -> None:
        body = _sample_partner_body(
            ext_config={"system_id": "20"},
            agent_data={"model_type": "2", "model_name": "deepseek-v4-flash"},
            user_chats=[
                {
                    "role": "user",
                    "content": "hello partner",
                    "datasetToken": "",
                }
            ],
        )
        with self.assertRaisesRegex(ValueError, "datasetToken"):
            validate_aicore_partner_request(body)

    def test_validate_aicore_requires_model_name(self) -> None:
        body = _sample_partner_body(
            ext_config={"system_id": "20"},
            agent_data={"model_type": "2", "model_name": ""},
        )
        with self.assertRaisesRegex(ValueError, "model_name"):
            validate_aicore_partner_request(body)

    def test_validate_aicore_requires_system_id(self) -> None:
        body = _sample_partner_body(
            ext_config={"system_id": ""},
            agent_data={"model_type": "2", "model_name": "deepseek-v4-flash"},
        )
        with self.assertRaisesRegex(ValueError, "system_id"):
            validate_aicore_partner_request(body)

    def test_extract_dataset_token_from_last_chat(self) -> None:
        body = _sample_partner_body()
        self.assertEqual(extract_dataset_token(body.user_chats), "dataset-1")

    def test_resolve_aicore_model_name(self) -> None:
        self.assertEqual(
            resolve_aicore_model_name("deepseek-v4-flash-aicore"),
            "deepseek-v4-flash",
        )


class TestPartnerSkillMapping(unittest.TestCase):
    def test_skill_logical_name_system(self) -> None:
        entry = GeneralSkillInfo(name="fast-search", owner_type=1, owner_id="0")
        self.assertEqual(skill_logical_name(entry), "fast-search")

    def test_skill_logical_name_legacy_owner_type_zero(self) -> None:
        entry = GeneralSkillInfo(name="fast-search", owner_type=0, owner_id="0")
        self.assertEqual(skill_logical_name(entry), "fast-search")

    def test_skill_logical_name_strips_system_prefix(self) -> None:
        entry = GeneralSkillInfo(name="0_fast-search", owner_type=1, owner_id="0")
        self.assertEqual(skill_logical_name(entry), "fast-search")

    def test_skill_logical_name_private(self) -> None:
        entry = GeneralSkillInfo(name="my-skill", owner_type=2, owner_id="241212")
        self.assertEqual(skill_logical_name(entry), "my-skill")

    def test_skill_logical_name_rejects_unknown_owner_type(self) -> None:
        entry = GeneralSkillInfo(name="my-skill", owner_type=9, owner_id="241212")
        with self.assertRaisesRegex(ValueError, "unsupported owner_type"):
            skill_logical_name(entry)

    def test_resolve_owned_skills_returns_logical_names(self) -> None:
        entries = [
            GeneralSkillInfo(name="fast-search", owner_type=1, owner_id="0"),
            GeneralSkillInfo(name="my-skill", owner_type=2, owner_id="241212"),
        ]
        self.assertEqual(
            resolve_owned_skills(entries),
            ["fast-search", "my-skill"],
        )

    def test_resolve_private_skill_owners(self) -> None:
        entries = [
            GeneralSkillInfo(name="fast-search", owner_type=1, owner_id="0"),
            GeneralSkillInfo(name="my-skill", owner_type=2, owner_id="241212"),
        ]
        self.assertEqual(
            resolve_private_skill_owners(entries),
            {"my-skill": "241212"},
        )

    def test_build_skill_display_name_map(self) -> None:
        entries = [
            GeneralSkillInfo(
                name="context-html-report",
                name_cn="生成报告",
                owner_type=1,
                owner_id="0",
            ),
            GeneralSkillInfo(
                name="fast-search",
                name_cn="快速搜索",
                owner_type=1,
                owner_id="0",
            ),
            GeneralSkillInfo(name="no-cn-skill", owner_type=1, owner_id="0"),
        ]
        self.assertEqual(
            build_skill_display_name_map(entries),
            {
                "context-html-report": "[生成报告]",
                "fast-search": "[快速搜索]",
            },
        )

    def test_resolve_owned_skills_only_includes_agent_version(self) -> None:
        entries = [
            GeneralSkillInfo(
                name="dataset-search",
                owner_type=0,
                owner_id="0",
                version_type=1,
            ),
            GeneralSkillInfo(
                name="my-skill",
                owner_type=2,
                owner_id="241212",
                version_type=2,
            ),
        ]
        self.assertEqual(resolve_owned_skills(entries), ["my-skill"])

    def test_resolve_selected_skills_from_logical_name(self) -> None:
        entries = [
            GeneralSkillInfo(name="fast-search", owner_type=1, owner_id="0"),
            GeneralSkillInfo(name="my-skill", owner_type=2, owner_id="241212"),
        ]
        selected = resolve_selected_skills(entries, AtGeneralSkillInfo(name="my-skill"))
        self.assertEqual(selected, ["my-skill"])

    def test_resolve_selected_skills_matches_system_prefix(self) -> None:
        entries = [GeneralSkillInfo(name="0_fast-search", owner_type=1, owner_id="0")]
        selected = resolve_selected_skills(
            entries,
            AtGeneralSkillInfo(name="fast-search"),
        )
        self.assertEqual(selected, ["fast-search"])

    def test_resolve_selected_skills_empty_name(self) -> None:
        entries = [GeneralSkillInfo(name="fast-search", owner_type=1, owner_id="0")]
        self.assertEqual(resolve_selected_skills(entries, AtGeneralSkillInfo(name="")), [])

    def test_map_partner_chat(self) -> None:
        mapped = map_partner_chat(_sample_partner_body())
        self.assertEqual(mapped.user_id, "2411238")
        self.assertEqual(mapped.session_id, "conv-1")
        self.assertEqual(mapped.message, "hello partner")
        self.assertEqual(mapped.image_urls, [])
        self.assertEqual(mapped.owned_skills, ["fast-search", "my-skill"])
        self.assertEqual(mapped.selected_skills, ["my-skill"])
        self.assertEqual(mapped.private_skill_owners, {"my-skill": "241212"})
        self.assertEqual(mapped.role_settings, "")

    def test_map_partner_chat_extracts_role_settings(self) -> None:
        mapped = map_partner_chat(
            _sample_partner_body(
                agent_data={
                    "role_name": "",
                    "role_settings": "牛羊交易-商城交易助手核心定位",
                },
            )
        )
        self.assertEqual(mapped.role_settings, "牛羊交易-商城交易助手核心定位")

    def test_is_partner_image_file_type(self) -> None:
        self.assertTrue(is_partner_image_file_type("png"))
        self.assertTrue(is_partner_image_file_type("PNG"))
        self.assertTrue(is_partner_image_file_type("jpg"))
        self.assertTrue(is_partner_image_file_type("jpeg"))
        self.assertTrue(is_partner_image_file_type("image"))
        self.assertFalse(is_partner_image_file_type("pdf"))
        self.assertFalse(is_partner_image_file_type(""))

    def test_map_partner_chat_extracts_png_file_url(self) -> None:
        mapped = map_partner_chat(
            _sample_partner_body(
                user_chats=[
                    {
                        "role": "user",
                        "content": "请分析这张图片",
                        "fileUrl": "https://file.nxin.com/user/a.png",
                        "fileType": "png",
                    }
                ],
            )
        )
        self.assertEqual(mapped.message, "请分析这张图片")
        self.assertEqual(
            mapped.image_urls,
            ["https://file.nxin.com/user/a.png"],
        )

    def test_map_partner_chat_accepts_image_only_message(self) -> None:
        mapped = map_partner_chat(
            _sample_partner_body(
                user_chats=[
                    {
                        "role": "user",
                        "content": "",
                        "fileUrl": "https://file.nxin.com/user/a.jpg",
                        "fileType": "jpg",
                    }
                ],
            )
        )
        self.assertEqual(mapped.message, "")
        self.assertEqual(
            mapped.image_urls,
            ["https://file.nxin.com/user/a.jpg"],
        )

    def test_map_partner_chat_extracts_image_file_type(self) -> None:
        mapped = map_partner_chat(
            _sample_partner_body(
                user_chats=[
                    {
                        "role": "user",
                        "content": "请分析这张图片",
                        "fileUrl": "https://file.nxin.com/user/a.png",
                        "fileType": "image",
                    }
                ],
            )
        )
        self.assertEqual(mapped.message, "请分析这张图片")
        self.assertEqual(
            mapped.image_urls,
            ["https://file.nxin.com/user/a.png"],
        )

    def test_map_partner_chat_ignores_non_image_file_type(self) -> None:
        mapped = map_partner_chat(
            _sample_partner_body(
                user_chats=[
                    {
                        "role": "user",
                        "content": "请分析附件",
                        "fileUrl": "https://file.nxin.com/user/a.pdf",
                        "fileType": "pdf",
                    }
                ],
            )
        )
        self.assertEqual(mapped.message, "请分析附件")
        self.assertEqual(mapped.image_urls, [])

    def test_extract_image_urls_rejects_invalid_image_url(self) -> None:
        chats = [
            UserChat.model_validate(
                {
                    "content": "x",
                    "fileUrl": "ftp://example.com/a.png",
                    "fileType": "png",
                }
            )
        ]
        with self.assertRaisesRegex(ValueError, "http or https"):
            extract_image_urls(chats)


class TestPartnerReqJson(unittest.TestCase):
    def test_build_req_json_uses_last_chat_and_env(self) -> None:
        body = _sample_partner_body()
        data = build_req_json(body)
        self.assertEqual(
            data,
            {
                "userId": "2411238",
                "enterpriseId": "866472692097073",
                "groupId": "957088881000000",
                "location_info": "",
                "reply_id": "",
                "pigFarmId": "",
                "expert_channel": "1",
                "sourceKey": "ai_brain",
                "datasetToken": "dataset-1",
                "requestParams": {},
                "zsk_knowledge": {"knowledge_base_ids": []},
                "conversation_id": "conv-1",
            },
        )

    def test_build_req_json_passes_zsk_knowledge_through(self) -> None:
        body = _sample_partner_body(
            zsk_knowledge={
                "knowledge_base_ids": [
                    "8b6bfe3e-9346-4453-87e1-6d303ca7651e",
                ],
            },
        )
        data = build_req_json(body)
        self.assertEqual(
            data["zsk_knowledge"],
            {
                "knowledge_base_ids": [
                    "8b6bfe3e-9346-4453-87e1-6d303ca7651e",
                ],
            },
        )

    def test_build_req_json_passes_all_env_fields_through(self) -> None:
        body = _sample_partner_body(
            env={
                "userId": "2411238",
                "enterpriseId": "866472692097073",
                "groupId": "957088881000000",
                "expert_channel": "0",
                "location_info": "Beijing",
                "reply_id": "1282123-1782888963946-680_1",
                "pigFarmId": "2303291656260000076",
                "futureEnvField": "keep-me",
            },
        )
        data = build_req_json(body)
        self.assertNotIn("boId", data)
        self.assertEqual(data["userId"], "2411238")
        self.assertEqual(data["enterpriseId"], "866472692097073")
        self.assertEqual(data["groupId"], "957088881000000")
        self.assertEqual(data["location_info"], "Beijing")
        self.assertEqual(data["reply_id"], "1282123-1782888963946-680_1")
        self.assertEqual(data["pigFarmId"], "2303291656260000076")
        self.assertEqual(data["futureEnvField"], "keep-me")

    def test_build_req_json_passes_zsk_knowledge_extra_fields_through(self) -> None:
        body = _sample_partner_body(
            zsk_knowledge={
                "knowledge_base_ids": [
                    "8b6bfe3e-9346-4453-87e1-6d303ca7651e",
                ],
                "futureKnowledgeField": {"nested": True},
            },
        )
        data = build_req_json(body)
        self.assertEqual(
            data["zsk_knowledge"],
            {
                "knowledge_base_ids": [
                    "8b6bfe3e-9346-4453-87e1-6d303ca7651e",
                ],
                "futureKnowledgeField": {"nested": True},
            },
        )

    def test_build_req_json_passes_request_params_through_unchanged(self) -> None:
        body = _sample_partner_body(
            user_chats=[
                {
                    "role": "user",
                    "content": "ignored",
                    "requestParams": {"query": {"stale": 1}},
                },
                {
                    "role": "user",
                    "content": "hello partner",
                    "requestParams": {
                        "query": {"mock": 1},
                        "body": {"page": 2},
                        "form": {},
                        "header": {
                            "X-App-Code": "e5a97899c3ffe4ea",
                        },
                        "futureSection": {"keep": True},
                    },
                },
            ],
        )
        data = build_req_json(body)
        self.assertEqual(
            data["requestParams"],
            {
                "query": {"mock": 1},
                "body": {"page": 2},
                "form": {},
                "header": {
                    "X-App-Code": "e5a97899c3ffe4ea",
                },
                "futureSection": {"keep": True},
            },
        )


class TestPartnerQuestionId(unittest.TestCase):
    def test_partner_question_id_from_feedback_id(self) -> None:
        feedback_id = (
            "message-round:$1159213695553485:$753,753:$1780992144195"
            "#1787394-1781141475076-877"
        )
        self.assertEqual(
            partner_question_id(feedback_id),
            "1787394-1781141475076-877",
        )


class TestPartnerSseAdapter(unittest.TestCase):
    def setUp(self) -> None:
        self.events: list[dict[str, object]] = []
        self.feedback_id = (
            "message-round:$1159213695553485:$753,753:$1780992144195"
            "#1787394-1781141475076-877"
        )
        self.conversation_id = "message-round:$1159213695553485:$753,753:$1780992144195"
        self.question_id = partner_question_id(self.feedback_id)

        def emit_line(body: dict[str, object]) -> None:
            self.events.append(body)

        self.model_name = "qwen3-max"
        self.adapter = PartnerSseAdapter(
            emit_line,
            feedback_id=self.feedback_id,
            conversation_id=self.conversation_id,
            question_id=self.question_id,
            model_name=self.model_name,
        )

    def test_assistant_and_tool_events_map_to_generating(self) -> None:
        self.adapter.on_internal_event("assistant", "hello")
        self.adapter.on_internal_event("tool_call:execute", '{"command":"ls"}')
        self.adapter.on_internal_event("tool_call:execute", "more args")
        self.adapter.on_internal_event("tool_result:execute", "output")
        self.adapter.finish()

        self.assertEqual(self.events[0]["type"], "start")
        self.assertEqual(self.events[0]["feedback_id"], self.feedback_id)
        self.assertEqual(self.events[0]["question_id"], self.question_id)
        self.assertEqual(self.events[0]["conversation_id"], self.conversation_id)
        self.assertIn("time", self.events[0])

        self.assertEqual(self.events[1]["type"], "generating")
        self.assertEqual(self.events[1]["content"], "hello")
        self.assertEqual(self.events[1]["content_type"], "text")

        self.assertEqual(self.events[2]["type"], "caption")
        self.assertEqual(
            self.events[2]["content"],
            "\n" + describe_tool_call("tool_call:execute"),
        )
        self.assertEqual(self.events[3]["type"], "caption")
        self.assertEqual(
            self.events[3]["content"],
            describe_tool_result("tool_result:execute"),
        )

        self.assertEqual(self.events[-1]["type"], "end")
        self.assertEqual(self.events[-1]["token_total"], {self.model_name: 0})
        self.assertTrue(
            all(
                event["type"] in {"start", "generating", "caption", "token_usage", "end"}
                for event in self.events
            )
        )

    def test_assistant_thinking_wraps_generating_with_think_deeply(self) -> None:
        self.adapter.on_internal_event("assistant_thinking", "step 1")
        self.adapter.on_internal_event("assistant_thinking", " step 2")
        self.adapter.on_internal_event("assistant", "final answer")
        self.adapter.finish()

        generating = [event for event in self.events if event["type"] == "generating"]
        contents = [str(event["content"]) for event in generating]
        self.assertEqual(
            contents,
            [
                "<think_deeply>",
                "step 1",
                " step 2",
                "</think_deeply>",
                "final answer",
            ],
        )

    def test_finish_closes_open_thinking_tag(self) -> None:
        self.adapter.on_internal_event("assistant_thinking", "only thinking")
        self.adapter.finish()

        generating = [event for event in self.events if event["type"] == "generating"]
        contents = [str(event["content"]) for event in generating]
        self.assertEqual(contents, ["<think_deeply>", "only thinking", "</think_deeply>"])

    def test_tool_call_after_newline_terminated_assistant_does_not_duplicate_newline(self) -> None:
        self.adapter.on_internal_event("assistant", "hello\n")
        self.adapter.on_internal_event("tool_call:execute", '{"command":"ls"}')

        self.assertEqual(
            self.events[2]["type"],
            "caption",
        )
        self.assertEqual(
            self.events[2]["content"],
            describe_tool_call("tool_call:execute"),
        )

    def test_write_todos_tool_call_uses_generic_description(self) -> None:
        payload = {
            "todos": [
                {"content": "查询上海天气", "status": "completed"},
                {"content": "查询北京天气", "status": "in_progress"},
            ]
        }
        self.adapter.on_internal_event(
            "tool_call:write_todos",
            json.dumps(payload, ensure_ascii=False),
        )

        self.assertEqual(
            self.events[1]["content"],
            describe_tool_call("tool_call:write_todos"),
        )

    def test_write_todos_tool_result_formats_compact_list(self) -> None:
        self.adapter.on_internal_event(
            "tool_call:write_todos",
            '{"todos": []}',
        )
        self.adapter.on_internal_event(
            "tool_result:write_todos",
            "Updated todo list to [查询上海天气:completed, 查询北京天气:in_progress, 根据天气数据生成HTML报告:pending]",
        )

        self.assertEqual(
            self.events[2]["content"],
            "完成查询上海天气，正在查询北京天气，即将根据天气数据生成HTML报告\n",
        )

    def test_write_todos_tool_result_formats_diff_only(self) -> None:
        self.adapter.on_internal_event(
            "tool_result:write_todos",
            "Updated todo list to [..., upload report:completed]",
        )

        self.assertEqual(self.events[1]["content"], "完成upload report\n")

    def test_write_todos_tool_result_skips_unchanged(self) -> None:
        self.adapter.on_internal_event("tool_result:write_todos", "Todo list unchanged.")

        self.assertEqual([event["type"] for event in self.events], ["start"])

    def test_write_todos_emits_each_round(self) -> None:
        self.adapter.on_internal_event("tool_call:write_todos", "{}")
        self.adapter.on_internal_event(
            "tool_result:write_todos",
            "Updated todo list to [a:in_progress, b:pending]",
        )
        self.adapter.on_internal_event("tool_call:write_todos", "{}")
        self.adapter.on_internal_event(
            "tool_result:write_todos",
            "Updated todo list to [..., a:completed, b:in_progress]",
        )

        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions,
            [
                describe_tool_call("tool_call:write_todos"),
                "正在a，即将b\n",
                describe_tool_call("tool_call:write_todos"),
                "完成a，正在b\n",
            ],
        )

    def test_second_execute_round_emits_captions_again(self) -> None:
        self.adapter.on_internal_event("tool_call:execute", '{"command":"ls"}')
        self.adapter.on_internal_event("tool_result:execute", "line1")
        self.adapter.on_internal_event("tool_result:execute", "line2")
        self.adapter.on_internal_event("tool_call:execute", '{"command":"pwd"}')
        self.adapter.on_internal_event("tool_result:execute", "line3")

        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions,
            [
                describe_tool_call("tool_call:execute"),
                describe_tool_result("tool_result:execute"),
                describe_tool_call("tool_call:execute"),
                describe_tool_result("tool_result:execute"),
            ],
        )

    def test_unknown_tool_uses_chinese_prefix(self) -> None:
        self.assertEqual(
            describe_tool_call("tool_call:custom_tool"),
            "正在调用工具：custom_tool\n",
        )
        self.assertEqual(
            describe_tool_result("tool_result:custom_tool"),
            "工具 custom_tool 已完成\n",
        )

    def test_read_file_skill_path_uses_skill_description(self) -> None:
        payload = '{"file_path": "/app/skills/sales-analysis-skill/skill-meta.json"}'
        self.assertEqual(
            describe_tool_call("tool_call:read_file", payload),
            "正在读取sales-analysis-skill技能信息\n",
        )
        self.assertEqual(
            describe_tool_call(
                "tool_call:read_file",
                "file_path='/app/skills/sales-analysis-skill/skill-meta.json'",
            ),
            "正在读取sales-analysis-skill技能信息\n",
        )
        self.assertEqual(
            describe_tool_result(
                "tool_result:read_file",
                "skill content",
                skill_name="sales-analysis-skill",
            ),
            "sales-analysis-skill技能信息读取完成\n",
        )

    def test_skill_path_uses_bracketed_chinese_name_when_mapped(self) -> None:
        skill_display_names = {"context-html-report": "[生成报告]"}
        payload = '{"file_path": "/app/skills/context-html-report/skill-meta.json"}'
        self.assertEqual(
            describe_tool_call(
                "tool_call:read_file",
                payload,
                skill_display_names=skill_display_names,
            ),
            "正在读取[生成报告]技能信息\n",
        )
        self.assertEqual(
            describe_tool_result(
                "tool_result:read_file",
                "skill content",
                skill_name="context-html-report",
                skill_display_names=skill_display_names,
            ),
            "[生成报告]技能信息读取完成\n",
        )

    def test_execute_skill_path_uses_skill_description(self) -> None:
        payload = (
            '{"command": "python /app/skills/sales-analysis-skill/scripts/query_每月销售.py"}'
        )
        self.assertEqual(
            describe_tool_call("tool_call:execute", payload),
            "正在执行sales-analysis-skill技能\n",
        )
        self.assertEqual(
            describe_tool_result(
                "tool_result:execute",
                "done",
                skill_name="sales-analysis-skill",
            ),
            "sales-analysis-skill技能执行完成\n",
        )

    def test_execute_skill_path_uses_bracketed_chinese_name_when_mapped(self) -> None:
        skill_display_names = {"context-html-report": "[生成报告]"}
        payload = (
            '{"command": "python /app/skills/context-html-report/scripts/run.py"}'
        )
        self.assertEqual(
            describe_tool_call(
                "tool_call:execute",
                payload,
                skill_display_names=skill_display_names,
            ),
            "正在执行[生成报告]技能\n",
        )
        self.assertEqual(
            describe_tool_result(
                "tool_result:execute",
                "done",
                skill_name="context-html-report",
                skill_display_names=skill_display_names,
            ),
            "[生成报告]技能执行完成\n",
        )

    def test_adapter_waits_for_streamed_tool_call_payload(self) -> None:
        self.adapter.on_internal_event("tool_call:read_file", '{"file_path": "')
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(captions, [])

        self.adapter.on_internal_event(
            "tool_call:read_file",
            '/app/skills/sales-analysis-skill/skill-meta.json"}',
        )
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(captions, ["正在读取sales-analysis-skill技能信息\n"])

    def test_adapter_uses_bracketed_chinese_skill_name(self) -> None:
        skill_display_names = {"context-html-report": "[生成报告]"}
        events: list[dict[str, object]] = []

        def emit_line(body: dict[str, object]) -> None:
            events.append(body)

        adapter = PartnerSseAdapter(
            emit_line,
            feedback_id=self.feedback_id,
            conversation_id=self.conversation_id,
            question_id=self.question_id,
            model_name=self.model_name,
            skill_display_names=skill_display_names,
        )
        adapter.on_internal_event(
            "tool_call:read_file",
            '{"file_path": "/app/skills/context-html-report/skill-meta.json"}',
        )
        adapter.on_internal_event("tool_result:read_file", "ok")

        captions = [
            event["content"]
            for event in events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions,
            [
                "正在读取[生成报告]技能信息\n",
                "[生成报告]技能信息读取完成\n",
            ],
        )

    def test_adapter_does_not_emit_partial_skill_name_while_streaming(self) -> None:
        self.adapter.on_internal_event(
            "tool_call:read_file",
            '{"file_path": "/app/skills/context',
        )
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(captions, [])

        self.adapter.on_internal_event(
            "tool_call:read_file",
            '-html-report/SKILL.md"}',
        )
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(captions, ["正在读取context-html-report技能信息\n"])

    def test_adapter_does_not_emit_single_letter_skill_prefix(self) -> None:
        self.adapter.on_internal_event(
            "tool_call:read_file",
            '{"file_path": "/app/skills/g',
        )
        self.assertEqual(
            [event for event in self.events if event.get("type") == "caption"],
            [],
        )

        self.adapter.on_internal_event(
            "tool_call:read_file",
            'enerate-charts/SKILL.md"}',
        )
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(captions, ["正在读取generate-charts技能信息\n"])

    def test_adapter_flushes_tool_call_caption_on_tool_result(self) -> None:
        self.adapter.on_internal_event("tool_call:execute", '{"command": "python ')
        self.adapter.on_internal_event(
            "tool_result:execute",
            "done",
        )

        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions,
            [
                "正在执行任务...\n",
                "任务执行完成\n",
            ],
        )

        self.adapter.on_internal_event(
            "tool_call:execute",
            '{"command": "python /app/skills/sales-analysis-skill/main.py"}',
        )
        self.adapter.on_internal_event("tool_result:execute", "ok")
        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions[-2:],
            [
                "正在执行sales-analysis-skill技能\n",
                "sales-analysis-skill技能执行完成\n",
            ],
        )

    def test_adapter_emits_skill_captions_for_skills_path(self) -> None:
        self.adapter.on_internal_event(
            "tool_call:read_file",
            '{"file_path":"/app/skills/fast-search/SKILL.md"}',
        )
        self.adapter.on_internal_event("tool_result:read_file", "content")

        captions = [
            event["content"]
            for event in self.events
            if event.get("type") == "caption"
        ]
        self.assertEqual(
            captions,
            [
                "正在读取fast-search技能信息\n",
                "fast-search技能信息读取完成\n",
            ],
        )

    def test_token_usage_recorded_on_end(self) -> None:
        self.adapter.on_internal_event("assistant", "hello")
        self.adapter.on_internal_event(
            "token_usage",
            json.dumps(
                {
                    "thread_id": "thread-1",
                    "model": "deepseek-v4-flash",
                    "request": {"total_tokens": 42, "input_tokens": 30, "output_tokens": 12},
                    "session": {"total_tokens": 100},
                },
                ensure_ascii=False,
            ),
        )
        self.adapter.finish()
        self.assertEqual(self.events[-2]["type"], "token_usage")
        self.assertEqual(self.events[-2]["model"], "deepseek-v4-flash")
        self.assertEqual(self.events[-2]["thread_id"], "thread-1")
        self.assertEqual(self.events[-2]["request"]["total_tokens"], 42)
        self.assertEqual(self.events[-2]["session"]["total_tokens"], 100)
        self.assertEqual(self.events[-1]["type"], "end")
        self.assertEqual(self.events[-1]["token_total"], {"deepseek-v4-flash": 42})

    def test_finish_without_content_still_emits_start_and_end(self) -> None:
        self.adapter.finish()
        self.assertEqual([event["type"] for event in self.events], ["start", "end"])

    def test_internal_done_is_dropped(self) -> None:
        self.adapter.on_internal_event("done", "")
        self.adapter.finish()
        self.assertEqual([event["type"] for event in self.events], ["start", "end"])


class TestPartnerSandboxWrite(unittest.TestCase):
    def test_write_partner_req_json(self) -> None:
        from partner_sandbox import write_partner_req_json

        sandbox = MagicMock()
        sandbox.execute.return_value = MagicMock(exit_code=0, output="")
        sandbox.write.return_value = MagicMock(
            error=None,
            path="/tmp/runtime/requests/req.json",
        )

        path = write_partner_req_json(
            sandbox,
            user_id="2411238",
            owned_skills=["fast-search"],
            selected_skills=[],
            req_json='{"userId":"2411238"}',
        )
        self.assertEqual(path, "/tmp/runtime/requests/req.json")
        sandbox.execute.assert_called_once_with(
            "mkdir -p /tmp/runtime/requests",
            stream=False,
        )
        sandbox.write.assert_called_once_with(
            "/tmp/runtime/requests/req.json",
            '{"userId":"2411238"}',
        )


if __name__ == "__main__":
    unittest.main()
