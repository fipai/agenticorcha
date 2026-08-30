package com.nxin.chatbot.fastchannel.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;

/**
 * 快速通道测试日志：统一打印入参/出参，token 脱敏。
 */
public final class FastChannelTestLog {

    private FastChannelTestLog() {
    }

    public static void printCase(String caseName) {
        System.out.println();
        System.out.println("========== [fastchannel-test] " + caseName + " ==========");
    }

    public static void printWebhookVo(WebhookVo webhookVo) {
        System.out.println("[入参] webhookVo:");
        System.out.println(JSON.toJSONString(sanitizeWebhookVoForLog(webhookVo)));
    }

    private static WebhookVo sanitizeWebhookVoForLog(WebhookVo source) {
        if (source == null) {
            return null;
        }
        WebhookVo copy = JSON.parseObject(JSON.toJSONString(source), WebhookVo.class);
        if (copy.getMsgInput() != null && !copy.getMsgInput().isBlank()) {
            try {
                JSONObject msgInput = JSONObject.parseObject(copy.getMsgInput());
                if (msgInput.containsKey("datasetToken")) {
                    msgInput.put("datasetToken", maskToken(msgInput.getString("datasetToken")));
                    copy.setMsgInput(msgInput.toJSONString());
                }
            } catch (Exception ignored) {
                // 非 JSON msgInput 原样输出
            }
        }
        return copy;
    }

    public static void printBotChannel(BotChannel botChannel) {
        System.out.println("[入参] botChannel:");
        System.out.println(JSON.toJSONString(botChannel));
    }

    public static void printEndpoint(String endpoint) {
        System.out.println("[入参] endpoint: " + endpoint);
    }

    public static void printRequestBody(JSONObject body) {
        System.out.println("[入参] /brain/chat requestBody:");
        System.out.println(body.toJSONString());
    }

    public static void printUserToken(String token) {
        System.out.println("[入参] Authorization: Bearer " + maskToken(token));
    }

    public static void printBuiltMapping(WebhookVo webhookVo, BotChannel botChannel, JSONObject body, String token) {
        printWebhookVo(webhookVo);
        printBotChannel(botChannel);
        printEndpoint(FastChannelSupport.normalizeEndpoint(botChannel.getHost(), botChannel.getPath()));
        printUserToken(token);
        printRequestBody(body);
    }

    public static void printSseChunk(int index, String rawDataLine) {
        System.out.println("[SSE #" + index + "] " + rawDataLine);
    }

    public static void printSseSummary(String fullReply, boolean sawDone, JSONObject extra) {
        System.out.println("[返回] SSE 完整正文 (" + fullReply.length() + " 字):");
        System.out.println(fullReply);
        System.out.println("[返回] sawDone=" + sawDone + ", extra=" + (extra == null ? "{}" : extra.toJSONString()));
    }

    public static void printHttpError(int code, String body) {
        System.out.println("[返回] HTTP " + code + " body: " + body);
    }

    public static String maskToken(String token) {
        if (token == null || token.isBlank()) {
            return "<empty>";
        }
        String t = token.startsWith("Bearer ") ? token.substring(7).trim() : token.trim();
        if (t.length() <= 12) {
            return t.substring(0, Math.min(4, t.length())) + "***";
        }
        return t.substring(0, 8) + "..." + t.substring(t.length() - 6);
    }
}
