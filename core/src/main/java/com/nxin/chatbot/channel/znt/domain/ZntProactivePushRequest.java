package com.nxin.chatbot.channel.znt.domain;

import lombok.Data;

/**
 * 智农通主动 HTML 推送请求。
 */
@Data
public class ZntProactivePushRequest {
    /** 可选；省略则用 Apollo {@code znt.channel.aisiclaw.human-code} */
    private String humanCode;
    /** 必填，接收用户 boId */
    private String receiverUserId;
    private String title;
    private String content;
    private String bizType;
    private String bizId;
    /** 可选幂等键，建议 {@code humanCode:boId:bizId} */
    private String dedupeKey;
}
