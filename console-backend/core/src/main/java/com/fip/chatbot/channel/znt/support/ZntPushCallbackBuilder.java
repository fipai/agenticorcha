package com.fip.chatbot.channel.znt.support;

import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.common.utils.StringUtils;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.llm.domain.ReplyData;
import com.fip.chatbot.llm.enums.CallbackType;
import com.fip.chatbot.llm.enums.ContentType;
import com.fip.chatbot.sse.enums.SSEChannel;

/**
 * 组装 OpenClaw 主动推送 callbackV2 请求体（{@link ReplyData}）。
 */
public final class ZntPushCallbackBuilder {

    private ZntPushCallbackBuilder() {
    }

    public static ReplyData buildPushReply(
            DigitalHuman human,
            Long userId,
            String conversationId,
            String title,
            String content
    ) {
        if (human == null || human.getAccountId() == null) {
            throw new IllegalStateException("digital human has no bound official account");
        }
        if (StringUtils.isEmpty(human.getJid())) {
            throw new IllegalStateException("digital human has no account jid");
        }
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
        if (StringUtils.isEmpty(conversationId)) {
            throw new IllegalArgumentException("conversationId is required");
        }

        ReplyData replyData = new ReplyData();
        replyData.setType(CallbackType.REPLY.getCode());
        replyData.setText(formatPushText(title, content));
        replyData.setTextType(ContentType.MARKDOWN.getCode());
        replyData.setUserId(userId);
        replyData.setAccountId(String.valueOf(human.getAccountId()));
        replyData.setAccountJid(human.getJid());

        JSONObject customs = new JSONObject();
        customs.put("humanCode", human.getCode());
        customs.put("sseChannel", SSEChannel.BYPASS.getId());
        customs.put("replyId", conversationId);
        replyData.setCustoms(customs);
        return replyData;
    }

    public static String formatPushText(String title, String content) {
        String safeTitle = StringUtils.isEmpty(title) ? "通知" : title.trim();
        String body = stripHtml(content == null ? "" : content).trim();
        if (body.isEmpty()) {
            return safeTitle;
        }
        return "**" + safeTitle + "**\n\n" + body;
    }

    static String stripHtml(String raw) {
        if (StringUtils.isEmpty(raw)) {
            return "";
        }
        return raw.replaceAll("<[^>]+>", "").replace("&nbsp;", " ").trim();
    }
}
