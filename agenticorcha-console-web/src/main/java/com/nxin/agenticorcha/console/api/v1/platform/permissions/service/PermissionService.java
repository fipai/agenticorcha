package com.nxin.agenticorcha.console.api.v1.platform.permissions.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.domain.PlatformRole;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.CreateRoleRequest;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.PermissionDto;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.dto.RoleDto;
import com.nxin.agenticorcha.console.api.v1.platform.permissions.repo.PlatformRoleRepository;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Phase 6 service for {@code /api/v1/permissions*}.
 *
 * <p>The permission catalog is a static, compile-time list (no PG table).
 * Roles ARE persisted in {@code platform_roles} — and they reference
 * permission ids from the catalog. Per PHASE6-PLAN §9 risk #5 + §7
 * constraint #7, mutations to roles do NOT actually refresh JWT claims
 * (Phase 7 work).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PermissionService {

    /**
     * The (resource, action) catalog. Insert-only, do not change ids once
     * published — they end up persisted on {@code PlatformRole.permissions}
     * and broken ids would orphan the role.
     */
    public static final List<PermissionDto> PERMISSION_CATALOG = List.of(
            new PermissionDto("agent.read", "agent", "read", "View agent configurations"),
            new PermissionDto("agent.write", "agent", "write", "Create or update agents"),
            new PermissionDto("agent.delete", "agent", "delete", "Delete agents"),
            new PermissionDto("agent.admin", "agent", "admin", "Full agent control"),
            new PermissionDto("skill.read", "skill", "read", "View skills"),
            new PermissionDto("skill.write", "skill", "write", "Create or update skills"),
            new PermissionDto("skill.delete", "skill", "delete", "Delete skills"),
            new PermissionDto("skill.admin", "skill", "admin", "Full skill control"),
            new PermissionDto("tenant.read", "tenant", "read", "View tenants"),
            new PermissionDto("tenant.write", "tenant", "write", "Create or update tenants"),
            new PermissionDto("tenant.delete", "tenant", "delete", "Delete tenants"),
            new PermissionDto("tenant.admin", "tenant", "admin", "Full tenant control"),
            new PermissionDto("user.read", "user", "read", "View users"),
            new PermissionDto("user.write", "user", "write", "Create or update users"),
            new PermissionDto("user.delete", "user", "delete", "Delete users"),
            new PermissionDto("user.admin", "user", "admin", "Full user control"),
            new PermissionDto("audit.read", "audit", "read", "View audit logs"),
            new PermissionDto("audit.export", "audit", "export", "Export audit logs")
    );

    private static final TypeReference<List<String>> LIST_TYPE = new TypeReference<>() {};

    private final PlatformRoleRepository repo;
    private final ObjectMapper objectMapper;

    /** Static catalog — returns the same instance every call. */
    public List<PermissionDto> catalog() {
        return PERMISSION_CATALOG;
    }

    public PermissionDto get(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "permission id is required");
        }
        return PERMISSION_CATALOG.stream()
                .filter(p -> id.equals(p.id()))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "permission not found: " + id));
    }

    public PageResponse<RoleDto> listRoles(UserPrincipal principal, PageRequest pageReq) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        // List both tenant-scoped roles and the global (tenantId is null) roles.
        List<PlatformRole> all = new ArrayList<>(repo.findByTenantIdOrderByCreatedAtDesc(principal.tenantId()));
        all.addAll(repo.findByTenantIdIsNullOrderByCreatedAtDesc());
        all.sort((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()));
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<RoleDto> slice = new ArrayList<>(to - from);
        for (PlatformRole row : all.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public RoleDto getRole(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformRole row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "role not found: " + id));
        return toDto(row);
    }

    @Transactional
    public RoleDto createRole(UserPrincipal principal, CreateRoleRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "role name is required");
        }
        validatePermissionIds(req.permissionIds());
        PlatformRole row = new PlatformRole();
        row.setId(UUID.randomUUID());
        row.setTenantId(req.tenantId() == null || req.tenantId().isBlank()
                ? principal.tenantId() : req.tenantId());
        row.setName(req.name());
        row.setPermissions(serializePermissions(req.permissionIds()));
        repo.findByTenantIdAndName(row.getTenantId(), row.getName()).ifPresent(r -> {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT,
                    "role already exists: " + row.getName());
        });
        PlatformRole saved = repo.save(row);
        log.info("createRole tenant={} id={} name={} permissions={}",
                principal.tenantId(), saved.getId(), saved.getName(), req.permissionIds());
        return toDto(saved);
    }

    @Transactional
    public RoleDto updateRole(UserPrincipal principal, String id, CreateRoleRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformRole row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "role not found: " + id));
        if (req.name() != null && !req.name().isBlank()) row.setName(req.name());
        if (req.permissionIds() != null) {
            validatePermissionIds(req.permissionIds());
            row.setPermissions(serializePermissions(req.permissionIds()));
        }
        if (req.tenantId() != null && !req.tenantId().isBlank()) {
            row.setTenantId(req.tenantId());
        }
        PlatformRole saved = repo.save(row);
        log.info("updateRole tenant={} id={} (Phase 6: does NOT refresh JWT claims — Phase 7)",
                principal.tenantId(), saved.getId());
        return toDto(saved);
    }

    @Transactional
    public void deleteRole(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformRole row = repo.findById(uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "role not found: " + id));
        repo.delete(row);
        log.info("deleteRole tenant={} id={}", principal.tenantId(), id);
    }

    RoleDto toDto(PlatformRole row) {
        if (row == null) return null;
        List<String> permIds = deserializePermissions(row.getPermissions());
        Map<String, PermissionDto> catalogById = new LinkedHashMap<>();
        for (PermissionDto p : PERMISSION_CATALOG) {
            catalogById.put(p.id(), p);
        }
        List<PermissionDto> perms = new ArrayList<>(permIds.size());
        for (String pid : permIds) {
            PermissionDto def = catalogById.get(pid);
            if (def != null) perms.add(def);
        }
        return new RoleDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getName(),
                row.getTenantId(),
                perms,
                row.getCreatedAt()
        );
    }

    private void validatePermissionIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        Set<String> known = new HashSet<>();
        for (PermissionDto p : PERMISSION_CATALOG) {
            known.add(p.id());
        }
        for (String id : ids) {
            if (!known.contains(id)) {
                throw new BizException(ErrorCode.VALIDATION_ERROR,
                        "unknown permission id: " + id);
            }
        }
    }

    private String serializePermissions(List<String> ids) {
        if (ids == null) return null;
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (Exception e) {
            log.warn("serializePermissions failed; storing empty array: {}", e.getMessage());
            return "[]";
        }
    }

    private List<String> deserializePermissions(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(raw, LIST_TYPE);
        } catch (Exception e) {
            log.warn("deserializePermissions failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private static UUID parseId(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "role id is required");
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid role id: " + id);
        }
    }
}
