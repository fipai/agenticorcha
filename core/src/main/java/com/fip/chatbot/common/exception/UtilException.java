package com.nxin.chatbot.common.exception;

/**
 * 工具类异常
 *
 * @author sunlingjun
 */
public class UtilException extends AppException {
    private static final long serialVersionUID = 8247610319171014183L;

    public UtilException(Throwable e) {
        super(AppErrorCode.UTIL_ERROR, e.getMessage(), e);
    }

    public UtilException(String message) {
        super(AppErrorCode.UTIL_ERROR, message);
    }

    public UtilException(String message, Throwable throwable) {
        super(AppErrorCode.UTIL_ERROR, message, throwable);
    }
}
