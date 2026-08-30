package com.nxin.chatbot.enterprise.support;

/**
 * 企业端越权（跨企业访问、禁新增等）。
 */
public class EnterpriseForbiddenException extends RuntimeException {

    public EnterpriseForbiddenException(String message) {
        super(message);
    }
}
