package com.nxin.agenticorcha.console.api.v1.runtime.gateway.service;

import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phase 5 fallback {@link GatewayChannelProvider} that returns a small set
 * of deterministic vendor channels. Active when no chat-service OpenClaw
 * gateway is on the classpath (see {@link OpenClawGatewayChannelProvider}).
 *
 * <p>The {@code ignored=StubGatewayChannelProvider.class} prevents Spring
 * from self-matching this conditional during bean registration (same
 * trap Phase 4 hit with {@code StubSchedulerJobGateway}).
 */
@Component
@ConditionalOnMissingBean(
        value = GatewayChannelProvider.class,
        ignored = StubGatewayChannelProvider.class)
@Slf4j
public class StubGatewayChannelProvider implements GatewayChannelProvider {

    private static final List<GatewayChannelDto> DEFAULTS = List.of(
            new GatewayChannelDto("openai", "openai", "https://api.openai.com/v1",
                    3500, 0, 0L, 0.0),
            new GatewayChannelDto("anthropic", "anthropic", "https://api.anthropic.com",
                    1500, 0, 0L, 0.0),
            new GatewayChannelDto("kimi", "kimi", "https://api.moonshot.cn/v1",
                    500, 0, 0L, 0.0)
    );

    private final AtomicInteger openaiLimit = new AtomicInteger(3500);
    private final AtomicInteger anthropicLimit = new AtomicInteger(1500);
    private final AtomicInteger kimiLimit = new AtomicInteger(500);

    @Override
    public List<GatewayChannelDto> listChannels() {
        List<GatewayChannelDto> out = new ArrayList<>(DEFAULTS.size());
        for (GatewayChannelDto def : DEFAULTS) {
            int limit = switch (def.id()) {
                case "openai" -> openaiLimit.get();
                case "anthropic" -> anthropicLimit.get();
                case "kimi" -> kimiLimit.get();
                default -> def.rateLimitRpm();
            };
            out.add(new GatewayChannelDto(def.id(), def.vendor(), def.endpoint(),
                    limit, 0, 0L, 0.0));
        }
        return Collections.unmodifiableList(out);
    }

    @Override
    public boolean setRateLimit(String channelId, int rateLimitRpm) {
        if (channelId == null || channelId.isBlank()) {
            return false;
        }
        if (rateLimitRpm < 0) {
            return false;
        }
        switch (channelId) {
            case "openai" -> openaiLimit.set(rateLimitRpm);
            case "anthropic" -> anthropicLimit.set(rateLimitRpm);
            case "kimi" -> kimiLimit.set(rateLimitRpm);
            default -> {
                log.warn("stub setRateLimit unknown channel id={}", channelId);
                return false;
            }
        }
        log.info("stub setRateLimit channel={} newLimit={}", channelId, rateLimitRpm);
        return true;
    }
}