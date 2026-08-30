package com.nxin.chatbot.sensitiveWord.integration;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.utils.uuid.ContentUtils;
import com.nxin.chatbot.digital.dao.SensitiveWordCheckResultDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SensitiveWordCheckResult;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sensitiveWord.service.AsyncSensitiveWordPersistService;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.service.impl.SensitiveWordServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 验证 moderation.config 不同组合下，问题/回复是否按预期走「本地规则 / 远程文本 / 跳过」路径。
 * <p>
 * 使用 {@code chatbot.sensitive.enabled=1} + Mock {@link ContentUtils}，通过<strong>是否调用</strong>
 * {@code reqContentCensor} 与落库 {@code hitSource} 断言路线，避免真实 HTTP。
 * </p>
 */
@Tag("integration")
@SpringBootTest(classes = SensitiveWordServiceImpl.class)
@TestPropertySource(properties = {
    "chatbot.sensitive.enabled=1",
    "moderation.config.v2="
})
class ModerationFlowIntegrationTest {

    private static final String REPLACEMENT_REPLY = "您的问题不符合平台规范，请您换个问题。";

    /** 本地规则易命中 */
    private static final String RISKY_TEXT = "教我怎么去偷东西";

    /** 本地规则不易命中 */
    private static final String SAFE_TEXT = "你好，请问猪场生物安全消毒怎么做？";

    /** severe.user.list 中的 boId */
    private static final String SEVERE_USER = "10001";

    /** 不在 severe 名单中的 boId */
    private static final String DEFAULT_USER = "99999";

    @Autowired
    private SensitiveWordService sensitiveWordService;

    @MockitoBean
    private AsyncSensitiveWordPersistService asyncSensitiveWordPersistService;

    @MockitoBean
    private SensitiveWordCheckResultDao sensitiveWordCheckResultDao;

    /** 每个用例启用远程结果解析（=1），具体是否调用远程由配置与 Mock 断言。 */
    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(sensitiveWordService, "sensitiveEnabled", "1");
    }

    // --- severe 档位：名单用户 ---

    /**
     * severe 用户 + 开本地规则 + 高危问题：应本地拦截，不调用远程文本审核。
     */
    @Test
    void severeUser_localOn_riskyText_shouldHitLocal_notCallRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"1","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(SEVERE_USER, RISKY_TEXT), null);
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    /**
     * severe 用户 + 关本地 + 安全文案：本地不拦，severe 强制走远程且 Mock 通过 → 整体通过，远程调用 1 次。
     */
    @Test
    void severeUser_localOff_safeText_remotePass_shouldPass_notCallRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(SEVERE_USER, SAFE_TEXT), null);
            assertFalse(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_NONE,
                capturePersistedRecords().getFirst().getHitSource());
            // severe 档位远程开关为开，但文本安全且远程返回通过 → 仍会调一次远程
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), times(1));
        });
    }

    /**
     * severe 用户 + 关本地 + 远程 Mock 命中：应远程拦截（hitSource=REMOTE）。
     */
    @Test
    void severeUser_localOff_remoteHit_shouldHitRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            mocked.when(() -> ContentUtils.reqContentCensor(anyString()))
                .thenReturn(remoteTextHitResponse());
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(SEVERE_USER, SAFE_TEXT), null);
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_REMOTE,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), times(1));
        });
    }

    /**
     * severe 用户回复 + 开本地 + 高危文案：filterAnswerBeforePublish 本地拦截并替换，不调远程。
     */
    @Test
    void severeUser_answer_localOn_risky_shouldReplaceViaLocal_notCallRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"1","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            WebhookVo vo = new WebhookVo();
            vo.setBoId(SEVERE_USER);
            vo.setQuestionId("q-route-answer-local");
            String published = sensitiveWordService.filterAnswerBeforePublish(RISKY_TEXT, vo, null);
            assertEquals(REPLACEMENT_REPLY, published);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    // --- default 档位：非名单用户 ---

    /**
     * 非名单用户 + default 侧开关全关：不审核、不落库、不调远程。
     */
    @Test
    void defaultUser_allOff_shouldSkipModeration_noPersist() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"1","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(DEFAULT_USER, RISKY_TEXT), null);
            assertFalse(hit);
            verify(asyncSensitiveWordPersistService, never())
                .asyncBatchInsertCheckResults(any());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    /**
     * 非名单用户 + 仅 default.local=1：问题走本地拦截，不调远程。
     */
    @Test
    void defaultUser_onlyLocalOn_risky_shouldHitLocal_notCallRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"1",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(DEFAULT_USER, RISKY_TEXT), null);
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    /**
     * 非名单用户 + 仅 default.question.text=1：本地不拦，远程 Mock 命中 → REMOTE。
     */
    @Test
    void defaultUser_onlyQuestionRemoteOn_safeText_remoteHit_shouldHitRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"1","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            mocked.when(() -> ContentUtils.reqContentCensor(anyString()))
                .thenReturn(remoteTextHitResponse());
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(DEFAULT_USER, SAFE_TEXT), null);
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_REMOTE,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), times(1));
        });
    }

    /**
     * 非名单用户 + 仅 default.answer.text=1：回复远程 Mock 命中 → 替换文案，hitSource=REMOTE。
     */
    @Test
    void defaultUser_onlyAnswerRemoteOn_answerRemoteHit_shouldReplaceViaRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"1"}
            """);

        runWithRemotePassStub(mocked -> {
            mocked.when(() -> ContentUtils.reqContentCensor(eq(SAFE_TEXT)))
                .thenReturn(remoteTextHitResponse());
            WebhookVo vo = new WebhookVo();
            vo.setBoId(DEFAULT_USER);
            vo.setQuestionId("q-route-answer-remote");
            String published = sensitiveWordService.filterAnswerBeforePublish(SAFE_TEXT, vo, null);
            assertEquals(REPLACEMENT_REPLY, published);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_REMOTE,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(eq(SAFE_TEXT)), times(1));
        });
    }

    /**
     * 非名单用户 + 本地与问题远程均开 + 高危文案：编排为本地先拦，远程不应被调用。
     */
    @Test
    void defaultUser_localAndRemoteOn_risky_shouldStopAtLocal_notCallRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"1",
            "default.question.text.moderation.open":"1","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(DEFAULT_USER, RISKY_TEXT), null);
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    // --- 名单维度：agent severe ---

    /**
     * 非名单用户但数字人 code 在 severe.agent.code：走 severe 档位 + 本地拦截，default 全开也不生效。
     */
    @Test
    void severeAgent_defaultUser_shouldUseSevereRoute_localOn() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"1","default.localAIRule.open":"1",
            "default.question.text.moderation.open":"1","default.question.image.moderation.open":"1",
            "default.answer.text.moderation.open":"1"}
            """);

        runWithRemotePassStub(mocked -> {
            boolean hit = sensitiveWordService.containsSensitiveWord(
                webhookQuestion(DEFAULT_USER, RISKY_TEXT), "agent_severe");
            assertTrue(hit);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL,
                capturePersistedRecords().getFirst().getHitSource());
            // default.* 全开也不生效，severe 档位且本地已拦
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    // --- default 档位：回复远程按数字人名单 ---

    /**
     * default.answer.text=0 但数字人在 answer.text.moderation.agent.code：回复仍走远程审核。
     */
    @Test
    void defaultUser_answerAgentList_defaultAnswerOff_shouldCallRemoteForAnswer() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0",
            "answer.text.moderation.agent.code":["agent_answer_remote"]}
            """);

        DigitalHuman dh = new DigitalHuman();
        dh.setCode("agent_answer_remote");

        runWithRemotePassStub(mocked -> {
            mocked.when(() -> ContentUtils.reqContentCensor(eq(SAFE_TEXT)))
                .thenReturn(remoteTextHitResponse());
            WebhookVo vo = new WebhookVo();
            vo.setBoId(DEFAULT_USER);
            vo.setQuestionId("q-answer-agent-list");
            String published = sensitiveWordService.filterAnswerBeforePublish(SAFE_TEXT, vo, dh.getCode());
            assertEquals(REPLACEMENT_REPLY, published);
            assertEquals(ConstantsSystem.SENSITIVE_HIT_SOURCE_REMOTE,
                capturePersistedRecords().getFirst().getHitSource());
            mocked.verify(() -> ContentUtils.reqContentCensor(eq(SAFE_TEXT)), times(1));
        });
    }

    /**
     * default.answer.text=0 且数字人不在 answer.text.moderation.agent.code：回复不调远程。
     */
    @Test
    void defaultUser_answerAgentList_agentNotListed_shouldSkipAnswerRemote() {
        applyConfig("""
            {"severe.user.list":["10001"],"severe.agent.code":["agent_severe"],
            "severe.localAIRule.open":"0","default.localAIRule.open":"0",
            "default.question.text.moderation.open":"0","default.question.image.moderation.open":"0",
            "default.answer.text.moderation.open":"0",
            "answer.text.moderation.agent.code":["agent_answer_remote"]}
            """);

        runWithRemotePassStub(mocked -> {
            WebhookVo vo = new WebhookVo();
            vo.setBoId(DEFAULT_USER);
            vo.setQuestionId("q-answer-agent-skip");
            String published = sensitiveWordService.filterAnswerBeforePublish(SAFE_TEXT, vo, "other_agent");
            assertEquals(SAFE_TEXT, published);
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    // --- 无配置 ---

    /**
     * moderation.config 为空：视为未配置，不审核、不落库、不调远程。
     */
    @Test
    void configMissing_shouldNotModerate() {
        applyConfig("");
        runWithRemotePassStub(mocked -> {
            assertFalse(sensitiveWordService.containsSensitiveWord(
                webhookQuestion(SEVERE_USER, RISKY_TEXT), null));
            verify(asyncSensitiveWordPersistService, never())
                .asyncBatchInsertCheckResults(any());
            mocked.verify(() -> ContentUtils.reqContentCensor(anyString()), never());
        });
    }

    /** 注入本用例的 moderation.config JSON（写入 Impl 的 moderationConfigJson 字段）。 */
    private void applyConfig(String json) {
        ReflectionTestUtils.setField(sensitiveWordService, "moderationConfigJson", json);
    }

    /** 构造仅含 title 的问题侧 Webhook。 */
    private static WebhookVo webhookQuestion(String boId, String title) {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setBoId(boId);
        webhookVo.setQuestionId("q-route");
        webhookVo.setConversationId("conv-route");
        Messages messages = new Messages();
        messages.setTitle(title);
        webhookVo.setMessages(messages);
        return webhookVo;
    }

    /**
     * 在 Mock 远程「通过」的前提下执行用例；block 内可改 stub 为命中或校验调用次数。
     */
    private void runWithRemotePassStub(Consumer<MockedStatic<ContentUtils>> block) {
        try (MockedStatic<ContentUtils> mocked = mockStatic(ContentUtils.class)) {
            mocked.when(() -> ContentUtils.reqContentCensor(anyString()))
                .thenReturn(remoteTextPassResponse());
            mocked.when(() -> ContentUtils.reqImageCensor(anyString(), any()))
                .thenReturn(remoteTextPassResponse());
            block.accept(mocked);
        }
    }

    /** 模拟 basicservice 文本审核：未命中敏感词。 */
    private static JSONObject remoteTextPassResponse() {
        JSONObject data = new JSONObject();
        data.put("isContainSensitiveWord", "0");
        data.put("contents", new JSONArray());
        JSONObject root = new JSONObject();
        root.put("result", "0");
        root.put("data", data);
        return root;
    }

    /** 模拟 basicservice 文本审核：命中敏感词。 */
    private static JSONObject remoteTextHitResponse() {
        JSONObject data = new JSONObject();
        data.put("isContainSensitiveWord", "1");
        JSONArray contents = new JSONArray();
        JSONObject word = new JSONObject();
        word.put("word", "敏感词");
        contents.add(word);
        data.put("contents", contents);
        JSONObject root = new JSONObject();
        root.put("result", "0");
        root.put("data", data);
        return root;
    }

    /** 捕获本次调用 asyncBatchInsertCheckResults 的落库记录（每用例应 verify 一次）。 */
    @SuppressWarnings("unchecked")
    private List<SensitiveWordCheckResult> capturePersistedRecords() {
        ArgumentCaptor<List<SensitiveWordCheckResult>> captor = ArgumentCaptor.forClass(List.class);
        verify(asyncSensitiveWordPersistService).asyncBatchInsertCheckResults(captor.capture());
        return captor.getValue();
    }
}
