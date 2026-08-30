package com.nxin.chatbot.schedule.exception;

/**
 * 参数/业务错误，不宜自动重试
 */
public class NonRetryableScheduleException extends RuntimeException {
    public NonRetryableScheduleException(String message) {
        super(message);
    }

    public NonRetryableScheduleException(String message, Throwable cause) {
        super(message, cause);
    }
}
