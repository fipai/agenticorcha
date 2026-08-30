package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * im-hook 客户端（OpenIM 数字人消息回调，替代智农通 {@code /account/v5/digitalPeopleMessage/callback}）。
 * <p>路径固定，仅 {@code im-hook.host} 由 Apollo 按环境配置。</p>
 */
@Component
@ConfigurationProperties(prefix = "im-hook")
@Data
@Slf4j
public class IMHookProperties {

    /** 数字人异步回调 */
    public static final String MESSAGE_CALLBACK_PATH = "/api/internal/v1/chatbot/account/message-callback";

    /** openIm ImDeliveryCommand 投递 */
    public static final String IM_DELIVERY_PATH = "/api/internal/v1/chatbot/account/im-delivery";

    private static final long HTTP_TIMEOUT_SECONDS = 5L;

    /**
     * im-hook 服务域名（Apollo：im-hook.host）
     */
    private String host;

    /**
     * 数字人消息回调（OpenIM 链路）。
     */
    public void sendIMHookCallback(ReplyData replyData) {
        if (replyData == null) {
            log.error("【IM-HOOK消息回调】replyData 为空");
            return;
        }
        if (StringUtils.isBlank(host)) {
            log.error("【IM-HOOK消息回调】配置不完整, host 为空");
            return;
        }
        long start = System.currentTimeMillis();
        String url = buildUrl(MESSAGE_CALLBACK_PATH);
        String requestBody = JSONObject.toJSONString(replyData);
        log.info("【IM-HOOK消息回调】开始, type={}, messageRound={}, questionId={}, url={}",
                replyData.getType(), replyData.getMessageRound(), replyData.getQuestionId(), url);
        try {
            String response = HttpClientService.doPostJson(url, null, requestBody, HTTP_TIMEOUT_SECONDS);
            long elapsed = System.currentTimeMillis() - start;
            handleResponse(response, replyData, url, elapsed);
        } catch (RuntimeException e) {
            long elapsed = System.currentTimeMillis() - start;
            log.error("【IM-HOOK消息回调】请求异常, elapsedMs={}, url={}, messageRound={}, questionId={}",
                    elapsed, url, replyData.getMessageRound(), replyData.getQuestionId(), e);
        }
    }

    private void handleResponse(String response, ReplyData replyData, String url, long elapsed) {
        if (response == null) {
            log.error("【IM-HOOK消息回调】响应为空, elapsedMs={}, url={}, messageRound={}, questionId={}",
                    elapsed, url, replyData.getMessageRound(), replyData.getQuestionId());
            return;
        }
        JSONObject jsonObject = JSON.parseObject(response);
        if (jsonObject != null && jsonObject.getIntValue(Constants.CODE) == 0) {
            log.info("【IM-HOOK消息回调】成功, type={}, elapsedMs={}, url={}, messageRound={}, questionId={}",
                    replyData.getType(), elapsed, url, replyData.getMessageRound(), replyData.getQuestionId());
            return;
        }
        log.error("【IM-HOOK消息回调】业务失败, elapsedMs={}, url={}, messageRound={}, questionId={}, response={}",
                elapsed, url, replyData.getMessageRound(), replyData.getQuestionId(), response);
    }

    /**
     * openIm 统一 IM 投递（ImDeliveryCommand）。
     */
    public void sendImDeliveryCommand(com.nxin.chatbot.conversation.openim.ImDeliveryCommand command) {
        if (command == null) {
            log.error("【IM-HOOK投递】ImDeliveryCommand 为空");
            return;
        }
        if (StringUtils.isBlank(host)) {
            log.error("【IM-HOOK投递】配置不完整, host 为空");
            return;
        }
        long start = System.currentTimeMillis();
        String url = buildUrl(IM_DELIVERY_PATH);
        String requestBody = JSONObject.toJSONString(command);
        log.info("【IM-HOOK投递】开始, bizType={}, bizId={}, url={}", command.getBizType(), command.getBizId(), url);
        try {
            String response = HttpClientService.doPostJson(url, null, requestBody, HTTP_TIMEOUT_SECONDS);
            long elapsed = System.currentTimeMillis() - start;
            JSONObject jsonObject = response != null ? JSON.parseObject(response) : null;
            if (jsonObject != null && jsonObject.getIntValue(Constants.CODE) == 0) {
                log.info("【IM-HOOK投递】成功, elapsedMs={}, bizId={}", elapsed, command.getBizId());
            } else {
                log.error("【IM-HOOK投递】业务失败, elapsedMs={}, response={}", elapsed, response);
            }
        } catch (RuntimeException e) {
            log.error("【IM-HOOK投递】请求异常, bizId={}", command.getBizId(), e);
        }
    }

    private String buildUrl(String path) {
        String base = host.endsWith("/") ? host.substring(0, host.length() - 1) : host;
        return base + path;
    }
}
