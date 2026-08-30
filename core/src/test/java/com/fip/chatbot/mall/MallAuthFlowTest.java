package com.nxin.chatbot.mall;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.mall.client.NewxMemberApiClient;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 商城 /api/ex/ 整体流程集成测试：
 * 1）MallAuthFilter 拦截并调用 newx 认证接口；
 * 2）认证通过后注入用户，调用 ConversationChatChannelController（已收敛 /api/ex/ 路径）；
 * 3）Redis 缓存验证：同一 token 重复请求不重复调 newx 接口。
 */
@SpringBootTest
@AutoConfigureMockMvc
public class MallAuthFlowTest {

    private static final String APP_CODE = "e5a97899c3ffe4ea";
    private static final String TICKET_HEADER = "X-App-Ticket-" + APP_CODE;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NewxMemberApiClient newxMemberApiClient;

    @Test
    void testMallAuthAndWebhookFlow_withRedisCache() throws Exception {
        // 1. 构造请求体（参考 API-聊天对话接口调用文档 示例）
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setSender("");
        Messages messages = new Messages();
        messages.setTitle("你好");
        webhookVo.setMessages(messages);
        webhookVo.setBoId("1673225");
        webhookVo.setCode("dh02026022514150001");
        webhookVo.setType(3);
        webhookVo.setConversationId("");
        webhookVo.setSystemId("100");
        webhookVo.setMsgInput("{\"deepThinking\":0,\"fileUrl\":\"\"}");

        String body = JSON.toJSONString(webhookVo);

        // 2. 使用相同 token 连续请求 2 次，第二次应命中 Redis 缓存，不再调用 newx 接口
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(
                            post("/api/ex/chat/v1/webhooks/rest/webhook")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .header("systemId", "100")
                                    .header("X-App-Code", APP_CODE)
                                    .header("X-App-Timestamp", "1772091278636")
                                    .header("X-App-Sign", "9edfc29fab6df41b151e78eb012c0c85bf6a053a")
                                    .header(TICKET_HEADER, "$2a$10$fimrb8qtp4mVq9MGNZGqTOIXMmgKqWmroBDYfzbYuweKyVKuEdhqO")
                                    .content(body)
                    )
                    // SSE 流式接口，Filter 通过即返回 200
                    .andExpect(status().isOk());
        }

        // 3. newx 认证接口仅被调用 1 次，证明第二次请求来自 Redis 缓存
        MallAuthTestConfig.TestNewxMemberApiClient client =
                (MallAuthTestConfig.TestNewxMemberApiClient) newxMemberApiClient;
        assertEquals(1, client.getCallCount());
    }

    /**
     * 测试专用配置：覆盖 NewxMemberApiClient，返回固定用户并记录调用次数。
     */
    @TestConfiguration
    static class MallAuthTestConfig {

        @Bean
        @Primary
        public NewxMemberApiClient testNewxMemberApiClient() {
            return new TestNewxMemberApiClient();
        }

        static class TestNewxMemberApiClient extends NewxMemberApiClient {
            private int callCount = 0;

            @Override
            @SuppressWarnings("unchecked")
            public Map<String, Object> selMemberByLogin(HttpServletRequest request) {
                callCount++;
                Map<String, Object> memberData = new HashMap<>();
                memberData.put("boId", "110122040115130001");
                memberData.put("loginName", "gtds001");
                memberData.put("userName", "商城用户");
                memberData.put("realName", "商城用户");
                memberData.put("headIcon", "/avatar/test.png");
                return memberData;
            }

            public int getCallCount() {
                return callCount;
            }
        }
    }
}

