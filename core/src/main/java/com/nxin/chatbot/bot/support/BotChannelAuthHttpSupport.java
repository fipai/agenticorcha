package com.nxin.chatbot.bot.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import okhttp3.Request;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 模型通道配置的 HTTP 鉴权头。
 */
public final class BotChannelAuthHttpSupport {

    private BotChannelAuthHttpSupport() {
    }

    public static boolean hasAuthHeader(BotChannel botChannel) {
        return botChannel != null
                && StringUtils.isNotEmpty(botChannel.getAuthKey())
                && StringUtils.isNotEmpty(botChannel.getAuthValue());
    }

    public static Map<String, String> buildHttpHeaders(BotChannel botChannel) {
        if (!hasAuthHeader(botChannel)) {
            return Collections.emptyMap();
        }
        Map<String, String> headers = new HashMap<>(2);
        headers.put(botChannel.getAuthKey().trim(), botChannel.getAuthValue().trim());
        return headers;
    }

    public static void applyAuthHeaders(Request.Builder requestBuilder, BotChannel botChannel) {
        if (hasAuthHeader(botChannel)) {
            requestBuilder.addHeader(botChannel.getAuthKey().trim(), botChannel.getAuthValue().trim());
        }
    }
}
