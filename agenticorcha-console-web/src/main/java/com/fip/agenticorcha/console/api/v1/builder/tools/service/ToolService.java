package com.nxin.agenticorcha.console.api.v1.builder.tools.service;

import com.nxin.agenticorcha.console.api.v1.builder.tools.dto.CreateToolRequest;
import com.nxin.agenticorcha.console.api.v1.builder.tools.dto.ToolDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/tools*} surface.
 *
 * <p>Phase 3 — fip does not yet expose a tools endpoint, so this service
 * returns empty pages + stubs (mirroring Phase 2 dashboard's pattern). Once
 * fip exposes the contract, swap in a {@code FipToolClient} similar to
 * {@code FipSkillClient}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ToolService {

    public PageResponse<ToolDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listTools tenant={}", principal != null ? principal.tenantId() : null);
        // TODO Phase 4: replace with fip call once /api/v1/tools is available.
        List<ToolDto> all = Collections.emptyList();
        return PageResponse.of(all, 0, pageReq.page(), pageReq.pageSize());
    }

    public ToolDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "tool id is required");
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "tool not found: " + id);
    }

    public ToolDto create(UserPrincipal principal, CreateToolRequest req) {
        log.info("createTool (stub) tenant={} name={}", principal.tenantId(), req.name());
        Instant now = Instant.now();
        return new ToolDto(
                "tool-" + System.currentTimeMillis(),
                req.name(),
                req.type(),
                req.endpoint(),
                req.authType(),
                req.schemaRef(),
                req.permissions() == null ? List.of() : req.permissions(),
                req.enabled() != null && req.enabled(),
                now
        );
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "tool id is required");
        }
        log.info("deleteTool (stub) tenant={} id={}", principal.tenantId(), id);
    }

    /** Visible for unit tests. */
    static ToolDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        return new ToolDto(
                String.valueOf(raw.get("id")),
                String.valueOf(raw.get("name")),
                String.valueOf(raw.getOrDefault("type", "http")),
                String.valueOf(raw.getOrDefault("endpoint", "")),
                String.valueOf(raw.getOrDefault("authType", "none")),
                String.valueOf(raw.getOrDefault("schemaRef", "")),
                Collections.emptyList(),
                Boolean.TRUE.equals(raw.get("enabled")),
                Instant.now()
        );
    }
}
