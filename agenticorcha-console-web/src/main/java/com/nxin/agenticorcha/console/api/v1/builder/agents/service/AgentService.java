package com.nxin.agenticorcha.console.api.v1.builder.agents.service;

import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentStatus;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.OwnerType;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.SkillRefDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import com.nxin.agenticorcha.console.integration.fip.FipAgentClient;
import com.nxin.agenticorcha.console.integration.fip.FipAgentRawClient;
import com.nxin.agenticorcha.console.integration.fip.FipSkillClient;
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
 * Service for the {@code /api/v1/agents*} surface. Calls fip via
 * {@link FipAgentClient} / {@link FipSkillClient} and normalizes the raw
 * {@code Map<String,Object>} payloads into {@link AgentDto} /
 * {@link AgentDetailDto} records.
 *
 * <p>Pagination is performed client-side: fip does not currently honor
 * {@code page=N} (Phase 2 §9 risk register), so we fetch all and slice locally.
 *
 * <p>The {@link UserPrincipal} is accepted for symmetry with future
 * tenant-filter calls and for logging; {@code X-Tenant-Id} is already injected
 * by {@code InternalTokenInterceptor} into outbound fip requests.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AgentService {

    private static final String DEFAULT_IDENTITY = "AgenticOrcha";
    private static final int DEFAULT_VERSION_TYPE = 2;

    private final FipAgentClient fipAgentClient;
    private final FipAgentRawClient fipAgentRawClient;
    private final FipSkillClient fipSkillClient;

    /**
     * List agents visible to the current tenant, paginated client-side.
     */
    public PageResponse<AgentDto> listAgents(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listAgents tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListAgents();
        List<AgentDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            all.add(toAgentDto(entry));
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<AgentDto> slice = all.subList(from, to);

        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    /**
     * Fetch a single agent by id. If fip returns an empty body (its
     * {@code /api/agents/{id}} returns the agent map), or it returns 404,
     * we surface {@link ErrorCode#RESOURCE_NOT_FOUND}.
     */
    public AgentDto getAgent(UserPrincipal principal, String id) {
        log.debug("getAgent tenant={} id={}",
                principal != null ? principal.tenantId() : null, id);
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent id is required");
        }
        Map<String, Object> raw;
        try {
            // Phase 3 §4 fix: route single-agent fetches through the raw client
            // (no Resilience4j breaker) so HTTP 404 reaches this catch block
            // and surfaces as 404 RESOURCE_NOT_FOUND instead of 502 FIP_UNREACHABLE.
            raw = fipAgentRawClient.getAgent(id);
        } catch (HttpClientErrorException.NotFound nf) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "agent not found: " + id);
        }
        if (raw == null || raw.isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "agent not found: " + id);
        }
        return toAgentDto(raw);
    }

    /**
     * Aggregated detail: agent + skills (joined from {@code /api/v1/skills})
     * + version history (currently empty stub for Phase 2).
     */
    public AgentDetailDto getAgentDetail(UserPrincipal principal, String id) {
        AgentDto agent = getAgent(principal, id);

        List<SkillRefDto> skills = Collections.emptyList();
        try {
            List<Map<String, Object>> allSkills = fipSkillClient.listSkills();
            skills = filterSkillsForAgent(allSkills, id);
        } catch (BizException e) {
            // Skills endpoint may be unreachable but we still want to return
            // the agent row; log and continue with empty list.
            log.warn("listSkills failed for agent {} detail; returning empty skill list: {}",
                    id, e.getMessage());
        }

        // TODO: Phase 3 — pull version history from fip once the endpoint is exposed.
        return new AgentDetailDto(agent, skills, Collections.emptyList());
    }

    // --- normalization ---

    /**
     * Visible for unit tests.
     */
    static AgentDto toAgentDto(Map<String, Object> raw) {
        if (raw == null) {
            return new AgentDto(null, null, "", OwnerType.PLATFORM,
                    null, DEFAULT_VERSION_TYPE, DEFAULT_IDENTITY,
                    AgentStatus.RUNNING, Instant.now());
        }
        String id = stringOrNull(raw.get("agent_id"));
        String name = stringOrNull(raw.get("name"));
        String description = stringOrNull(raw.get("description"));
        if (description == null) {
            description = "";
        }
        OwnerType ownerType = toOwnerType(raw.get("owner_type"));
        String ownerId = stringOrNull(raw.get("owner_id"));
        Integer versionType = toIntOrDefault(raw.get("version_type"), DEFAULT_VERSION_TYPE);
        String identity = stringOrNull(raw.get("AGENT_IDENTITY_NAME"));
        if (identity == null || identity.isBlank()) {
            identity = DEFAULT_IDENTITY;
        }
        AgentStatus status = toStatus(raw);
        Instant updatedAt = toInstant(raw.get("updated_at"));
        if (updatedAt == null) {
            updatedAt = Instant.now();
        }

        return new AgentDto(id, name, description, ownerType, ownerId,
                versionType, identity, status, updatedAt);
    }

    /**
     * Visible for unit tests.
     */
    static SkillRefDto toSkillRefDto(Map<String, Object> raw) {
        if (raw == null) {
            return new SkillRefDto(null, null, null, null, null);
        }
        return new SkillRefDto(
                stringOrNull(raw.get("name")),
                stringOrNull(raw.get("type")),
                stringOrNull(raw.get("display_name")),
                stringOrNull(raw.get("description")),
                stringOrNull(raw.get("version"))
        );
    }

    private static List<SkillRefDto> filterSkillsForAgent(
            List<Map<String, Object>> allSkills, String agentId) {
        if (allSkills == null || allSkills.isEmpty() || agentId == null) {
            return Collections.emptyList();
        }
        List<SkillRefDto> out = new ArrayList<>();
        for (Map<String, Object> raw : allSkills) {
            Object aid = raw.get("agent_id");
            if (aid != null && agentId.equals(aid.toString())) {
                out.add(toSkillRefDto(raw));
            }
        }
        return out;
    }

    private static OwnerType toOwnerType(Object raw) {
        if (raw == null) {
            return OwnerType.PLATFORM;
        }
        if (raw instanceof Number n) {
            int v = n.intValue();
            if (v == 1) return OwnerType.PERSONAL;
            if (v == 2) return OwnerType.PLATFORM;
            return OwnerType.PLATFORM;
        }
        if (raw instanceof String s) {
            if ("1".equals(s.trim())) return OwnerType.PERSONAL;
            if ("2".equals(s.trim())) return OwnerType.PLATFORM;
        }
        return OwnerType.PLATFORM;
    }

    private static AgentStatus toStatus(Map<String, Object> raw) {
        Object paused = raw.get("paused");
        Object disabled = raw.get("disabled");
        Object status = raw.get("status");
        if (disabled instanceof Boolean b && b) {
            return AgentStatus.DISABLED;
        }
        if (paused instanceof Boolean b && b) {
            return AgentStatus.PAUSED;
        }
        if (status != null) {
            String s = status.toString();
            if (s.equalsIgnoreCase("PAUSED")) return AgentStatus.PAUSED;
            if (s.equalsIgnoreCase("DISABLED")) return AgentStatus.DISABLED;
            if (s.equalsIgnoreCase("RUNNING")) return AgentStatus.RUNNING;
        }
        return AgentStatus.RUNNING;
    }

    private static Instant toInstant(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) {
            // fip returns Unix seconds in most cases; treat < 10^12 as seconds.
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

    private static Integer toIntOrDefault(Object raw, int def) {
        if (raw == null) return def;
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(raw.toString());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private List<Map<String, Object>> safeListAgents() {
        try {
            return fipAgentClient.listAgents();
        } catch (BizException e) {
            log.warn("fip listAgents failed; returning empty page: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
}