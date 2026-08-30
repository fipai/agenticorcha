package com.nxin.agenticorcha.console.api.v1.platform.tenants.service;

import com.nxin.agenticorcha.console.api.v1.platform.tenants.domain.PlatformTenant;
import com.nxin.agenticorcha.console.api.v1.platform.tenants.dto.CreateTenantRequest;
import com.nxin.agenticorcha.console.api.v1.platform.tenants.dto.TenantDto;
import com.nxin.agenticorcha.console.api.v1.platform.tenants.repo.PlatformTenantRepository;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Phase 6 service for {@code /api/v1/tenants*}.
 *
 * <p>Tenants are global (cross-tenant by design). Soft-delete via
 * {@code deleted} + {@code deleted_at}; the service hides soft-deleted
 * tenants from list/get responses.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenantService {

    private final PlatformTenantRepository repo;

    public PageResponse<TenantDto> list(UserPrincipal principal, PageRequest pageReq, boolean includeDeleted) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        List<PlatformTenant> all = includeDeleted
                ? repo.findAllByOrderByCreatedAtDesc()
                : repo.findByDeletedFalseOrderByCreatedAtDesc();
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<TenantDto> slice = new ArrayList<>(to - from);
        for (PlatformTenant row : all.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public TenantDto get(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformTenant row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "tenant not found: " + id));
        if (row.isDeleted()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "tenant not found: " + id);
        }
        return toDto(row);
    }

    @Transactional
    public TenantDto create(UserPrincipal principal, CreateTenantRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "tenant name is required");
        }
        PlatformTenant row = new PlatformTenant();
        row.setId(UUID.randomUUID());
        row.setName(req.name());
        row.setSubscriptionTier(req.subscriptionTier());
        if (req.agentLimit() != null) {
            row.setAgentLimit(req.agentLimit().intValue());
        }
        if (req.tokenQuotaPerMonth() != null) {
            row.setTokenQuotaPerMonth(req.tokenQuotaPerMonth());
        }
        PlatformTenant saved = repo.save(row);
        log.info("createTenant principal={} id={} name={}", principal.username(), saved.getId(), saved.getName());
        return toDto(saved);
    }

    @Transactional
    public TenantDto update(UserPrincipal principal, String id, CreateTenantRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformTenant row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "tenant not found: " + id));
        if (row.isDeleted()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "tenant not found: " + id);
        }
        if (req.name() != null && !req.name().isBlank()) row.setName(req.name());
        if (req.subscriptionTier() != null) row.setSubscriptionTier(req.subscriptionTier());
        if (req.agentLimit() != null) row.setAgentLimit(req.agentLimit().intValue());
        if (req.tokenQuotaPerMonth() != null) row.setTokenQuotaPerMonth(req.tokenQuotaPerMonth());
        PlatformTenant saved = repo.save(row);
        log.info("updateTenant id={} name={}", saved.getId(), saved.getName());
        return toDto(saved);
    }

    /**
     * Soft-delete: sets {@code deleted} = true and stamps
     * {@code deleted_at}. The row is preserved for a 30-day retention
     * window (PHASE6-PLAN §2.4 + §9 risk #1). After 30 days a scheduled
     * job (Phase 7) purges soft-deleted rows.
     */
    @Transactional
    public void delete(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformTenant row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "tenant not found: " + id));
        if (row.isDeleted()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "tenant not found: " + id);
        }
        row.setDeleted(true);
        row.setDeletedAt(Instant.now());
        repo.save(row);
        log.info("softDeleteTenant id={} name={}", row.getId(), row.getName());
    }

    TenantDto toDto(PlatformTenant row) {
        if (row == null) return null;
        return new TenantDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getName(),
                row.getSubscriptionTier(),
                row.getAgentLimit(),
                row.getTokenQuotaPerMonth(),
                row.getTokenUsed(),
                row.isDeleted(),
                row.getCreatedAt()
        );
    }

    private static UUID parseId(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "tenant id is required");
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid tenant id: " + id);
        }
    }
}
