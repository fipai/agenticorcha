package com.nxin.agenticorcha.console.api.v1.platform.tenants;

import com.nxin.agenticorcha.console.api.v1.platform.tenants.dto.CreateTenantRequest;
import com.nxin.agenticorcha.console.api.v1.platform.tenants.dto.TenantDto;
import com.nxin.agenticorcha.console.api.v1.platform.tenants.service.TenantService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 6 platform-tenants surface. Cross-tenant by design; soft-delete
 * preserves rows for a 30-day window (PHASE6-PLAN §9 risk #1).
 */
@RestController
@RequestMapping("/api/v1/tenants")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class TenantController {

    private final TenantService tenantService;

    @GetMapping
    public PageResponse<TenantDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq,
            @RequestParam(value = "includeDeleted", required = false) Boolean includeDeleted) {
        return tenantService.list(principal, pageReq, Boolean.TRUE.equals(includeDeleted));
    }

    @GetMapping("/{id}")
    public TenantDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return tenantService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('owner')")
    public TenantDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateTenantRequest req) {
        return tenantService.create(principal, req);
    }

    @PutMapping("/{id}")
    public TenantDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateTenantRequest req) {
        return tenantService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        tenantService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
