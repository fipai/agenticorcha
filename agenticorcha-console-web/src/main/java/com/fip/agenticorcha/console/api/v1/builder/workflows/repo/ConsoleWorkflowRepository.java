package com.nxin.agenticorcha.console.api.v1.builder.workflows.repo;

import com.nxin.agenticorcha.console.api.v1.builder.workflows.domain.ConsoleWorkflow;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 4 repository for {@link ConsoleWorkflow}. Tenant-scoped reads.
 */
public interface ConsoleWorkflowRepository extends JpaRepository<ConsoleWorkflow, UUID> {

    List<ConsoleWorkflow> findByTenantIdOrderByUpdatedAtDesc(String tenantId);

    Optional<ConsoleWorkflow> findByTenantIdAndId(String tenantId, UUID id);

    long countByTenantId(String tenantId);
}