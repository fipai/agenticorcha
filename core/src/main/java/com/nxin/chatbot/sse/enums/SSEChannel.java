package com.nxin.chatbot.sse.enums;

import lombok.Getter;

@Getter
public enum SSEChannel {
    ZNT("0", "智农通-消息通道"),
    CHAT_BOT("1", "直连通道"),
    BYPASS("2", "智农通-旁路通道"),
    ASYNC("3", "异步通道");


    private final String id;
    private final String name;

    SSEChannel(String id, String name) {
        this.id = id;
        this.name = name;
    }
    public static SSEChannel getChannel(String id) {
        for (SSEChannel channel : SSEChannel.values()) {
            if (channel.getId().equals(id)) {
                return channel;
            }
        }
        return CHAT_BOT;
    }
}
