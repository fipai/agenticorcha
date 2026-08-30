package com.nxin.chatbot.engram;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.engram.client.EngramClient;
import com.nxin.chatbot.engram.config.EngramProperties;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 生产 Engram 联调（默认跳过 CI）。
 * <p>
 * 运行：{@code gradle :core:test --tests EngramLiveIntegrationTest -Dengram.live.it=true}
 * <p>
 * 可选环境变量：{@code ENGRAM_BASE_URL}、{@code ENGRAM_TEST_DATASET_TOKEN}（覆盖 JSON 内 JWT）。
 */
@Disabled("联调测试：依赖生产 Engram，默认不参与 CI；去掉 @Disabled 或 -Dengram.live.it=true 后手工运行")
class EngramLiveIntegrationTest {

    private EngramClient engramClient;
    private String authorization;

    @BeforeEach
    void setUp() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("engram.live.it"),
            "跳过：需 -Dengram.live.it=true");

        EngramProperties properties = new EngramProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(System.getenv().getOrDefault("ENGRAM_BASE_URL", "https://engram.nxin.com"));
        engramClient = new EngramClient(properties);

        String token = System.getenv("ENGRAM_TEST_DATASET_TOKEN");
        if (token == null || token.isBlank()) {
            token = loadMsgInput().getString("datasetToken");
        }
        Assumptions.assumeTrue(token != null && !token.isBlank(), "缺少 datasetToken");
        String trimmed = token.trim();
        authorization = trimmed.regionMatches(true, 0, "Bearer ", 0, 7) ? trimmed : "Bearer " + trimmed;
    }

    @Test
    void getSoul_returnsJson() throws Exception {
        JSONObject soul = engramClient.getSoul(authorization);
        assertNotNull(soul);
    }

    @Test
    void recall_returnsInjectedText() throws Exception {
        String injected = engramClient.recall(authorization, "测试 recall", 3);
        assertNotNull(injected);
    }

    private static JSONObject loadMsgInput() throws Exception {
        try (InputStream in = EngramLiveIntegrationTest.class
            .getResourceAsStream("/engram/engram-live-it-msg-input.json")) {
            if (in == null) {
                return new JSONObject();
            }
            return JSONObject.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
