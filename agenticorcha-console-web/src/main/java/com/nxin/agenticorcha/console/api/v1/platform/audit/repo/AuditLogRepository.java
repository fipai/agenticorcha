package com.nxin.agenticorcha.console.api.v1.platform.audit.repo;

import com.nxin.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

/**
 * Phase 6 repository for {@link AuditLog}.
 *
 * <p>Cross-tenant by design (admin/owner only). Carries a
 * {@link JpaSpecificationExecutor} so the multi-dimensional filter
 * (actor, action, resource, time window) can compose dynamically — same
 * pattern as {@code RuntimeLogRepository}.
 */
public interface AuditLogRepository
        extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {

    Optional<AuditLog> findById(UUID id);

    long count();
}
