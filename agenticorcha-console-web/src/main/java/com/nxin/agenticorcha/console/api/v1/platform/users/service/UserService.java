package com.nxin.agenticorcha.console.api.v1.platform.users.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.agenticorcha.console.api.v1.platform.users.domain.PlatformUser;
import com.nxin.agenticorcha.console.api.v1.platform.users.dto.CreateUserRequest;
import com.nxin.agenticorcha.console.api.v1.platform.users.dto.UserDto;
import com.nxin.agenticorcha.console.api.v1.platform.users.repo.PlatformUserRepository;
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
import java.util.Set;
import java.util.UUID;

/**
 * Phase 6 service for {@code /api/v1/users*}.
 *
 * <p>Tenant-scoped reads. Roles are persisted as a JSON-serialized
 * string (TEXT) — same design point as {@code ConsoleComponent.tags}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private static final Set<String> ALLOWED_STATUS = Set.of("active", "disabled", "pending");
    private static final TypeReference<List<String>> LIST_TYPE = new TypeReference<>() {};

    private final PlatformUserRepository repo;
    private final ObjectMapper objectMapper;

    public PageResponse<UserDto> list(UserPrincipal principal, PageRequest pageReq) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        List<PlatformUser> all = repo.findByTenantIdOrderByCreatedAtDesc(principal.tenantId());
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<UserDto> slice = new ArrayList<>(to - from);
        for (PlatformUser row : all.subList(from, to)) {
            slice.add(toDto(row));
        }
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public UserDto get(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformUser row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "user not found: " + id));
        return toDto(row);
    }

    @Transactional
    public UserDto create(UserPrincipal principal, CreateUserRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (req.username() == null || req.username().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "username is required");
        }
        String status = req.status() == null ? "active" : req.status();
        if (!ALLOWED_STATUS.contains(status)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid status: " + req.status());
        }
        repo.findByTenantIdAndUsername(principal.tenantId(), req.username()).ifPresent(u -> {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT,
                    "user already exists: " + req.username());
        });
        PlatformUser row = new PlatformUser();
        row.setId(UUID.randomUUID());
        row.setTenantId(principal.tenantId());
        row.setUsername(req.username());
        row.setEmail(req.email());
        row.setStatus(status);
        row.setRoles(serializeRoles(req.roles()));
        PlatformUser saved = repo.save(row);
        log.info("createUser tenant={} id={} username={}", principal.tenantId(), saved.getId(), saved.getUsername());
        return toDto(saved);
    }

    @Transactional
    public UserDto update(UserPrincipal principal, String id, CreateUserRequest req) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformUser row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "user not found: " + id));
        if (req.email() != null) row.setEmail(req.email());
        if (req.status() != null) {
            if (!ALLOWED_STATUS.contains(req.status())) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid status: " + req.status());
            }
            row.setStatus(req.status());
        }
        if (req.roles() != null) row.setRoles(serializeRoles(req.roles()));
        PlatformUser saved = repo.save(row);
        log.info("updateUser tenant={} id={}", principal.tenantId(), saved.getId());
        return toDto(saved);
    }

    @Transactional
    public void delete(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        UUID uuid = parseId(id);
        PlatformUser row = repo.findByTenantIdAndId(principal.tenantId(), uuid)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "user not found: " + id));
        repo.delete(row);
        log.info("deleteUser tenant={} id={}", principal.tenantId(), id);
    }

    UserDto toDto(PlatformUser row) {
        if (row == null) return null;
        return new UserDto(
                row.getId() == null ? null : row.getId().toString(),
                row.getUsername(),
                row.getEmail(),
                deserializeRoles(row.getRoles()),
                row.getStatus(),
                row.getTenantId(),
                row.getCreatedAt(),
                row.getLastLoginAt()
        );
    }

    private String serializeRoles(List<String> roles) {
        if (roles == null) return null;
        try {
            return objectMapper.writeValueAsString(roles);
        } catch (Exception e) {
            log.warn("serializeRoles failed; storing empty array: {}", e.getMessage());
            return "[]";
        }
    }

    private List<String> deserializeRoles(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(raw, LIST_TYPE);
        } catch (Exception e) {
            log.warn("deserializeRoles failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private static UUID parseId(String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "user id is required");
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid user id: " + id);
        }
    }
}
