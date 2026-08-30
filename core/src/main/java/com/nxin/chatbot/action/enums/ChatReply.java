package com.nxin.chatbot.action.enums;

public enum ChatReply {
    SEARCH_NOT_FOUND("抱歉,未查到您想要的内容！您可以尝试搜索其它内容。"),
    SEARCH_FOUND("为您查询到了一些内容，您看是您想要的吗!"),
    UNDEFINED("抱歉，我们没有理解您的意思。");

    private final String replyText;

    ChatReply(String replyText) {
        this.replyText = replyText;
    }

    public String getReplyText() {
        return replyText;
    }
}
