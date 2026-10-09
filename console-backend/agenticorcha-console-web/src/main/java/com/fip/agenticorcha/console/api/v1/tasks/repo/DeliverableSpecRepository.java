package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.DeliverableSpec;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeliverableSpecRepository extends JpaRepository<DeliverableSpec, UUID> {
    List<DeliverableSpec> findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(String tenantId, UUID taskDefinitionId);
}
