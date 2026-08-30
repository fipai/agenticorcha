package com.fip.agenticorcha.console.api.v1.runtime.logs.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.runtime.logs.domain.RuntimeLog;
import com.fip.agenticorcha.console.api.v1.runtime.logs.dto.LogQueryRequest;
import com.fip.agenticorcha.console.api.v1.runtime.logs.dto.RuntimeLogDto;
import com.fip.agenticorcha.console.api.v1.runtime.logs.repo.RuntimeLogRepository;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
 * Phase 5 service for {@code /api/v1/runtime/logs*}.
 *
 * <p>Reads exclusively from the {@code runtime_logs} table (V3 migration).
 * Always tenant-scoped. The optional filters ({@code level},
 * {@code agentId}, {@code skillId}) are applied via a JPA {@link Specification}
 * so the dynamic where-clause stays composable.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuntimeLogService {

    private static final TypeReference<Map<String, Object>> CONTEXT_TYPE = new TypeReference<>() {};

    private final RuntimeLogRepository repo;
    private final ObjectMapper objectMapper;

    public PageResponse<RuntimeLogDto> list(
            UserPrincipal principal, LogQueryRequest query) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (query == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "query is required");
        }
        Instant from = query.from() != null ? query.from() : Instant.now().minusSeconds(86_400);
        Instant to = query.to() != null ? query.to() : Instant.now();
        if (to.isBefore(from)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "to must be >= from");
        }
        int page = query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query.pageSize() == null || query.pageSize() < 1 ? 20
                : Math.min(query.pageSize(), 100);

        Pageable pageable = PageRequest.of(page - 1, pageSize,
                Sort.by(Sort.Direction.DESC, "timestamp"));
        Specification<RuntimeLog> spec = buildSpec(principal.tenantId(), from, to, query);
        Page<RuntimeLog> rows = repo.findAll(spec, pageable);

        List<RuntimeLogDto> items = new ArrayList<>(rows.getNumberOfElements());
        for (RuntimeLog row : rows.getContent()) {
            items.add(toDto(row));
        }
        return PageResponse.of(items, rows.getTotalElements(), page, pageSize);
    }

    public RuntimeLogDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "log id is required");
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid log id: " + id);
        }
        RuntimeLog row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "log not found: " + id));
        return toDto(row);
    }

    private static Specification<RuntimeLog> buildSpec(
            String tenantId, Instant from, Instant to, LogQueryRequest q) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));
            predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"), from));
            predicates.add(cb.lessThan(root.get("timestamp"), to));
            if (q.level() != null && !q.level().isBlank()) {
                predicates.add(cb.equal(root.get("level"), q.level()));
            }
            if (q.agentId() != null && !q.agentId().isBlank()) {
                predicates.add(cb.equal(root.get("agentId"), q.agentId()));
            }
            if (q.skillId() != null && !q.skillId().isBlank()) {
                predicates.add(cb.equal(root.get("skillId"), q.skillId()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    RuntimeLogDto toDto(RuntimeLog row) {
        if (row == null) return null;
        return new RuntimeLogDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getTimestamp(),
                row.getLevel(),
                row.getAgentId(),
                row.getSkillId(),
                row.getTenantId(),
                row.getMessage(),
                row.getStackTrace(),
                deserializeContext(row.getContext())
        );
    }

    private Map<String, Object> deserializeContext(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(raw, CONTEXT_TYPE);
        } catch (Exception e) {
            log.warn("deserialize context failed; returning empty map: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }
}