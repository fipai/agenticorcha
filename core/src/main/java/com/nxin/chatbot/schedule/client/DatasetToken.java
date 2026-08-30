package com.nxin.chatbot.schedule.client;

/**
 * PDPI STS {@code /sts} 响应 data 段。
 */
public record DatasetToken(String tokenType, long expiresIn, String token) {
}
