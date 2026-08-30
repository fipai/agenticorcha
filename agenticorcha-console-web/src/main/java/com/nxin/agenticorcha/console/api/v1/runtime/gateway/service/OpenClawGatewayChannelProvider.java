package com.nxin.agenticorcha.console.api.v1.runtime.gateway.service;

import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayService;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase 5 production {@link GatewayChannelProvider} that delegates to the
 * chat-service OpenClaw K8s gateway ({@link OpenClawGatewayService}).
 *
 * <p>Active only when the OpenClaw gateway bean is on the runtime
 * classpath (production deployment). The OpenClaw gateway is a single K8s
 * gateway per tenant (not multi-channel), so we report it as one entry
 * ({@code vendor="openclaw"}) with state from
 * {@link OpenClawGatewayStatusResponse#isReady()}.
 *
 * <p>Why: keep the {@link GatewayService} free of chat-service types —
 * the wrapper translates {@link OpenClawGatewayStatusResponse} to
 * {@link GatewayChannelDto}.
 */
@Component
@ConditionalOnBean(OpenClawGatewayService.class)
@RequiredArgsConstructor
@Slf4j
public class OpenClawGatewayChannelProvider implements GatewayChannelProvider {

    private final OpenClawGatewayService openClawGatewayService;

    @Override
    public List<GatewayChannelDto> listChannels() {
        List<GatewayChannelDto> out = new ArrayList<>(1);
        try {
            boolean enabled = openClawGatewayService.isGatewayEnabled();
            if (!enabled) {
                return out;
            }
            OpenClawGatewayStatusResponse resp = openClawGatewayService.queryStatus(null);
            if (resp == null) {
                return out;
            }
            out.add(new GatewayChannelDto(
                    "openclaw",
                    "openclaw",
                    resp.getBaseUrl() != null ? resp.getBaseUrl() : "",
                    0,
                    0,
                    0L,
                    resp.isReady() ? 0.0 : 1.0
            ));
        } catch (Exception e) {
            log.warn("OpenClawGatewayChannelProvider listChannels failed: {}", e.toString());
        }
        return out;
    }

    @Override
    public boolean setRateLimit(String channelId, int rateLimitRpm) {
        // OpenClaw K8s gateway is rate-controlled at the cluster level; the
        // console has no API to mutate it. Phase 5 returns false so the
        // controller surfaces a 4xx to the operator.
        log.warn("OpenClaw setRateLimit noop channel={} newLimit={} (K8s-managed)",
                channelId, rateLimitRpm);
        return false;
    }
}