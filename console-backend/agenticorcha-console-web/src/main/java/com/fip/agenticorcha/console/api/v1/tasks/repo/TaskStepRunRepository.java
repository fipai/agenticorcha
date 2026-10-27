package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TaskStepRunRepository extends JpaRepository<TaskStepRun, UUID> {
    List<TaskStepRun> findByTenantIdAndTaskRunIdOrderByStepIndexAsc(String tenantId, UUID taskRunId);
    java.util.Optional<TaskStepRun> findByTaskRunIdAndStepIndex(UUID taskRunId, int stepIndex);
}
