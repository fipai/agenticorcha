"""Tests for localized agent base system prompt."""

from __future__ import annotations

import os
import unittest
from unittest import mock

import deepagents.graph as graph_module

from agent_identity import (
    AGENT_IDENTITY_ENV,
    apply_agent_identity_prompt,
    build_base_agent_prompt,
    is_customized_base_agent_prompt,
    original_base_agent_prompt,
    resolve_base_agent_prompt,
)


class TestAgentIdentity(unittest.TestCase):
    def tearDown(self) -> None:
        graph_module.BASE_AGENT_PROMPT = original_base_agent_prompt()

    def test_build_base_agent_prompt_uses_identity_name(self) -> None:
        prompt = build_base_agent_prompt("小腾助手")
        self.assertTrue(
            prompt.startswith(
                "你是小腾助手。你会以技能和工具调用的方式帮助用户完成任务。"
            )
        )
        self.assertIn("## 核心行为", prompt)
        self.assertNotIn("deep agent", prompt.lower())

    def test_build_base_agent_prompt_uses_role_settings_when_env_missing(self) -> None:
        custom = "牛羊交易-商城交易助手核心定位"
        env = os.environ.copy()
        env.pop(AGENT_IDENTITY_ENV, None)
        with mock.patch.dict(os.environ, env, clear=True):
            prompt = build_base_agent_prompt("ignored", role_settings=custom)
        self.assertEqual(prompt, custom)

    def test_build_base_agent_prompt_prefers_role_settings_over_env(self) -> None:
        custom = "牛羊交易-商城交易助手核心定位"
        with mock.patch.dict(os.environ, {AGENT_IDENTITY_ENV: "编排助手"}, clear=False):
            prompt = build_base_agent_prompt("ignored", role_settings=custom)
        self.assertEqual(prompt, custom)

    def test_resolve_base_agent_prompt_prefers_role_settings_over_env(self) -> None:
        custom = "自定义角色设定"
        with mock.patch.dict(os.environ, {AGENT_IDENTITY_ENV: "编排助手"}, clear=False):
            prompt = resolve_base_agent_prompt(role_settings=custom)
        self.assertEqual(prompt, custom)

    def test_resolve_base_agent_prompt_uses_role_settings_when_env_missing(self) -> None:
        custom = "自定义角色设定"
        env = os.environ.copy()
        env.pop(AGENT_IDENTITY_ENV, None)
        with mock.patch.dict(os.environ, env, clear=True):
            prompt = resolve_base_agent_prompt(role_settings=custom)
        self.assertEqual(prompt, custom)

    def test_resolve_base_agent_prompt_uses_env_identity_when_role_settings_missing(
        self,
    ) -> None:
        with mock.patch.dict(os.environ, {AGENT_IDENTITY_ENV: "编排助手"}, clear=False):
            prompt = resolve_base_agent_prompt()
        self.assertTrue(
            prompt.startswith(
                "你是编排助手。你会以技能和工具调用的方式帮助用户完成任务。"
            )
        )

    def test_apply_agent_identity_prompt_patches_graph_module(self) -> None:
        with mock.patch.dict(os.environ, {AGENT_IDENTITY_ENV: "编排助手"}, clear=False):
            identity = apply_agent_identity_prompt()
        self.assertEqual(identity, "编排助手")
        self.assertTrue(
            graph_module.BASE_AGENT_PROMPT.startswith(
                "你是编排助手。你会以技能和工具调用的方式帮助用户完成任务。"
            )
        )
        self.assertTrue(is_customized_base_agent_prompt(graph_module.BASE_AGENT_PROMPT))

    def test_apply_agent_identity_prompt_uses_default_when_env_missing(self) -> None:
        env = os.environ.copy()
        env.pop(AGENT_IDENTITY_ENV, None)
        with mock.patch.dict(os.environ, env, clear=True):
            apply_agent_identity_prompt()
        self.assertTrue(
            graph_module.BASE_AGENT_PROMPT.startswith(
                "你是智能助手。你会以技能和工具调用的方式帮助用户完成任务。"
            )
        )


if __name__ == "__main__":
    unittest.main()
