package com.fip.agenticorcha.console.api.v1.builder.mcp.service;

import com.fip.agenticorcha.console.api.v1.builder.mcp.dto.CreateMcpServerRequest;
import com.fip.agenticorcha.console.api.v1.builder.mcp.dto.McpServerDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipMcpClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/mcp/servers*} surface.
 *
 * <p>Phase P2-A.2 — delegates to {@link FipMcpClient} (gateway owns the MCP
 * server registry).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class McpServerService {

    private final FipMcpClient fipMcpClient;

    public PageResponse<McpServerDto> list(UserPrincipal principal, PageRequest pageReq) {
        List<Map<String, Object>> raw = fipMcpClient.listMcpServers();
        List<McpServerDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> r : raw) {
            McpServerDto dto = fromRaw(r);
            if (dto != null) all.add(dto);
        }
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public McpServerDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        Map<String, Object> raw = fipMcpClient.getMcpServer(id);
        if (raw == null || raw.isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "mcp server not found: " + id);
        }
        return fromRaw(raw);
    }

    public McpServerDto create(UserPrincipal principal, CreateMcpServerRequest req) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", req.name());
        body.put("displayName", req.displayName() == null ? req.name() : req.displayName());
        body.put("description", req.description());
        body.put("transport", req.transport());
        body.put("url", req.url());
        body.put("envConfig", req.envConfig() == null ? Map.of() : req.envConfig());
        body.put("tools", req.tools() == null ? List.of() : req.tools());
        body.put("enabled", req.enabled() == null ? Boolean.TRUE : req.enabled());
        log.info("createMcpServer tenant={} name={}", principal != null ? principal.tenantId() : null, req.name());
        Map<String, Object> raw = fipMcpClient.createMcpServer(body);
        return fromRaw(raw);
    }

    public McpServerDto update(UserPrincipal principal, String id, CreateMcpServerRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        Map<String, Object> body = new HashMap<>();
        if (req.displayName() != null) body.put("displayName", req.displayName());
        if (req.description() != null) body.put("description", req.description());
        if (req.transport() != null) body.put("transport", req.transport());
        if (req.url() != null) body.put("url", req.url());
        if (req.envConfig() != null) body.put("envConfig", req.envConfig());
        if (req.tools() != null) body.put("tools", req.tools());
        if (req.enabled() != null) body.put("enabled", req.enabled());
        log.info("updateMcpServer tenant={} id={}", principal != null ? principal.tenantId() : null, id);
        Map<String, Object> raw = fipMcpClient.updateMcpServer(id, body);
        return fromRaw(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        log.info("deleteMcpServer tenant={} id={}", principal != null ? principal.tenantId() : null, id);
        fipMcpClient.deleteMcpServer(id);
    }

    public McpServerDto check(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "mcp id is required");
        }
        Map<String, Object> raw = fipMcpClient.checkMcpServer(id);
        return fromRaw(raw);
    }

    /** Visible for unit tests. */
    @SuppressWarnings("unchecked")
    static McpServerDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        return new McpServerDto(
                str(raw.get("id")),
                str(raw.get("name")),
                str(raw.get("displayName")),
                str(raw.get("description")),
                str(raw.getOrDefault("transport", "stdio")),
                str(raw.get("url")),
                raw.get("envConfig") instanceof Map ? (Map<String, Object>) raw.get("envConfig") : new HashMap<>(),
                raw.get("tools") instanceof List ? (List<Map<String, Object>>) raw.get("tools") : List.of(),
                Boolean.TRUE.equals(raw.get("enabled")),
                str(raw.getOrDefault("status", "unknown")),
                str(raw.get("lastCheckAt")),
                str(raw.get("lastError")),
                str(raw.get("createdAt")),
                str(raw.get("updatedAt")),
                null,
                List.of(),
                new HashMap<>()
        );
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
