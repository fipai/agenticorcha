package com.nxin.agenticorcha.console.api.v1.builder.components.repo;

import com.nxin.agenticorcha.console.api.v1.builder.components.domain.ConsoleComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 4 repository for {@link ConsoleComponent}. Tenant-scoped reads.
 */
public interface ConsoleComponentRepository extends JpaRepository<ConsoleComponent, UUID> {

    List<ConsoleComponent> findByTenantIdOrderByUpdatedAtDesc(String tenantId);

    List<ConsoleComponent> findByTenantIdAndTypeOrderByUpdatedAtDesc(String tenantId, String type);

    Optional<ConsoleComponent> findByTenantIdAndId(String tenantId, UUID id);

    long countByTenantId(String tenantId);
}