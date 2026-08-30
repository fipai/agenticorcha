package com.nxin.chatbot.schedule.enums;

/**
 * 执行模式；当前仅 AGENT 走主链路，BIZ_API 预留保护
 */
public final class ExecuteModeEnum {
    public static final String AGENT = "AGENT";
    public static final String BIZ_API = "BIZ_API";

    private ExecuteModeEnum() {
    }
}
