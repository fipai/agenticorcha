package com.nxin.chatbot.clawagent.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.clawagent.service.ClawAgentService;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.llm.openclaw.client.ClawAgentRunClient;
import com.nxin.chatbot.llm.openclaw.support.OpenClawBusinessContextBuilder;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;

@Service
@Slf4j
public class ClawAgentServiceImpl implements ClawAgentService {

    private static final String RUNTIME_ENABLED_KEY = "openclaw.runtime.enabled";
    private static final String RUNTIME_JSON_URL_KEY = "openclaw.runtime.json-url";

    private static final String CLAWAGENT_API_BASE_URL_KEY = "clawagent.api.base-url";
    private static final String CLAWAGENT_TENANT_KEY = "clawagent.tenant";
    private static final String CLAWAGENT_AGENT_ID_KEY = "clawagent.agent-id";
    private static final String CLAWAGENT_WAIT_TIMEOUT_SEC_KEY = "clawagent.wait-timeout-sec";

    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private ClawAgentRunClient clawAgentRunClient;

    @Override
    public void streamChat(
            AbstractChannel channel,
            WebhookVo webhookVo,
            DigitalHuman digitalHuman,
            BotChannel botChannel
    ) {
        pushRuntimeBusinessEnv(webhookVo);
        String clawBase = resolveBaseUrl(botChannel.getHost());
        String tenant = ConfigService.getAppConfig().getProperty(CLAWAGENT_TENANT_KEY, "acme");
        String agentId = ConfigService.getAppConfig().getProperty(
                CLAWAGENT_AGENT_ID_KEY,
                botChannel.getModelName() == null || botChannel.getModelName().isBlank() ? "default-bot" : botChannel.getModelName()
        );
        String sessionKey = resolveSessionId(webhookVo);
        String message = resolveUserMessage(webhookVo);
        JSONObject env = OpenClawBusinessContextBuilder.toRunEnv(webhookVo);
        int waitTimeoutSec = ConfigService.getAppConfig().getIntProperty(CLAWAGENT_WAIT_TIMEOUT_SEC_KEY, 120);

        log.info(
                "[clawagent] 提交 Run: questionId={}, tenant={}, agentId={}, envKeys={}",
                webhookVo.getQuestionId(),
                tenant,
                agentId,
                env.keySet()
        );

        StringBuilder fullContent = new StringBuilder();
        try {
            String runId = clawAgentRunClient.submitRun(
                    clawBase,
                    tenant,
                    webhookVo.getBoId(),
                    agentId,
                    sessionKey,
                    message,
                    env
            );
            clawAgentRunClient.streamAssistantDeltas(
                    clawBase,
                    tenant,
                    webhookVo.getBoId(),
                    runId,
                    delta -> {
                        fullContent.append(delta);
                        clawAgentBypassStep(channel, webhookVo, digitalHuman, CallbackType.GENERATING, ContentType.TEXT.getCode(), delta, 0);
                    },
                    () -> { }
            );
            if (fullContent.isEmpty()) {
                String reply = clawAgentRunClient.waitForReply(
                        clawBase,
                        tenant,
                        webhookVo.getBoId(),
                        runId,
                        waitTimeoutSec
                );
                if (reply != null && !reply.isBlank()) {
                    fullContent.append(reply);
                }
            }
            finishReply(channel, webhookVo, digitalHuman, fullContent.toString());
            log.info(
                    "[clawagent] 对话完成: questionId={}, runId={}, replyBytes={}",
                    webhookVo.getQuestionId(),
                    runId,
                    fullContent.length()
            );
        } catch (Exception e) {
            log.error(
                    "[clawagent] 流式请求异常: questionId={}, msg={}",
                    webhookVo.getQuestionId(),
                    e.getMessage(),
                    e
            );
            channel.runNextFinish(webhookVo, AbstractChannel.ERROR_CONTENT, SSEChannel.getChannel(webhookVo.getSseChannel()), digitalHuman);
        }
    }

    private String resolveBaseUrl(String botChannelHost) {
        String configured = ConfigService.getAppConfig().getProperty(CLAWAGENT_API_BASE_URL_KEY, "");
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        return botChannelHost;
    }

    private static String resolveSessionId(WebhookVo webhookVo) {
        String conversationId = webhookVo.getConversationId();
        if (conversationId == null || conversationId.isBlank()) {
            throw new IllegalArgumentException("conversationId must not be blank");
        }
        return conversationId;
    }

    private static String resolveUserMessage(WebhookVo webhookVo) {
        Messages msg = webhookVo.getMessages();
        if (msg == null || msg.getTitle() == null || msg.getTitle().isBlank()) {
            return "（空消息）";
        }
        return msg.getTitle().trim();
    }

    private void finishReply(AbstractChannel channel, WebhookVo webhookVo, DigitalHuman digitalHuman, String fullContent) {
        clawAgentBypassStep(channel, webhookVo, digitalHuman, CallbackType.END, ContentType.TEXT.getCode(), null, 0);
        clawAgentBypassStep(channel, webhookVo, digitalHuman, CallbackType.REPLY, ContentType.MARKDOWN.getCode(), fullContent, 0);
        clawAgentBypassStep(channel, webhookVo, digitalHuman, CallbackType.FINISH, ContentType.TEXT.getCode(), null, 200);
        chatMessageService.asyncUpdateReplyToChatMessageHistory(
                webhookVo,
                fullContent,
                ContentType.MARKDOWN.getCode(),
                null,
                new JSONObject()
        );
    }

    private void pushRuntimeBusinessEnv(WebhookVo webhookVo) {
        if (!ConfigService.getAppConfig().getBooleanProperty(RUNTIME_ENABLED_KEY, false)) {
            return;
        }
        String url = ConfigService.getAppConfig().getProperty(RUNTIME_JSON_URL_KEY, "http://10.100.22.23:8079/runtime/json");
        if (url == null || url.isBlank()) {
            log.warn("[clawagent] runtime 下发已开启但 json-url 为空, key={}", RUNTIME_JSON_URL_KEY);
            return;
        }
        url = url.trim();
        JSONObject body = new JSONObject();
        String boId = webhookVo.getBoId();
        body.put("userId", boId == null ? "" : boId);
        body.put("sessionId", resolveSessionId(webhookVo));
        body.put("ttlSeconds", 200);
        body.put("payload", OpenClawBusinessContextBuilder.build(webhookVo));
        try {
            String raw = HttpClientService.doPostJson(url, new HashMap<>(), body.toJSONString());
            if (raw == null) {
                log.warn("[clawagent] runtime 下发未成功(无响应或HTTP非2xx), questionId={}, url={}", webhookVo.getQuestionId(), url);
            } else {
                log.info(
                        "[clawagent] runtime 下发完成, questionId={}, url={}, resPreview={}",
                        webhookVo.getQuestionId(),
                        url,
                        raw.length() > 256 ? raw.substring(0, 256) + "..." : raw
                );
            }
        } catch (Exception e) {
            log.warn("[clawagent] runtime 下发异常, questionId={}, url={}, msg={}", webhookVo.getQuestionId(), url, e.getMessage());
        }
    }

    private static void clawAgentBypassStep(
            AbstractChannel channel,
            WebhookVo webhookVo,
            DigitalHuman digitalHuman,
            CallbackType event,
            String contentType,
            String content,
            long sleepMs
    ) {
        channel.runNextStepWithZntBypass(
                webhookVo,
                event,
                Scope.USER,
                contentType,
                content,
                sleepMs,
                SSEChannel.getChannel(webhookVo.getSseChannel()),
                digitalHuman
        );
    }
}
