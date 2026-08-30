package com.nxin.chatbot.conversation.openim;

import lombok.Data;

/**
 * chatbot → im-hook IM 投递命令。
 */
@Data
public class ImDeliveryCommand {

    private String bizType;

    private String bizId;

    private String event = "reply";

    private Integer appId;

    private Target target;

    private Sender sender;

    private Payload payload;

    /** 触发用户上下文，供 im-hook 鉴权与 target 归一化 */
    private RequestContext requestContext;

    @Data
    public static class RequestContext {

        private String boId;
    }

    @Data
    public static class Target {

        private String kind;

        private String id;
    }

    @Data
    public static class Sender {

        private String imUserId;
    }

    @Data
    public static class Payload {

        private String text;

        private String textType;

        private String questionId;

        private String messageRound;

        private Integer customType;
    }
}
