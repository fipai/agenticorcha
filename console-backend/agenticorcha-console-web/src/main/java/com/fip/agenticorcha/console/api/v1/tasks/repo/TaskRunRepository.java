package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskRunRepository extends JpaRepository<TaskRun, UUID> {
    long countByTenantIdAndStatus(String tenantId, String status);
    long countByTenantId(String tenantId);
    List<TaskRun> findByTenantIdAndTaskDefinitionIdOrderByCreatedAtDesc(String tenantId, UUID taskDefinitionId);
    Optional<TaskRun> findByTenantIdAndId(String tenantId, UUID id);
    Optional<TaskRun> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
}
