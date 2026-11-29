package com.fip.agenticorcha.console.api.v1.tasks.repo;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskRunRepository extends JpaRepository<TaskRun, UUID> {
    long countByTenantIdAndStatus(String tenantId, String status);
    long countByTenantId(String tenantId);
    List<TaskRun> findByTenantIdAndTaskDefinitionIdOrderByCreatedAtDesc(String tenantId, UUID taskDefinitionId);
    Optional<TaskRun> findByTenantIdAndId(String tenantId, UUID id);
    Optional<TaskRun> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

    /** 时间窗内的执行次数 —— 「今日调用」「近 24h 请求数」的唯一口径。 */
    long countByTenantIdAndCreatedAtGreaterThanEqual(String tenantId, Instant since);

    /** 时间窗内且状态命中的执行次数 —— 「今日成功数」。 */
    long countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(String tenantId, String status, Instant since);

    /**
     * 时间窗内的失败执行数 —— 状态是失败/超时，或带了错误码。
     *
     * <p>「失败」的定义不能只靠 {@code errorCode}：有些执行是超时被杀、
     * 没有错误码但状态是 FAILED；反过来业务异常会带错误码但状态还没落到
     * 终态。两个条件取并集，避免漏计。
     */
    @Query("""
            select count(r) from TaskRun r
            where r.tenantId = :tenantId
              and r.createdAt >= :since
              and (r.status in ('FAILED', 'TIMED_OUT') or r.errorCode is not null)
            """)
    long countFailuresSince(@Param("tenantId") String tenantId, @Param("since") Instant since);

    /**
     * 审批门禁：待提交审批的 run —— <b>跨租户</b>。
     *
     * <p>后台作业没有请求上下文，拿不到单一租户；按租户取会把真实待审的 run 晾着。
     * 跨租户取回之后由调用方逐条按 {@code tenantId} 处理。
     */
    List<TaskRun> findTop50ByStatusAndApprovalDecisionIdIsNullOrderByCreatedAtAsc(String status);

    /** 审批门禁：已提交、等结果的 run —— 跨租户，理由同上。 */
    List<TaskRun> findTop50ByStatusAndApprovalDecisionIdIsNotNullOrderByCreatedAtAsc(String status);

    /** 某个任务最近一条处于指定状态的 run —— 调度器用它判断「上一条还在等审批」。 */
    Optional<TaskRun> findFirstByTenantIdAndTaskDefinitionIdAndStatusOrderByCreatedAtDesc(
            String tenantId, UUID taskDefinitionId, String status);
}
