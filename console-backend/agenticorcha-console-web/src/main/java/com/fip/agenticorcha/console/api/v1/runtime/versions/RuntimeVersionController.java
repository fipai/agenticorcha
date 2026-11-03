package com.fip.agenticorcha.console.api.v1.runtime.versions;

import com.fip.agenticorcha.console.api.v1.runtime.versions.dto.RuntimeVersionDto;
import com.fip.agenticorcha.console.api.v1.runtime.versions.service.RuntimeVersionService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 6 runtime-versions surface. Reads / writes the {@code runtime_versions}
 * table (V4 migration). Rollback is audit-only — see PHASE6-PLAN §9 risk #6.
 */
@RestController
@RequestMapping("/api/v1/runtime/versions")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class RuntimeVersionController {

    private final RuntimeVersionService runtimeVersionService;

    @GetMapping
    public PageResponse<RuntimeVersionDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return runtimeVersionService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public RuntimeVersionDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return runtimeVersionService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public RuntimeVersionDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("agentId") String agentId,
            @RequestParam("version") String version,
            @RequestParam(value = "compatibility", required = false) String compatibility,
            @RequestParam(value = "active", required = false) Boolean active) {
        return runtimeVersionService.create(principal, agentId, version,
                compatibility, Boolean.TRUE.equals(active));
    }

    @PutMapping("/{id}/rollback")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public RuntimeVersionDto rollback(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return runtimeVersionService.rollback(principal, id);
    }
}
