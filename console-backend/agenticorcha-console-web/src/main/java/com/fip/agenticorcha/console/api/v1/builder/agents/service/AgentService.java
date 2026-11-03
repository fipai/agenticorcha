package com.fip.agenticorcha.console.api.v1.builder.agents.service;

import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentStatus;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.CreateAgentRequest;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.OwnerType;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.SkillRefDto;
import com.fip.agenticorcha.console.common.datasource.DataSource;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipAgentClient;
import com.fip.agenticorcha.console.integration.fip.FipAgentConfigClient;
import com.fip.agenticorcha.console.integration.fip.FipAgentWriteClient;
import com.fip.agenticorcha.console.integration.fip.FipSkillClient;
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
    private final FipAgentConfigClient fipAgentConfigClient;
    private final FipAgentWriteClient fipAgentWriteClient;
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
            raw = fipAgentClient.getAgent(id);
        } catch (BizException e) {
            throw e;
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

    /**
     * Create a new agent. Forwards the {@link CreateAgentRequest} payload
     * (via {@link CreateAgentRequest#toMap()}) to fip's
     * {@code POST /api/v1/agents} and normalizes the response through
     * {@link #toAgentDto}. 4xx responses from fip (e.g., 400 validation,
     * 409 conflict) propagate as {@code HttpClientErrorException} and are
     * translated to the appropriate {@link ErrorCode} by the global
     * exception advice.
     */
    public AgentDto createAgent(UserPrincipal principal, CreateAgentRequest req) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (req == null || req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent name is required");
        }
        log.info("createAgent tenant={} name={}", principal.tenantId(), req.name());
        Map<String, Object> raw = fipAgentWriteClient.createAgent(req.toMap());
        return toAgentDto(raw);
    }

    /**
     * Update an existing agent. Same forwarding pattern as
     * {@link #createAgent}; {@code ownerType}/{@code identity}/{@code ownerId}
     * in the request are dropped by {@link CreateAgentRequest#toMap()} since
     * the underlying ORM does not persist them.
     */
    public AgentDto updateAgent(UserPrincipal principal, String id, CreateAgentRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent id is required");
        }
        if (req == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent body is required");
        }
        log.info("updateAgent tenant={} id={}", principal.tenantId(), id);
        Map<String, Object> raw = fipAgentWriteClient.updateAgent(id, req.toMap());
        return toAgentDto(raw);
    }

    /**
     * Delete an agent by id. 204 No Content on success; 404 surfaces as
     * {@link ErrorCode#RESOURCE_NOT_FOUND}.
     */
    public void deleteAgent(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent id is required");
        }
        log.info("deleteAgent tenant={} id={}", principal.tenantId(), id);
        fipAgentWriteClient.deleteAgent(id);
    }

    public Map<String, Object> getAgentConfig(UserPrincipal principal, String id) {
        requireAgentId(id);
        return fipAgentConfigClient.get(id);
    }

    public Map<String, Object> updateAgentConfig(
            UserPrincipal principal, String id, Map<String, Object> body) {
        requireAgentId(id);
        return fipAgentConfigClient.update(id, body == null ? Collections.emptyMap() : body);
    }

    public Map<String, Object> publishAgent(UserPrincipal principal, String id) {
        requireAgentId(id);
        return fipAgentConfigClient.publish(id);
    }

    private static void requireAgentId(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agent id is required");
        }
    }

    // --- normalization ---

    /**
     * Visible for unit tests.
     */
    static AgentDto toAgentDto(Map<String, Object> raw) {
        if (raw == null) {
            return new AgentDto(null, null, "", OwnerType.PLATFORM,
                    null, DEFAULT_VERSION_TYPE, DEFAULT_IDENTITY,
                    AgentStatus.RUNNING, Instant.now(), null);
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
        DataSource dataSource = toDataSource(raw.get("dataSource"));

        return new AgentDto(id, name, description, ownerType, ownerId,
                versionType, identity, status, updatedAt, dataSource);
    }

    /**
     * gateway 侧的 {@code data_source} 列（{@code REAL} / {@code DEMO}）。
     * 读不到时按 REAL 处理 —— 漏写只影响标记，不该把用户资产误标成演示数据。
     */
    private static DataSource toDataSource(Object raw) {
        String value = stringOrNull(raw);
        if (value == null) {
            return DataSource.REAL;
        }
        for (DataSource ds : DataSource.values()) {
            if (ds.name().equalsIgnoreCase(value)) {
                return ds;
            }
        }
        return DataSource.REAL;
    }

    /**
     * Visible for unit tests.
     */
    static SkillRefDto toSkillRefDto(Map<String, Object> raw) {
        if (raw == null) {
            return new SkillRefDto(null, null, null, null, null, Collections.emptyList(), 1);
        }
        List<String> agentIds = readSkillAgentIds(raw);
        int sharedCount = Math.max(1, agentIds.size());
        return new SkillRefDto(
                stringOrNull(raw.get("name")),
                stringOrNull(raw.get("type")),
                stringOrNull(raw.get("display_name")),
                stringOrNull(raw.get("description")),
                stringOrNull(raw.get("version")),
                agentIds,
                sharedCount
        );
    }

    /**
     * Phase P1-A — read {@code agent_ids[]} (or legacy {@code agent_id}) from
     * a skill row. Mirrors {@code SkillService.readAgentIds} but lives here
     * so the agent detail mapping can populate {@code SkillRefDto.agentIds}
     * without a circular import between the two services.
     */
    static List<String> readSkillAgentIds(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        Object arr = raw.get("agent_ids");
        if (arr instanceof List<?> list) {
            List<String> out = new ArrayList<>(list.size());
            for (Object v : list) {
                if (v == null) continue;
                String s = v.toString().trim();
                if (!s.isEmpty()) out.add(s);
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        String single = stringOrNull(raw.get("agent_id"));
        if (single != null && !single.isBlank()) {
            return List.of(single.trim());
        }
        return Collections.emptyList();
    }

    /**
     * Filter the global skill list to skills bound to {@code agentId}.
     *
     * <p><b>Phase P0-A — 共享 skill 修复:</b> gateway 在 {@code agent_ids[]}
     * 中返回 skill 的全部 binding;本方法改用 {@code contains} 匹配,
     * shared skill(如 fast-search 被 5 个 agent 共享)在每个 agent 的
     * detail 都能命中。{@code agent_ids[]} 缺失时回退到单 {@code agent_id}
     * 字符串字段(legacy payload 向后兼容)。
     */
    private static List<SkillRefDto> filterSkillsForAgent(
            List<Map<String, Object>> allSkills, String agentId) {
        if (allSkills == null || allSkills.isEmpty() || agentId == null) {
            return Collections.emptyList();
        }
        List<SkillRefDto> out = new ArrayList<>();
        for (Map<String, Object> raw : allSkills) {
            if (matchesAgent(raw, agentId)) {
                out.add(toSkillRefDto(raw));
            }
        }
        return out;
    }

    /**
     * Phase P0-A — extract agent binding list from a skill row, then
     * check whether {@code agentId} is among them.
     */
    private static boolean matchesAgent(Map<String, Object> raw, String agentId) {
        Object arr = raw.get("agent_ids");
        if (arr instanceof List<?> list) {
            for (Object v : list) {
                if (v != null && agentId.equals(v.toString().trim())) {
                    return true;
                }
            }
        }
        Object single = raw.get("agent_id");
        if (single != null && agentId.equals(single.toString().trim())) {
            return true;
        }
        return false;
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
