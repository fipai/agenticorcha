package com.nxin.chatbot.channel.znt.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 智农通 OpenClaw 通道推送配置（Apollo / application.yml：前缀 {@code znt.channel}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "znt.channel")
public class ZntChannelProperties {

    private Aisiclaw aisiclaw = new Aisiclaw();
    private Push push = new Push();
    /** 主动推送 dedupe TTL（秒） */
    private long pushDedupeTtlSeconds = 86400L;

    @Data
    public static class Aisiclaw {
        /** 爱思 Claw 数字人 code，推送默认身份 */
        private String humanCode;
    }

    @Data
    public static class Push {
        /** push/proactive Bearer 鉴权 token */
        private String token;
    }
}
