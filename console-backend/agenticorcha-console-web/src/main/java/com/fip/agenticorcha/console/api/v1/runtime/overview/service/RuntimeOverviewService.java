package com.fip.agenticorcha.console.api.v1.runtime.overview.service;

import com.fip.agenticorcha.console.api.v1.runtime.overview.dto.RuntimeOverviewDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * {@code GET /api/v1/runtime/overview} 的服务层。
 *
 * <p>执行相关数字全部来自租户内的 {@code task_runs} 表（真实执行记录）：
 * running / queued / 今日成功 / 成功率 / 失败率 / 近 24h 请求数。
 *
 * <p>基础设施数字（实例数 / QPS / P95 / P99）一律 null —— 平台既没有实例
 * 注册表，也没有网关侧的延迟采样点。null 表示「未接入」，前端渲染成「—」，
 * 不写 0 或 1 冒充。
 */
@Service
@Slf4j
public class RuntimeOverviewService {

    private TaskRunRepository taskRunRepository;

    public RuntimeOverviewService() {
    }

    public RuntimeOverviewService(TaskRunRepository taskRunRepository) {
        this.taskRunRepository = taskRunRepository;
    }

    @Autowired(required = false)
    public void setTaskRunRepository(TaskRunRepository taskRunRepository) {
        this.taskRunRepository = taskRunRepository;
    }

    public RuntimeOverviewDto overview(UserPrincipal principal) {
        if (taskRunRepository == null) {
            return new RuntimeOverviewDto(null, null, null, null, null, null, null,
                    List.of(), null, null, null, null);
        }
        String tenantId = tenant(principal);
        Instant now = Instant.now();
        Instant todayStart = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();

        long running = taskRunRepository.countByTenantIdAndStatus(tenantId, "RUNNING");
        long queued = taskRunRepository.countByTenantIdAndStatus(tenantId, "PENDING");
        long completed = taskRunRepository.countByTenantIdAndStatus(tenantId, "SUCCEEDED");
        long failed = taskRunRepository.countByTenantIdAndStatus(tenantId, "FAILED");
        long terminal = completed + failed;

        // 终态为 0 时没有比率可言 —— 返回 null（未接入），不写 0%。
        Double successRate = terminal == 0 ? null : (double) completed / terminal;
        Double errorRate = terminal == 0 ? null : (double) failed / terminal;

        long completedToday = taskRunRepository.countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(
                tenantId, "SUCCEEDED", todayStart);
        long requestCount24h = taskRunRepository.countByTenantIdAndCreatedAtGreaterThanEqual(
                tenantId, now.minus(24, ChronoUnit.HOURS));

        return new RuntimeOverviewDto(
                null, null, null,
                errorRate,
                null, null,
                requestCount24h,
                List.of(),
                (int) running,
                (int) queued,
                (int) completedToday,
                successRate
        );
    }

    private static String tenant(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new IllegalArgumentException("tenant missing");
        }
        return principal.tenantId();
    }
}
