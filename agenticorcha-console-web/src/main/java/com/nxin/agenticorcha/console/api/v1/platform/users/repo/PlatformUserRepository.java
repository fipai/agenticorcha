package com.nxin.agenticorcha.console.api.v1.platform.users.repo;

import com.nxin.agenticorcha.console.api.v1.platform.users.domain.PlatformUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 6 repository for {@link PlatformUser}. Tenant-scoped.
 */
public interface PlatformUserRepository extends JpaRepository<PlatformUser, UUID> {

    List<PlatformUser> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<PlatformUser> findByTenantIdAndId(String tenantId, UUID id);

    Optional<PlatformUser> findByTenantIdAndUsername(String tenantId, String username);

    long countByTenantId(String tenantId);
}
