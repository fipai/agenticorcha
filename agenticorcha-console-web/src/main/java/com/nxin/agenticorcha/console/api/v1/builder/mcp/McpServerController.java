package com.nxin.agenticorcha.console.api.v1.builder.mcp;

import com.nxin.agenticorcha.console.api.v1.builder.mcp.dto.CreateMcpServerRequest;
import com.nxin.agenticorcha.console.api.v1.builder.mcp.dto.McpServerDto;
import com.nxin.agenticorcha.console.api.v1.builder.mcp.service.McpServerService;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 3 builder-mcp surface.
 */
@RestController
@RequestMapping("/api/v1/mcp/servers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class McpServerController {

    private final McpServerService mcpService;

    @GetMapping
    public PageResponse<McpServerDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return mcpService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public McpServerDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return mcpService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public McpServerDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateMcpServerRequest req) {
        return mcpService.create(principal, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        mcpService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
