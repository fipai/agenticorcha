package com.nxin.agenticorcha.console.api.v1.platform.tenants.repo;

import com.nxin.agenticorcha.console.api.v1.platform.tenants.domain.PlatformTenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 6 repository for {@link PlatformTenant}. Tenants are global
 * (no tenant scope) — Phase 6 §9 risk #1 notes migration happens in
 * Phase 7.
 */
public interface PlatformTenantRepository extends JpaRepository<PlatformTenant, UUID> {

    List<PlatformTenant> findAllByOrderByCreatedAtDesc();

    List<PlatformTenant> findByDeletedFalseOrderByCreatedAtDesc();

    List<PlatformTenant> findByDeletedTrueOrderByDeletedAtDesc();

    Optional<PlatformTenant> findById(UUID id);

    long countByDeletedFalse();
}
