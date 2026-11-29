package com.fip.agenticorcha.console.integration.fip;

/**
 * direct-llm 调用失败。
 *
 * <p>{@code errorCode} 会被原样写进 {@code task_runs.error_code}，
 * 所以它既是给人看的分类，也是「这条 run 为什么没跑成」的机器可读依据 ——
 * 不能退化成一句「调用失败」。
 */
public class DirectLlmAgentException extends RuntimeException {

    private final String errorCode;

    public DirectLlmAgentException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public DirectLlmAgentException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
