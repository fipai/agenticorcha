package com.nxin.agenticorcha.console.api.v1.runtime.versions.service;

import com.nxin.agenticorcha.console.api.v1.runtime.versions.domain.RuntimeVersion;
import com.nxin.agenticorcha.console.api.v1.runtime.versions.dto.RuntimeVersionDto;
import com.nxin.agenticorcha.console.api.v1.runtime.versions.repo.RuntimeVersionRepository;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Phase 6 service for {@code /api/v1/runtime/versions*}.
 *
 * <p>Global table (no tenant scope — operator-managed). Rollback is
 * audit-only: per PHASE6-PLAN §9 risk #6, "rollback 仅记录意图（写 audit log），
 * 不实际触发 reload；Phase 7 再接 fip admin/reload-config".
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuntimeVersionService {

    private static final Set<String> COMPATIBILITY_VALUES = Set.of(
            "compatible", "breaking", "deprecated");

    private final RuntimeVersionRepository repo;

    public PageResponse<RuntimeVersionDto> list(UserPrincipal principal, PageRequest pageReq) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        List<RuntimeVersion> all = repo.findAllByOrderByReleasedAtDesc();
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<RuntimeVersionDto> slice = new ArrayList<>(to - from);
        for (RuntimeVersion row : all.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public RuntimeVersionDto get(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        RuntimeVersion row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "version not found: " + id));
        return toDto(row);
    }

    @Transactional
    public RuntimeVersionDto create(UserPrincipal principal, String agentId, String version,
                                     String compatibility, boolean active) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (agentId == null || agentId.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "agentId is required");
        }
        if (version == null || version.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "version is required");
        }
        String compat = compatibility == null ? "compatible" : compatibility;
        if (!COMPATIBILITY_VALUES.contains(compat)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR,
                    "invalid compatibility: " + compatibility);
        }
        RuntimeVersion row = new RuntimeVersion();
        row.setId(UUID.randomUUID());
        row.setAgentId(agentId);
        row.setVersion(version);
        row.setCompatibility(compat);
        row.setActive(active);
        row.setAuthor(principal.username());
        RuntimeVersion saved = repo.save(row);
        log.info("createRuntimeVersion tenant={} id={} agent={} version={}",
                principal.tenantId(), saved.getId(), agentId, version);
        return toDto(saved);
    }

    /**
     * Phase 6 rollback is a stub — see PHASE6-PLAN §9 risk #6. We
     * deactivate the previous "active" version for the same agent and
     * activate the requested one, but do NOT call fip
     * {@code /admin/reload-config}. Phase 7 wires that up.
     */
    @Transactional
    public RuntimeVersionDto rollback(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        RuntimeVersion target = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "version not found: " + id));
        List<RuntimeVersion> sameAgent = repo.findByAgentIdOrderByReleasedAtDesc(target.getAgentId());
        for (RuntimeVersion v : sameAgent) {
            if (v.isActive() && !v.getId().equals(target.getId())) {
                v.setActive(false);
                repo.save(v);
            }
        }
        target.setActive(true);
        RuntimeVersion saved = repo.save(target);
        log.info("rollbackRuntimeVersion tenant={} id={} agent={} (Phase 6: audit only — fip reload is Phase 7)",
                principal.tenantId(), saved.getId(), saved.getAgentId());
        return toDto(saved);
    }

    RuntimeVersionDto toDto(RuntimeVersion row) {
        if (row == null) return null;
        return new RuntimeVersionDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getAgentId(),
                row.getVersion(),
                row.getCompatibility(),
                row.isActive(),
                row.getReleasedAt(),
                row.getAuthor()
        );
    }

    private static UUID parseId(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "version id is required");
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid version id: " + id);
        }
    }
}
