package com.nxin.agenticorcha.console.api.v1.builder.components.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.agenticorcha.console.api.v1.builder.components.domain.ConsoleComponent;
import com.nxin.agenticorcha.console.api.v1.builder.components.dto.ComponentDto;
import com.nxin.agenticorcha.console.api.v1.builder.components.dto.CreateComponentRequest;
import com.nxin.agenticorcha.console.api.v1.builder.components.repo.ConsoleComponentRepository;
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
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Service for the {@code /api/v1/components*} surface.
 *
 * <p>Phase 4 — backed by the {@code console_components} table; tenant-scoped.
 * Tags are stored as a JSON-serialized string (TEXT) so the Phase 4 wire
 * contract can round-trip without a JSONB binding.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ComponentService {

    private final ConsoleComponentRepository repo;
    private final ObjectMapper objectMapper;

    public PageResponse<ComponentDto> list(UserPrincipal principal, PageRequest pageReq, String typeFilter) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        String tenantId = principal.tenantId();
        List<ConsoleComponent> rows = (typeFilter == null || typeFilter.isBlank())
                ? repo.findByTenantIdOrderByUpdatedAtDesc(tenantId)
                : repo.findByTenantIdAndTypeOrderByUpdatedAtDesc(tenantId, typeFilter);

        long total = rows.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), rows.size());
        int to = Math.min(from + pageReq.pageSize(), rows.size());
        List<ComponentDto> slice = new ArrayList<>(to - from);
        for (ConsoleComponent row : rows.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public ComponentDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "component id is required");
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid component id: " + id);
        }
        ConsoleComponent row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "component not found: " + id));
        return toDto(row);
    }

    @Transactional
    public ComponentDto create(UserPrincipal principal, CreateComponentRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "component name is required");
        }
        if (req.type() == null || req.type().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "component type is required");
        }
        ConsoleComponent row = new ConsoleComponent();
        row.setId(UUID.randomUUID());
        row.setTenantId(principal.tenantId());
        row.setName(req.name());
        row.setType(req.type());
        row.setCategory(req.category());
        row.setContent(req.content());
        row.setDescription(req.description());
        row.setTags(serializeTags(req.tags()));
        row.setPublished(Boolean.TRUE.equals(req.published()));
        row.setAuthor(principal.username());
        ConsoleComponent saved = repo.save(row);
        log.info("createComponent tenant={} id={} name={}", principal.tenantId(), saved.getId(), saved.getName());
        return toDto(saved);
    }

    @Transactional
    public ComponentDto update(UserPrincipal principal, String id, CreateComponentRequest req) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid component id: " + id);
        }
        ConsoleComponent row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "component not found: " + id));
        if (req.name() != null && !req.name().isBlank()) row.setName(req.name());
        if (req.type() != null && !req.type().isBlank()) row.setType(req.type());
        if (req.category() != null) row.setCategory(req.category());
        if (req.content() != null) row.setContent(req.content());
        if (req.description() != null) row.setDescription(req.description());
        if (req.tags() != null) row.setTags(serializeTags(req.tags()));
        if (req.published() != null) row.setPublished(req.published());
        ConsoleComponent saved = repo.save(row);
        log.info("updateComponent tenant={} id={}", principal.tenantId(), saved.getId());
        return toDto(saved);
    }

    @Transactional
    public void delete(UserPrincipal principal, String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid component id: " + id);
        }
        ConsoleComponent row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "component not found: " + id));
        repo.delete(row);
        log.info("deleteComponent tenant={} id={}", principal.tenantId(), id);
    }

    // --- mapping ---

    ComponentDto toDto(ConsoleComponent row) {
        if (row == null) return null;
        return new ComponentDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getName(),
                row.getType(),
                row.getCategory(),
                row.getContent(),
                row.getDescription(),
                deserializeTags(row.getTags()),
                row.isPublished(),
                row.getAuthor(),
                row.getCreatedAt(),
                row.getUpdatedAt()
        );
    }

    private String serializeTags(List<String> tags) {
        if (tags == null) return null;
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (Exception e) {
            log.warn("serializeTags failed; storing empty array: {}", e.getMessage());
            return "[]";
        }
    }

    private List<String> deserializeTags(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(raw, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("deserializeTags failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
}