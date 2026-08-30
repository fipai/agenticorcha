package com.nxin.agenticorcha.console.api.v1.platform.permissions;

import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.CreateRoleRequest;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.PermissionDto;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.RoleDto;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.service.PermissionService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Phase 6 platform-permissions surface.
 *
 * <p>Read-only catalog of permissions + CRUD for roles. Per PHASE6-PLAN
 * §7 + §9 risk #5, role mutations do NOT refresh JWT claims — that is
 * Phase 7 work.
 */
@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class PermissionController {

    private final PermissionService permissionService;

    @GetMapping
    public List<PermissionDto> catalog() {
        return permissionService.catalog();
    }

    @GetMapping("/{id}")
    public PermissionDto get(@PathVariable("id") String id) {
        return permissionService.get(id);
    }

    @GetMapping("/roles")
    public PageResponse<RoleDto> listRoles(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return permissionService.listRoles(principal, pageReq);
    }

    @GetMapping("/roles/{id}")
    public RoleDto getRole(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return permissionService.getRole(principal, id);
    }

    @PostMapping("/roles")
    public RoleDto createRole(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateRoleRequest req) {
        return permissionService.createRole(principal, req);
    }

    @PutMapping("/roles/{id}")
    public RoleDto updateRole(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateRoleRequest req) {
        return permissionService.updateRole(principal, id, req);
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAnyRole('owner')")
    public ResponseEntity<Void> deleteRole(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        permissionService.deleteRole(principal, id);
        return ResponseEntity.noContent().build();
    }
}
