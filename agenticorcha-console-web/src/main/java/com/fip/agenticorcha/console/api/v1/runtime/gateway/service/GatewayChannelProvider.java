package com.nxin.agenticorcha.console.api.v1.runtime.gateway.service;

import com.nxin.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;

/**
 * Phase 5 abstraction over the LLM-gateway channel source.
 *
 * <p>Decouples {@link GatewayService} from the chat-service OpenClaw gateway
 * (PHASE5-PLAN §9 risk register: "OpenClaw gateway 旧代码耦合老 chat-service
 * 鉴权"). The console service depends only on this interface:
 * <ul>
 *   <li>{@link StubGatewayChannelProvider} — always-on, deterministic stub
 *       data; preferred in tests / dev when chat-service is not on the
 *       classpath.</li>
 *   <li>{@link OpenClawGatewayChannelProvider} — active only when the
 *       chat-service OpenClaw gateway bean is on the runtime classpath;
 *       wraps {@code OpenClawGatewayService} (a K8s gateway) and reports
 *       the same K8s gateway state once per "channel".</li>
 * </ul>
 *
 * <p>Operations:
 * <ul>
 *   <li>{@link #listChannels()} — return all LLM-gateway channels
 *       (vendors) with current rate-limit + rate-window stats.</li>
 *   <li>{@link #setRateLimit(String, int)} — adjust the per-minute cap
 *       for a channel. Returns {@code true} on success.</li>
 * </ul>
 */
public interface GatewayChannelProvider {

    java.util.List<GatewayChannelDto> listChannels();

    boolean setRateLimit(String channelId, int rateLimitRpm);
}