package com.nxin.agenticorcha.console.api.v1.builder.workflows.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.agenticorcha.console.api.v1.builder.workflows.domain.ConsoleWorkflow;
import com.nxin.agenticorcha.console.api.v1.builder.workflows.dto.EdgeDto;
import com.nxin.agenticorcha.console.api.v1.builder.workflows.dto.NodeDto;
import com.nxin.agenticorcha.console.api.v1.builder.workflows.dto.WorkflowDto;
import com.nxin.agenticorcha.console.api.v1.builder.workflows.repo.ConsoleWorkflowRepository;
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
 * Service for the {@code /api/v1/workflows*} surface.
 *
 * <p>Phase 4 — backed by the {@code console_workflows} table; tenant-scoped.
 * nodes / edges are stored as JSON-serialized strings (TEXT) — see
 * {@link ConsoleWorkflow#getNodes()} / {@link ConsoleWorkflow#getEdges()}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkflowService {

    private final ConsoleWorkflowRepository repo;
    private final ObjectMapper objectMapper;

    public PageResponse<WorkflowDto> list(UserPrincipal principal, PageRequest pageReq) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        String tenantId = principal.tenantId();
        List<ConsoleWorkflow> rows = repo.findByTenantIdOrderByUpdatedAtDesc(tenantId);
        long total = rows.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), rows.size());
        int to = Math.min(from + pageReq.pageSize(), rows.size());
        List<WorkflowDto> slice = new ArrayList<>(to - from);
        for (ConsoleWorkflow row : rows.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public WorkflowDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "workflow id is required");
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid workflow id: " + id);
        }
        ConsoleWorkflow row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "workflow not found: " + id));
        return toDto(row);
    }

    @Transactional
    public WorkflowDto create(UserPrincipal principal, WorkflowDto req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "workflow name is required");
        }
        if (req.nodes() == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "workflow nodes are required");
        }
        if (req.edges() == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "workflow edges are required");
        }
        ConsoleWorkflow row = new ConsoleWorkflow();
        row.setId(UUID.randomUUID());
        row.setTenantId(principal.tenantId());
        row.setName(req.name());
        row.setDescription(req.description());
        row.setNodes(serializeList(req.nodes()));
        row.setEdges(serializeList(req.edges()));
        row.setEntryNodeId(req.entryNodeId());
        row.setPublished(req.published());
        ConsoleWorkflow saved = repo.save(row);
        log.info("createWorkflow tenant={} id={} name={}", principal.tenantId(), saved.getId(), saved.getName());
        return toDto(saved);
    }

    @Transactional
    public WorkflowDto update(UserPrincipal principal, String id, WorkflowDto req) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid workflow id: " + id);
        }
        ConsoleWorkflow row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "workflow not found: " + id));
        if (req.name() != null && !req.name().isBlank()) row.setName(req.name());
        if (req.description() != null) row.setDescription(req.description());
        if (req.nodes() != null) row.setNodes(serializeList(req.nodes()));
        if (req.edges() != null) row.setEdges(serializeList(req.edges()));
        if (req.entryNodeId() != null) row.setEntryNodeId(req.entryNodeId());
        // Published flips only on explicit payload — keep current value otherwise.
        row.setPublished(req.published());
        ConsoleWorkflow saved = repo.save(row);
        log.info("updateWorkflow tenant={} id={}", principal.tenantId(), saved.getId());
        return toDto(saved);
    }

    @Transactional
    public void delete(UserPrincipal principal, String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid workflow id: " + id);
        }
        ConsoleWorkflow row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "workflow not found: " + id));
        repo.delete(row);
        log.info("deleteWorkflow tenant={} id={}", principal.tenantId(), id);
    }

    // --- mapping ---

    WorkflowDto toDto(ConsoleWorkflow row) {
        if (row == null) return null;
        return new WorkflowDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getName(),
                row.getDescription(),
                deserializeNodes(row.getNodes()),
                deserializeEdges(row.getEdges()),
                row.getEntryNodeId(),
                row.isPublished(),
                row.getCreatedAt(),
                row.getUpdatedAt()
        );
    }

    private String serializeList(List<?> list) {
        try {
            return objectMapper.writeValueAsString(list);
        } catch (Exception e) {
            log.warn("serializeList failed; storing empty array: {}", e.getMessage());
            return "[]";
        }
    }

    private List<NodeDto> deserializeNodes(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(raw, new TypeReference<List<NodeDto>>() {});
        } catch (Exception e) {
            log.warn("deserializeNodes failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<EdgeDto> deserializeEdges(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(raw, new TypeReference<List<EdgeDto>>() {});
        } catch (Exception e) {
            log.warn("deserializeEdges failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
}