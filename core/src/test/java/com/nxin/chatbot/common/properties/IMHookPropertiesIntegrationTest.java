package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

/**
 * {@link IMHookProperties#sendIMHookCallback} 集成测试。
 * <p>
 * 不走 Mock，注入真实 Bean，会 HTTP 调用 im-hook
 * {@code /api/internal/v1/chatbot/account/message-callback}。
 * <p>
 * 本地联调：去掉类上的 {@link Disabled}，确认 im-hook 已启动且下方常量与环境一致后单独运行。
 */
@SpringBootTest(classes = IMHookProperties.class)
@Disabled("联调测试：依赖 im-hook 服务与 OpenIM 链路，默认不参与 CI")
class IMHookPropertiesIntegrationTest {

    /**
     * im-hook 服务地址（需与 {@link IMHookProperties#sendIMHookCallback} 中实际请求地址一致）。
     */
    private static final String IM_HOOK_HOST = "http://10.100.27.24:8080";

    /** 用户 im userId（messageRound 中 fromUser，也是 AI 回复的 recvId） */
    private static final String USER_RECV_ID = "12556800001680";
    /** 公众号 businessId（notification_account 表需有记录） */
    private static final String ACCOUNT_ID = "218";
    /** 公众号 jid，与智农通轮次 key 格式一致 */
    private static final String ACCOUNT_JID = "2148464300358194";

    @Resource
    private IMHookProperties imHookProperties;

    /**
     * 前置检查：im-hook 回调接口是否可达且返回 code=0。
     */
    @Test
    void callbackEndpoint_shouldReturnCodeZero() {
        ReplyData replyData = buildReplyData();
        String url = buildCallbackUrl();
        String response = HttpClientService.doPostJson(url, null, JSONObject.toJSONString(replyData), 5L);
        Assertions.assertNotNull(response, "im-hook 响应为空，请检查服务是否启动: " + url);

        JSONObject jsonObject = JSON.parseObject(response);
        Assertions.assertNotNull(jsonObject, "im-hook 响应非 JSON: " + response);
        Assertions.assertEquals(0, jsonObject.getIntValue(Constants.CODE),
                () -> "im-hook 业务失败, response=" + response);
    }

    /**
     * 完整链路：chatbot -> im-hook 数字人消息回调。
     */
    @Test
    void sendIMHookCallback_shouldDeliverReplyToImHook() {
        ReplyData replyData = buildReplyData();
        imHookProperties.setHost(IM_HOOK_HOST);

        Assertions.assertDoesNotThrow(() -> imHookProperties.sendIMHookCallback(replyData),
                "sendIMHookCallback 不应抛出异常，请查看 im-hook 与 OpenIM 侧日志");
    }

    private static ReplyData buildReplyData() {
        String questionId = "integration-" + UUID.randomUUID();
        ReplyData replyData = new ReplyData();
        replyData.setText("IM-HOOK 集成测试回复-" + System.currentTimeMillis());
        replyData.setType("reply");
        replyData.setMessageRound(buildMessageRound());
        replyData.setQuestionId(questionId);
        replyData.setAppId(1);
        return replyData;
    }

    /**
     * 轮次格式：{@code message-round:$fromUser:$accountId,accountJid:$timestamp}
     */
    private static String buildMessageRound() {
        return "message-round:$" + USER_RECV_ID + ":$" + ACCOUNT_ID + "," + ACCOUNT_JID
                + ":$" + System.currentTimeMillis();
    }

    private String buildCallbackUrl() {
        imHookProperties.setHost(IM_HOOK_HOST);
        return IM_HOOK_HOST.replaceAll("/$", "") + IMHookProperties.MESSAGE_CALLBACK_PATH;
    }
}
