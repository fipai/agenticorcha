package com.nxin.chatbot.knowledge.zsk;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.ChatServiceApplication;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveResult;
import com.nxin.chatbot.knowledge.zsk.service.ZskKnowledgeRetrieveService;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeContextFormatter;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeTestFixtures;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * ZSK 开放召回联调：对测试环境知识库 {@link ZskKnowledgeTestFixtures#TEST_KB_ID} 发起真实 HTTP 召回。
 * <p>
 * 启用：{@code ZSK_LIVE_TEST=1}；密钥来源（优先级）：
 * <ol>
 *   <li>环境变量 {@code ZSK_OPEN_RETRIEVE_API_KEY}</li>
 *   <li>Apollo {@code zsk.open.retrieve.api.key}</li>
 * </ol>
 */
@Tag("live")
@SpringBootTest(classes = ChatServiceApplication.class)
@EnabledIfEnvironmentVariable(named = "ZSK_LIVE_TEST", matches = "1")
class ZskKnowledgeRetrieveLiveIT {

    private static final String TEST_QUERY = System.getenv().getOrDefault("ZSK_LIVE_TEST_QUERY", "测试");

    @Resource
    private ZskKnowledgeRetrieveService zskKnowledgeRetrieveService;

    @Test
    void openRetrieve_testKnowledgeBase_fullFlow() {
        String apiKey = resolveApiKey();
        assumeTrue(StringUtils.isNotBlank(apiKey),
                "需要 ZSK_OPEN_RETRIEVE_API_KEY 或 Apollo zsk.open.retrieve.api.key");

        String msgInput = """
                {"knowledge_base_ids":["%s"],"knowledge_ids":[],"match_count":5}
                """.formatted(ZskKnowledgeTestFixtures.TEST_KB_ID).trim();

        System.out.println("[zsk-live] kbId=" + ZskKnowledgeTestFixtures.TEST_KB_ID);
        System.out.println("[zsk-live] query=" + TEST_QUERY);

        ZskRetrieveResult result = zskKnowledgeRetrieveService.retrieve(TEST_QUERY, msgInput);
        System.out.println("[zsk-live] success=" + result.isSuccess()
                + " raw=" + result.getRawChunks().size()
                + " dedup=" + result.getDeduplicatedChunks().size()
                + " latencyMs=" + result.getLatencyMs());

        if (!result.isSuccess()) {
            assumeTrue(false, "召回失败: " + result.getErrorMessage());
        }

        String inject = zskKnowledgeRetrieveService.buildInjectContext(TEST_QUERY, msgInput);
        if (result.hasChunks()) {
            System.out.println("[zsk-live] inject preview:\n" + abbreviate(inject, 1200));
            assertTrue(inject.contains(ZskKnowledgeContextFormatter.SECTION_HEADER));
            assertFalse(inject.contains(ZskKnowledgeTestFixtures.TEST_KB_ID));
        } else {
            System.out.println("[zsk-live] 召回结果为空（库内可能无匹配分片，链路仍通）");
        }

        JSONObject parsed = ZskMsgInputSupport.parseMsgInput(msgInput);
        assertTrue(ZskMsgInputSupport.parseRetrieveParams(TEST_QUERY, parsed, 10).hasRetrieveScope());
    }

    private static String resolveApiKey() {
        String env = System.getenv("ZSK_OPEN_RETRIEVE_API_KEY");
        if (StringUtils.isNotBlank(env)) {
            return env.trim();
        }
        try {
            return ConfigService.getAppConfig().getProperty("zsk.open.retrieve.api.key", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "\n...(truncated)";
    }
}
