package com.fip.agenticorcha.console.api.v1.builder.triggers.service;

import com.fip.agenticorcha.console.api.v1.builder.triggers.dto.TriggerDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipTriggerClient;
import com.fip.agenticorcha.console.integration.fip.FipTriggerWriteClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/triggers*} surface.
 *
 * <p>For Phase 4 the read endpoints proxy fip's {@code /api/v1/triggers}
 * (via {@link FipTriggerClient}). Writes are stubbed until fip exposes the
 * corresponding endpoints (PHASE4-PLAN §9 risk register).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TriggerService {

    private final FipTriggerClient fipTriggerClient;
    private final FipTriggerWriteClient fipTriggerWriteClient;

    public PageResponse<TriggerDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listTriggers tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListTriggers();
        List<TriggerDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            all.add(toTriggerDto(entry));
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public TriggerDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "trigger id is required");
        }
        List<Map<String, Object>> raw = safeListTriggers();
        for (Map<String, Object> row : raw) {
            Object rowId = row.get("trigger_id");
            if (rowId == null) rowId = row.get("id");
            if (rowId != null && id.equals(rowId.toString())) {
                return toTriggerDto(row);
            }
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "trigger not found: " + id);
    }

    public TriggerDto create(UserPrincipal principal, String name, String type, String schedule,
                              String agentId) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "trigger name is required");
        }
        log.info("createTrigger tenant={} name={} type={}", principal.tenantId(), name, type);
        Map<String, Object> raw = fipTriggerWriteClient.createTrigger(
                new com.fip.agenticorcha.console.api.v1.builder.triggers.dto.CreateTriggerRequest(
                        name, type, schedule, agentId).toMap());
        return toTriggerDto(raw);
    }

    public TriggerDto update(UserPrincipal principal, String id, String name, String type,
                             String schedule, String agentId, Boolean enabled) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "trigger id is required");
        }
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        if (name != null && !name.isBlank()) body.put("title", name);
        StringBuilder desc = new StringBuilder();
        if (type != null && !type.isBlank()) {
            desc.append("type=").append(type);
        }
        if (schedule != null && !schedule.isBlank()) {
            if (desc.length() > 0) desc.append(" · ");
            desc.append("schedule=").append(schedule);
        }
        if (agentId != null && !agentId.isBlank()) {
            if (desc.length() > 0) desc.append(" · ");
            desc.append("agent=").append(agentId);
        }
        if (desc.length() > 0) body.put("description", desc.toString());
        if (enabled != null) body.put("enabled", enabled);
        log.info("updateTrigger tenant={} id={}", principal.tenantId(), id);
        Map<String, Object> raw = fipTriggerWriteClient.updateTrigger(id, body);
        return toTriggerDto(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "trigger id is required");
        }
        log.info("deleteTrigger tenant={} id={}", principal.tenantId(), id);
        fipTriggerWriteClient.deleteTrigger(id);
    }

    // --- normalization ---

    static TriggerDto toTriggerDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new TriggerDto(null, null, "cron", null, null, false,
                    Instant.now(), Instant.now());
        }
        Object idRaw = raw.get("trigger_id");
        if (idRaw == null) idRaw = raw.get("id");
        boolean enabled = false;
        Object enRaw = raw.get("enabled");
        if (enRaw instanceof Boolean b) enabled = b;
        else if (enRaw instanceof String s) enabled = Boolean.parseBoolean(s);

        Instant createdAt = toInstant(raw.get("created_at"));
        if (createdAt == null) createdAt = Instant.now();
        Instant updatedAt = toInstant(raw.get("updated_at"));
        if (updatedAt == null) updatedAt = Instant.now();
        return new TriggerDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("name")),
                stringOrDefault(raw.get("type"), "cron"),
                stringOrNull(raw.get("schedule")),
                stringOrNull(raw.get("agent_id")),
                enabled,
                createdAt,
                updatedAt
        );
    }

    private List<Map<String, Object>> safeListTriggers() {
        try {
            return fipTriggerClient.listTriggers();
        } catch (BizException e) {
            log.warn("fip listTriggers failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        }
    }

    private static Instant toInstant(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) {
            long v = n.longValue();
            if (v < 1_000_000_000_000L) {
                return Instant.ofEpochSecond(v);
            }
            return Instant.ofEpochMilli(v);
        }
        if (raw instanceof String s) {
            if (s.isBlank()) return null;
            try {
                return Instant.parse(s);
            } catch (Exception ignored) {
                try {
                    return Instant.ofEpochMilli(Long.parseLong(s));
                } catch (Exception ignored2) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String stringOrNull(Object raw) {
        if (raw == null) return null;
        String s = raw.toString();
        return s.isEmpty() ? null : s;
    }

    private static String stringOrDefault(Object raw, String def) {
        String s = stringOrNull(raw);
        return s == null ? def : s;
    }
}