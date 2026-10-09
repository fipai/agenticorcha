package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TaskDefinitionRepository extends JpaRepository<TaskDefinition, UUID> {
    Page<TaskDefinition> findByTenantIdOrderByUpdatedAtDesc(String tenantId, Pageable pageable);
    Optional<TaskDefinition> findByTenantIdAndId(String tenantId, UUID id);
}
