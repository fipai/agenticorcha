package com.nxin.chatbot.fastchannel.support;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelRequestBuilder;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSkillResolver;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 从 {@code fastchannel/params.json} 加载联调样例参数。
 */
public final class FastChannelTestFixtures {

    public static final String CORTEX_HOST = "https://cortex.nxin.com";
    public static final String BRAIN_CHAT_PATH = "/brain/chat";
    private static final String LIVE_TEST_HOST_ENV = "FAST_CHANNEL_TEST_HOST";

    private FastChannelTestFixtures() {
    }

    public static String resolveLiveTestHost() {
        String configured = System.getenv(LIVE_TEST_HOST_ENV);
        if (configured == null || configured.isBlank()) {
            return CORTEX_HOST;
        }
        String host = configured.trim();
        if (!host.startsWith("http://") && !host.startsWith("https://")) {
            host = "http://" + host;
        }
        return host;
    }

    public static BotChannel liveTestBotChannel() {
        BotChannel channel = new BotChannel();
        channel.setHost(resolveLiveTestHost());
        channel.setPath(BRAIN_CHAT_PATH);
        channel.setModelName(FastChannelSupport.DEFAULT_AGENT_ID);
        return channel;
    }

    public static WebhookVo loadParamsWebhookVo() {
        try (InputStream in = FastChannelTestFixtures.class.getClassLoader().getResourceAsStream("fastchannel/params.json")) {
            if (in == null) {
                throw new IllegalStateException("classpath:fastchannel/params.json not found");
            }
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return JSON.parseObject(json, WebhookVo.class);
        } catch (Exception e) {
            throw new IllegalStateException("failed to load fastchannel/params.json", e);
        }
    }

    public static BotChannel cortexBotChannel() {
        return liveTestBotChannel();
    }

    public static FastChannelRequestBuilder createRequestBuilder(FastChannelSkillResolver skillResolver) {
        FastChannelRequestBuilder builder = new FastChannelRequestBuilder();
        try {
            var field = FastChannelRequestBuilder.class.getDeclaredField("fastChannelSkillResolver");
            field.setAccessible(true);
            field.set(builder, skillResolver);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("failed to wire FastChannelRequestBuilder", e);
        }
        return builder;
    }
}
