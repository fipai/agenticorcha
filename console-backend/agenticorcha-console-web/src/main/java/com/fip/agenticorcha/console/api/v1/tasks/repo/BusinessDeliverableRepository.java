package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface BusinessDeliverableRepository extends JpaRepository<BusinessDeliverable, UUID> {
    @Query("""
            select new com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto(
                d.id, t.id, d.name, d.type, d.status, t.name, d.resourceUri)
            from BusinessDeliverable d, TaskRun r, TaskDefinition t
            where d.tenantId = :tenantId
              and r.tenantId = :tenantId
              and t.tenantId = :tenantId
              and d.taskRunId = r.id
              and r.taskDefinitionId = t.id
              and (:taskId is null or t.id = :taskId)
              and (:type is null or d.type = :type)
              and (:status is null or d.status = :status)
              and (:keyword is null or lower(d.name) like lower(concat('%', cast(:keyword as string), '%'))
                   or lower(t.name) like lower(concat('%', cast(:keyword as string), '%')))
            """)
    Page<BusinessDeliverableListItemDto> search(
            @Param("tenantId") String tenantId,
            @Param("taskId") UUID taskId,
            @Param("type") String type,
            @Param("status") String status,
            @Param("keyword") String keyword,
            Pageable pageable);

    List<BusinessDeliverable> findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(String tenantId, UUID taskRunId);
    java.util.Optional<BusinessDeliverable> findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(String tenantId, UUID taskRunId, String type);
    java.util.Optional<BusinessDeliverable> findFirstByTenantIdAndResourceUri(String tenantId, String resourceUri);
}
