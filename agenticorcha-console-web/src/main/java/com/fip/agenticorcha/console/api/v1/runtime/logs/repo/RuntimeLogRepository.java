package com.fip.agenticorcha.console.api.v1.runtime.logs.repo;

import com.fip.agenticorcha.console.api.v1.runtime.logs.domain.RuntimeLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 5 repository for {@link RuntimeLog}.
 *
 * <p>Combines derived queries (the always-needed tenant + time window
 * scan, used by the no-filter list path) with a
 * {@link JpaSpecificationExecutor} for dynamic optional filters
 * ({@code level}, {@code agentId}, {@code skillId}) — see
 * {@link com.fip.agenticorcha.console.api.v1.runtime.logs.service.RuntimeLogService}.
 */
public interface RuntimeLogRepository
        extends JpaRepository<RuntimeLog, UUID>, JpaSpecificationExecutor<RuntimeLog> {

    Page<RuntimeLog> findByTenantIdAndTimestampBetweenOrderByTimestampDesc(
            String tenantId, Instant from, Instant to, Pageable pageable);

    @Query("SELECT r FROM RuntimeLog r WHERE r.tenantId = :tenantId AND r.id = :id")
    Optional<RuntimeLog> findByTenantIdAndId(
            @Param("tenantId") String tenantId, @Param("id") UUID id);
}