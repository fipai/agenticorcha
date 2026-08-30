package com.nxin.chatbot.mall.client;

/**
 * 当前请求的 {@code X-System-Host} 与 Apollo 中配置的允许 host 列表不一致时抛出，
 * 由 {@link com.nxin.chatbot.mall.filter.MallAuthFilter} 转换为业务错误码响应。
 */
public class InvalidNewxSystemHostException extends RuntimeException {

    public InvalidNewxSystemHostException(String message) {
        super(message);
    }
}
