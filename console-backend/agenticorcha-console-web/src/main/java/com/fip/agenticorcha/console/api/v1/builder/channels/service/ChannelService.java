package com.fip.agenticorcha.console.api.v1.builder.channels.service;

import com.fip.agenticorcha.console.api.v1.builder.channels.dto.ChannelDto;
import com.fip.agenticorcha.console.api.v1.builder.channels.dto.CreateChannelRequest;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipChannelClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/channels*} surface.
 *
 * <p>Phase P2-A.2 — delegates to {@link FipChannelClient} (gateway owns the
 * channel registry). Page-side pagination is applied client-side because the
 * gateway returns up to 500 rows in a single call.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {

    private final FipChannelClient fipChannelClient;

    public PageResponse<ChannelDto> list(UserPrincipal principal, PageRequest pageReq) {
        List<Map<String, Object>> raw = fipChannelClient.listChannels();
        List<ChannelDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> r : raw) {
            ChannelDto dto = fromRaw(r);
            if (dto != null) all.add(dto);
        }
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public ChannelDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channel id is required");
        }
        Map<String, Object> raw = fipChannelClient.getChannel(id);
        if (raw == null || raw.isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "channel not found: " + id);
        }
        return fromRaw(raw);
    }

    public ChannelDto create(UserPrincipal principal, CreateChannelRequest req) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", req.name() == null ? "" : req.name());
        body.put("displayName", req.displayName() == null ? req.name() : req.displayName());
        body.put("type", req.type() != null ? req.type() : (req.vendor() == null ? "" : req.vendor()));
        body.put("enabled", req.enabled() == null ? Boolean.TRUE : req.enabled());
        Map<String, Object> config = new HashMap<>();
        if (req.config() != null) config.putAll(req.config());
        if (req.apiEndpoint() != null) config.put("endpoint", req.apiEndpoint());
        if (req.rateLimitRpm() != null) config.put("rateLimitRpm", req.rateLimitRpm());
        if (!config.isEmpty()) body.put("config", config);
        if (req.apiKeyRef() != null) {
            body.put("note", "apiKeyRef=" + req.apiKeyRef());
        } else if (req.note() != null) {
            body.put("note", req.note());
        }
        log.info("createChannel tenant={} name={}", principal != null ? principal.tenantId() : null, req.name());
        Map<String, Object> raw = fipChannelClient.createChannel(body);
        return fromRaw(raw);
    }

    public ChannelDto update(UserPrincipal principal, String id, CreateChannelRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channel id is required");
        }
        Map<String, Object> body = new HashMap<>();
        if (req.displayName() != null) body.put("displayName", req.displayName());
        if (req.name() != null) body.put("name", req.name());
        if (req.type() != null) body.put("type", req.type());
        else if (req.vendor() != null) body.put("type", req.vendor());
        if (req.enabled() != null) body.put("enabled", req.enabled());
        if (req.config() != null || req.apiEndpoint() != null || req.rateLimitRpm() != null) {
            Map<String, Object> config = new HashMap<>();
            if (req.config() != null) config.putAll(req.config());
            if (req.apiEndpoint() != null) config.put("endpoint", req.apiEndpoint());
            if (req.rateLimitRpm() != null) config.put("rateLimitRpm", req.rateLimitRpm());
            body.put("config", config);
        }
        if (req.apiKeyRef() != null) body.put("note", "apiKeyRef=" + req.apiKeyRef());
        else if (req.note() != null) body.put("note", req.note());
        log.info("updateChannel tenant={} id={}", principal != null ? principal.tenantId() : null, id);
        Map<String, Object> raw = fipChannelClient.updateChannel(id, body);
        return fromRaw(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channel id is required");
        }
        log.info("deleteChannel tenant={} id={}", principal != null ? principal.tenantId() : null, id);
        fipChannelClient.deleteChannel(id);
    }

    public ChannelDto check(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "channel id is required");
        }
        Map<String, Object> raw = fipChannelClient.checkChannel(id);
        return fromRaw(raw);
    }

    /** Visible for unit tests. */
    static ChannelDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        return new ChannelDto(
                str(raw.get("id")),
                str(raw.get("name")),
                str(raw.getOrDefault("displayName", raw.get("name"))),
                str(raw.get("type")),
                castMap(raw.get("config")),
                castStringList(raw.get("agents")),
                Boolean.TRUE.equals(raw.get("enabled")),
                str(raw.get("status")),
                str(raw.get("lastCheckAt")),
                str(raw.get("lastError")),
                str(raw.get("note")),
                str(raw.get("createdAt")),
                str(raw.get("updatedAt")),
                str(raw.get("type")),
                str(castMap(raw.get("config")).get("endpoint")),
                null,
                castInt(castMap(raw.get("config")).get("rateLimitRpm"))
        );
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        if (o instanceof Map) return (Map<String, Object>) o;
        return new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<String> castStringList(Object o) {
        if (o instanceof List) return (List<String>) o;
        return List.of();
    }

    private static Integer castInt(Object o) {
        if (o instanceof Number n) return n.intValue();
        return null;
    }
}
