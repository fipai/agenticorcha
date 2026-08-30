package com.nxin.agenticorcha.console.api.v1.platform.permissions.repo;

import com.nxin.agenticorcha.console.api.v1.platform.permissions.domain.PlatformRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 6 repository for {@link PlatformRole}. Roles are tenant-scoped
 * (tenant_id may be null for global/system roles).
 */
public interface PlatformRoleRepository extends JpaRepository<PlatformRole, UUID> {

    List<PlatformRole> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<PlatformRole> findByTenantIdIsNullOrderByCreatedAtDesc();

    Optional<PlatformRole> findById(UUID id);

    Optional<PlatformRole> findByTenantIdAndName(String tenantId, String name);

    long countByTenantId(String tenantId);
}
