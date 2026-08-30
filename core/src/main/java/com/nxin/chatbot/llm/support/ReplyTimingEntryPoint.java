package com.nxin.chatbot.llm.support;

/**
 * 耗时分析 HTTP/调度入口枚举（与 {@code messageChannel} 语义分离）。
 */
public final class ReplyTimingEntryPoint {

    public static final String CHAT_BOT = "chat_bot";
    /** 异步 SSE：Channel 延后触发，pre_channel_ms 含排队时间，分析时需单独筛选 */
    public static final String CHAT_BOT_ASYNC = "chat_bot_async";
    public static final String ZNT = "znt";
    public static final String BYPASS = "bypass";
    public static final String SCHEDULE = "schedule";
    public static final String UNKNOWN = "unknown";

    private ReplyTimingEntryPoint() {
    }
}
