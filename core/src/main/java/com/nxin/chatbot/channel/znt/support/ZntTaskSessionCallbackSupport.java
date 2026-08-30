package com.nxin.chatbot.channel.znt.support;

import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.extern.slf4j.Slf4j;

/**
 * 定时任务会话（conversation_type=2）结束时，经 callbackV2 推送智农通公众号消息。
 */
@Slf4j
public final class ZntTaskSessionCallbackSupport {

    private static final String DEFAULT_TASK_TITLE = "任务通知";

    private ZntTaskSessionCallbackSupport() {
    }

    /**
     * 任务会话 + BYPASS 通道：在 ZXH2 流式 END 时推送最终回复到智农通。
     */
    public static void pushTaskSessionEndReply(
            ZntServiceProperties zntServiceProperties,
            WebhookVo webhookVo,
            DigitalHuman human,
            String replyMarkdown
    ) {
        if (zntServiceProperties == null || webhookVo == null || human == null) {
            return;
        }
        if (!Integer.valueOf(ConversationType.TASK.getCode()).equals(webhookVo.getConversationType())) {
            return;
        }
        if (StringUtils.isEmpty(replyMarkdown)) {
            log.warn("[znt-task-session] skip empty reply, conversationId={}", webhookVo.getConversationId());
            return;
        }
        if (human.getAccountId() == null) {
            log.warn("[znt-task-session] human has no bound account, humanCode={}", human.getCode());
            return;
        }
        if (StringUtils.isEmpty(human.getJid())) {
            log.warn("[znt-task-session] human has no jid, humanCode={}", human.getCode());
            return;
        }
        String conversationId = webhookVo.getConversationId();
        if (StringUtils.isEmpty(conversationId)) {
            log.warn("[znt-task-session] missing conversationId, boId={}", webhookVo.getBoId());
            return;
        }
        Long userId = parseUserId(webhookVo.getBoId());
        String title = resolveTaskTitle(webhookVo);
        try {
            ReplyData callback = ZntPushCallbackBuilder.buildPushReply(
                    human,
                    userId,
                    conversationId,
                    title,
                    replyMarkdown
            );
            zntServiceProperties.sendChatCallbackV2(callback);
            log.info("[znt-task-session] callbackV2 ok conversationId={}, humanCode={}, boId={}",
                    conversationId, human.getCode(), webhookVo.getBoId());
        } catch (RuntimeException ex) {
            log.error("[znt-task-session] callbackV2 failed conversationId={}, humanCode={}",
                    conversationId, human.getCode(), ex);
        }
    }

    static String resolveTaskTitle(WebhookVo webhookVo) {
        Messages messages = webhookVo.getMessages();
        if (messages != null && StringUtils.isNotEmpty(messages.getTitle())) {
            return messages.getTitle().trim();
        }
        return DEFAULT_TASK_TITLE;
    }

    private static Long parseUserId(String boId) {
        if (StringUtils.isEmpty(boId)) {
            throw new IllegalArgumentException("boId is required for task session ZNT callback");
        }
        try {
            return Long.parseLong(boId.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("boId must be numeric for task session ZNT callback");
        }
    }
}
