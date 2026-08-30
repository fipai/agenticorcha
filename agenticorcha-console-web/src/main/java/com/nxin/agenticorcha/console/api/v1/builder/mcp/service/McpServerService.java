package com.nxin.agenticorcha.console.api.v1.builder.mcp.service;

import com.nxin.agenticorcha.console.api.v1.builder.mcp.dto.CreateMcpServerRequest;
import com.nxin.agenticorcha.console.api.v1.builder.mcp.dto.McpServerDto;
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
 * Service for the {@code /api/v1/mcp/servers*} surface.
 *
 * <p>Phase 3 — fip has no MCP servers endpoint yet, so this service returns
 * empty pages + stubs.
 * TODO Phase 4: wire to fip MCP servers endpoint.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class McpServerService {

    public PageResponse<McpServerDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listMcpServers tenant={}", principal != null ? principal.tenantId() : null);
        return PageResponse.of(Collections.<McpServerDto>emptyList(), 0, pageReq.page(), pageReq.pageSize());
    }

    public McpServerDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "mcp server not found: " + id);
    }

    public McpServerDto create(UserPrincipal principal, CreateMcpServerRequest req) {
        log.info("createMcpServer (stub) tenant={} name={}", principal.tenantId(), req.name());
        Instant now = Instant.now();
        return new McpServerDto(
                "mcp-" + System.currentTimeMillis(),
                req.name(),
                req.transport(),
                req.command(),
                req.args() == null ? List.of() : req.args(),
                req.env() == null ? Map.of() : req.env(),
                "disconnected",
                now
        );
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        log.info("deleteMcpServer (stub) tenant={} id={}", principal.tenantId(), id);
    }

    /** Visible for unit tests. */
    static McpServerDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        return new McpServerDto(
                String.valueOf(raw.get("id")),
                String.valueOf(raw.get("name")),
                String.valueOf(raw.getOrDefault("transport", "stdio")),
                String.valueOf(raw.getOrDefault("command", "")),
                Collections.emptyList(),
                Collections.emptyMap(),
                String.valueOf(raw.getOrDefault("status", "disconnected")),
                Instant.now()
        );
    }
}
