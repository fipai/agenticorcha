package com.fip.agenticorcha.console.api.v1.platform.audit.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import com.fip.agenticorcha.console.api.v1.platform.audit.dto.AuditLogDto;
import com.fip.agenticorcha.console.api.v1.platform.audit.repo.AuditLogRepository;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 6 service for {@code /api/v1/audit/logs*}.
 *
 * <p>Cross-tenant by design (admin/owner only) — no {@code tenantId}
 * predicate is applied; the {@code tenantId} query param is a filter
 * for admins who want to drill into a specific tenant. Dynamic filters
 * are applied via a JPA {@link Specification} so the where-clause
 * composes safely — same pattern as
 * {@code RuntimeLogService.buildSpec}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final AuditLogRepository repo;
    private final ObjectMapper objectMapper;

    public PageResponse<AuditLogDto> list(
            UserPrincipal principal,
            AuditQuery query) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (query == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "query is required");
        }
        Instant from = query.from() != null ? query.from() : Instant.now().minusSeconds(7 * 86_400);
        Instant to = query.to() != null ? query.to() : Instant.now();
        if (to.isBefore(from)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "to must be >= from");
        }
        int page = query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query.pageSize() == null || query.pageSize() < 1 ? 20
                : Math.min(query.pageSize(), 100);
        Pageable pageable = org.springframework.data.domain.PageRequest.of(page - 1, pageSize,
                Sort.by(Sort.Direction.DESC, "timestamp"));
        Specification<AuditLog> spec = buildSpec(from, to, query);
        Page<AuditLog> rows = repo.findAll(spec, pageable);

        List<AuditLogDto> items = new ArrayList<>(rows.getNumberOfElements());
        for (AuditLog row : rows.getContent()) {
            items.add(toDto(row));
        }
        return PageResponse.of(items, rows.getTotalElements(), page, pageSize);
    }

    /**
     * Action vocabulary present in the table — the UI's action filter is
     * built from this so it can only offer actions that really exist.
     */
    public List<String> listActions(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        return repo.findDistinctActions();
    }

    public AuditLogDto get(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "audit log id is required");
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid audit log id: " + id);
        }
        AuditLog row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "audit log not found: " + id));
        return toDto(row);
    }

    private static Specification<AuditLog> buildSpec(Instant from, Instant to, AuditQuery q) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"), from));
            predicates.add(cb.lessThan(root.get("timestamp"), to));
            if (q.actorId() != null && !q.actorId().isBlank()) {
                predicates.add(cb.equal(root.get("actorId"), q.actorId()));
            }
            if (q.action() != null && !q.action().isBlank()) {
                predicates.add(cb.equal(root.get("action"), q.action()));
            }
            if (q.resource() != null && !q.resource().isBlank()) {
                predicates.add(cb.equal(root.get("resource"), q.resource()));
            }
            if (q.tenantId() != null && !q.tenantId().isBlank()) {
                predicates.add(cb.equal(root.get("tenantId"), q.tenantId()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public AuditLogDto toDto(AuditLog row) {
        if (row == null) return null;
        return new AuditLogDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getTimestamp(),
                row.getActorId(),
                row.getActorName(),
                row.getAction(),
                row.getOutcome(),
                row.getResource(),
                row.getResourceId(),
                row.getTenantId(),
                row.getTenantUuid(),
                deserializeState(row.getBeforeState()),
                deserializeState(row.getAfterState()),
                row.getIpAddress(),
                row.getUserAgent()
        );
    }

    private Map<String, Object> deserializeState(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(raw, MAP_TYPE);
        } catch (Exception e) {
            log.warn("deserializeState failed; returning empty: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }
}
