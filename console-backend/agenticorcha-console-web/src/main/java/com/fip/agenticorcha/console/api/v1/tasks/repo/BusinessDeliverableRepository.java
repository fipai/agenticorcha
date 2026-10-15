package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BusinessDeliverableRepository extends JpaRepository<BusinessDeliverable, UUID> {
    List<BusinessDeliverable> findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(String tenantId, UUID taskRunId);
    java.util.Optional<BusinessDeliverable> findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(String tenantId, UUID taskRunId, String type);
    java.util.Optional<BusinessDeliverable> findFirstByTenantIdAndResourceUri(String tenantId, String resourceUri);
}
