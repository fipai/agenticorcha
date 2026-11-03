package com.fip.agenticorcha.console.api.v1.platform.audit.repo;

import com.fip.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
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

    /**
     * Action vocabulary actually present in the table. The UI builds its
     * action filter from this instead of a hardcoded list, so the filter
     * can never offer an action the backend does not record.
     */
    @Query("select distinct a.action from AuditLog a where a.action is not null order by a.action")
    List<String> findDistinctActions();
}
