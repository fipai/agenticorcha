package com.nxin.chatbot.conversation.openim;

import lombok.Data;

/**
 * 解析后的 {@code msgInput.openIm} 配置。
 */
@Data
public class OpenImConfig {

    private Integer appId;

    private String bizType;

    private String bizId;

    private Target target;

    @Data
    public static class Target {

        private String kind;

        private String id;
    }
}
