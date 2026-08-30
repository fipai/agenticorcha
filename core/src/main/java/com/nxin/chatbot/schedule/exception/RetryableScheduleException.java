package com.nxin.chatbot.schedule.exception;

/**
 * 下游临时故障，可重试（由上层决定是否新建实例）
 */
public class RetryableScheduleException extends RuntimeException {
    public RetryableScheduleException(String message) {
        super(message);
    }

    public RetryableScheduleException(String message, Throwable cause) {
        super(message, cause);
    }
}
