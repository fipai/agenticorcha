package com.nxin.agenticorcha.console.api.v1.builder.skills.service;

import com.nxin.agenticorcha.console.api.v1.builder.skills.dto.CreateSkillRequest;
import com.nxin.agenticorcha.console.api.v1.builder.skills.dto.SkillDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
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
 * Service for the {@code /api/v1/skills*} surface.
 *
 * <p>For Phase 3 the read endpoints proxy fip's {@code /api/v1/skills}
 * (via {@link FipSkillClient}) and normalize the {@code Map<String,Object>}
 * rows into {@link SkillDto}. Write endpoints (POST/PUT/DELETE) are
 * acknowledged locally — fip does not yet expose these mutations so we
 * respond with a deterministic stub body to keep the frontend flow working.
 * TODO: wire writes to fip once its contract lands.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillService {

    private final FipSkillClient fipSkillClient;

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

    public SkillDto create(UserPrincipal principal, CreateSkillRequest req) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        // TODO Phase 4: forward to fip POST /api/v1/skills
        log.info("createSkill (stub) tenant={} name={}", principal.tenantId(), req.name());
        Instant now = Instant.now();
        return new SkillDto(
                "skill-" + System.currentTimeMillis(),
                req.name(),
                req.type(),
                req.displayName(),
                req.description() == null ? "" : req.description(),
                req.version(),
                req.author(),
                0,
                now,
                now
        );
    }

    public SkillDto update(UserPrincipal principal, String id, CreateSkillRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        // TODO Phase 4: forward to fip PUT /api/v1/skills/{id}
        log.info("updateSkill (stub) tenant={} id={}", principal.tenantId(), id);
        Instant now = Instant.now();
        return new SkillDto(
                id,
                req.name(),
                req.type(),
                req.displayName(),
                req.description() == null ? "" : req.description(),
                req.version(),
                req.author(),
                0,
                now,
                now
        );
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "skill id is required");
        }
        // TODO Phase 4: forward to fip DELETE /api/v1/skills/{id}
        log.info("deleteSkill (stub) tenant={} id={}", principal.tenantId(), id);
    }

    // --- normalization ---

    static SkillDto toSkillDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new SkillDto(null, null, null, null, "", null, null, 0,
                    Instant.now(), Instant.now());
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
        Instant createdAt = toInstant(raw.get("created_at"));
        if (createdAt == null) createdAt = Instant.now();
        Instant updatedAt = toInstant(raw.get("updated_at"));
        if (updatedAt == null) updatedAt = Instant.now();
        return new SkillDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("name")),
                stringOrNull(raw.get("type")),
                stringOrNull(raw.get("display_name")),
                stringOrDefault(raw.get("description"), ""),
                stringOrNull(raw.get("version")),
                stringOrNull(raw.get("author")),
                bindingCount,
                createdAt,
                updatedAt
        );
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
