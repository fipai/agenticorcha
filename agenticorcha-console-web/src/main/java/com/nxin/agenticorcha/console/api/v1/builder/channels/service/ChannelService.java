package com.nxin.agenticorcha.console.api.v1.builder.channels.service;

import com.nxin.agenticorcha.console.api.v1.builder.channels.dto.ChannelDto;
import com.nxin.agenticorcha.console.api.v1.builder.channels.dto.CreateChannelRequest;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;

/**
 * Service for the {@code /api/v1/channels*} surface.
 *
 * <p>Phase 3 — fip has no channels endpoint yet, so this service returns
 * empty pages + stubs. TODO Phase 4: wire to fip channels endpoint.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {

    public PageResponse<ChannelDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listChannels tenant={}", principal != null ? principal.tenantId() : null);
        return PageResponse.of(Collections.<ChannelDto>emptyList(), 0, pageReq.page(), pageReq.pageSize());
    }

    public ChannelDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channel id is required");
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "channel not found: " + id);
    }

    public ChannelDto create(UserPrincipal principal, CreateChannelRequest req) {
        log.info("createChannel (stub) tenant={} vendor={}", principal.tenantId(), req.vendor());
        return new ChannelDto(
                "ch-" + System.currentTimeMillis(),
                req.vendor(),
                req.apiEndpoint(),
                req.apiKeyRef(),
                req.rateLimitRpm() == null ? 0 : req.rateLimitRpm(),
                req.enabled() != null && req.enabled()
        );
    }

    /** Visible for unit tests. */
    static ChannelDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        return new ChannelDto(
                String.valueOf(raw.get("id")),
                String.valueOf(raw.get("vendor")),
                String.valueOf(raw.getOrDefault("apiEndpoint", "")),
                String.valueOf(raw.getOrDefault("apiKeyRef", "")),
                raw.get("rateLimitRpm") instanceof Number n ? n.intValue() : 0,
                Boolean.TRUE.equals(raw.get("enabled"))
        );
    }
}
