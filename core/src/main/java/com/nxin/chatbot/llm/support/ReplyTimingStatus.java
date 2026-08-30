package com.nxin.chatbot.llm.support;

public final class ReplyTimingStatus {

    public static final int IN_PROGRESS = 0;
    public static final int SUCCESS = 1;
    public static final int NO_FIRST_RESPONSE = 2;
    public static final int TIMEOUT = 3;
    public static final int ABORT = 4;

    private ReplyTimingStatus() {
    }
}
