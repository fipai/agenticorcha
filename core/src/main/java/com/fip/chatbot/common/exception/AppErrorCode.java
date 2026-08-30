package com.nxin.chatbot.common.exception;

/**
 * 应用统一错误码
 */
public enum AppErrorCode {

    SYSTEM_ERROR(10000, "请求异常,请稍后再试"),
    VALIDATION_ERROR(10001, "参数校验失败"),
    DUPLICATE_KEY_ERROR(10002, "数据库唯一索引重复异常"),
    SQL_ERROR(10003, "数据库异常"),
    BAD_SQL_GRAMMAR_ERROR(10004, "数据库异常"),
    UTIL_ERROR(10005, "工具类处理异常");

    private final int code;
    private final String defaultMessage;

    AppErrorCode(int code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public int getCode() {
        return code;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}

