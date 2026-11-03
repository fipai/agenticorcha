package com.fip.agenticorcha.console.api.v1.builder.skills.service;

import com.fip.agenticorcha.console.api.v1.builder.skills.dto.CreateSkillRequest;
import com.fip.agenticorcha.console.api.v1.builder.skills.dto.SkillDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipSkillClient;
import com.fip.agenticorcha.console.integration.fip.FipSkillWriteClient;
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
 * Service for the {@code /api/v1/skills*} surface.
 *
 * <p>The read endpoints proxy fip's {@code /api/v1/skills} (via
 * {@link FipSkillClient}) and normalize the {@code Map<String,Object>}
 * rows into {@link SkillDto}. Write endpoints (POST/PUT/DELETE) are
 * forwarded through {@link FipSkillWriteClient}; transport and upstream
 * errors are normalized by the integration client.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillService {

    private final FipSkillClient fipSkillClient;
    private final FipSkillWriteClient fipSkillWriteClient;

    public PageResponse<SkillDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listSkills tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListSkills();
        List<SkillDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            all.add(toSkillDto(entry));
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public SkillDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        // Phase 3: fip's /api/v1/skills/{id} is not yet stable; we filter the
        // list instead. The controller contract is identical.
        List<Map<String, Object>> raw = safeListSkills();
        for (Map<String, Object> row : raw) {
            Object rowId = row.get("skill_id");
            if (rowId == null) rowId = row.get("id");
            if (rowId != null && id.equals(rowId.toString())) {
                return toSkillDto(row);
            }
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "skill not found: " + id);
    }

    /**
     * 共享 skill 的反向绑定 —— 哪些智能体挂了这个 skill。
     *
     * <p>gateway 返回的是绑定 agent 的完整 serialize 输出(含 {@code dataSource}),
     * 原样透传,前端不必再交叉引用 {@code /api/v1/agents}。
     */
    public List<Map<String, Object>> listBindings(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        try {
            return fipSkillClient.listSkillBindings(id);
        } catch (HttpClientErrorException.NotFound nf) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "skill not found: " + id);
        }
    }

    public SkillDto create(UserPrincipal principal, CreateSkillRequest req) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (req == null || req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill name is required");
        }
        log.info("createSkill tenant={} name={}", principal.tenantId(), req.name());
        Map<String, Object> raw = fipSkillWriteClient.createSkill(req.toMap());
        return toSkillDto(raw);
    }

    public SkillDto update(UserPrincipal principal, String id, CreateSkillRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        if (req == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill body is required");
        }
        log.info("updateSkill tenant={} id={}", principal.tenantId(), id);
        Map<String, Object> raw = fipSkillWriteClient.updateSkill(id, req.toMap());
        return toSkillDto(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        log.info("deleteSkill tenant={} id={}", principal.tenantId(), id);
        fipSkillWriteClient.deleteSkill(id);
    }

    // --- normalization ---

    static SkillDto toSkillDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new SkillDto(null, null, null, null, "", null, null, 0,
                    null, null, Collections.emptyList(), null);
        }
        Object idRaw = raw.get("skill_id");
        if (idRaw == null) idRaw = raw.get("id");
        Object bindings = raw.get("binding_count");
        int bindingCount = 0;
        if (bindings instanceof Number n) {
            bindingCount = n.intValue();
        } else if (bindings instanceof String s) {
            try {
                bindingCount = Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                bindingCount = 0;
            }
        }
        // 没有的事实来源就是 null —— 不拿 Instant.now() 冒充创建/更新时间
        return new SkillDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("name")),
                stringOrNull(raw.get("type")),
                stringOrNull(raw.get("display_name")),
                stringOrDefault(raw.get("description"), ""),
                stringOrNull(raw.get("version")),
                stringOrNull(raw.get("author")),
                bindingCount,
                toInstant(raw.get("created_at")),
                toInstant(raw.get("updated_at")),
                readAgentIds(raw),
                stringOrNull(raw.get("dataSource"))
        );
    }

    /**
     * Phase P0-A — read the multi-binding agent_ids[] list.
     *
     * <p>Priority:
     * <ol>
     *   <li>{@code agent_ids[]} array (gateway Phase P0-A+, all bindings);</li>
     *   <li>{@code agent_id} string fallback (legacy payload / single binding);</li>
     *   <li>empty list when neither is present.</li>
     * </ol>
     * Items are normalized to trimmed non-blank strings; nulls are skipped.
     */
    static List<String> readAgentIds(Map<String, Object> raw) {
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

    private List<Map<String, Object>> safeListSkills() {
        try {
            return fipSkillClient.listSkills();
        } catch (BizException e) {
            log.warn("fip listSkills failed; returning empty: {}", e.getMessage());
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
