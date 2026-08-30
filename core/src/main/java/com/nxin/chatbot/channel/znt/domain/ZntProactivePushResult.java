package com.nxin.chatbot.channel.znt.domain;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ZntProactivePushResult {
    private String pushKey;
    private String humanCode;
    private Long accountId;
    private String receiverUserId;
    private boolean dedupeSkipped;
    /** 爱思 claw 推送会话 ID（callbackV2 customs.replyId） */
    private String conversationId;
}
