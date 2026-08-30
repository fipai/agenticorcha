package com.nxin.chatbot.enterprise.support;

/**
 * 企业端缺少 enterpriseId 时抛出，由 {@link EnterpriseExceptionHandler} 转为业务失败响应。
 */
public class EnterpriseContextMissingException extends RuntimeException {

    public EnterpriseContextMissingException(String message) {
        super(message);
    }
}
