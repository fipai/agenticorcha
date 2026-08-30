package com.nxin.chatbot.conversation.support;

/**
 * 流式 SSE 过程日志统一前缀。
 * <p>
 * ELK 日常排除：{@code NOT message:"[stream]"}；只查流式：{@code message:"[stream]"}。
 * 错误/abort 日志勿加此前缀，便于默认检索仍可见。
 * </p>
 */
public final class StreamLogTags {

    public static final String PREFIX = "[stream] ";

    private StreamLogTags() {
    }
}
