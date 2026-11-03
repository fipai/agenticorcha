package com.fip.agenticorcha.console.api.v1.runtime;

import com.fip.agenticorcha.console.api.v1.runtime.overview.service.RuntimeOverviewService;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuntimeOverviewServiceTest {

    @Mock
    TaskRunRepository taskRunRepository;

    @Test
    void overviewUsesTenantTaskRunFactsInsteadOfFixedDemoMetrics() {
        when(taskRunRepository.countByTenantIdAndStatus(anyString(), anyString())).thenAnswer(inv -> {
            String status = inv.getArgument(1);
            return switch (status) {
                case "RUNNING" -> 1L;
                case "PENDING" -> 2L;
                case "SUCCEEDED" -> 3L;
                case "FAILED" -> 1L;
                default -> 0L;
            };
        });
        when(taskRunRepository.countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(
                anyString(), anyString(), any(Instant.class))).thenReturn(3L);
        when(taskRunRepository.countByTenantIdAndCreatedAtGreaterThanEqual(
                anyString(), any(Instant.class))).thenReturn(9L);

        var result = new RuntimeOverviewService(taskRunRepository).overview(UserPrincipal.mock("reader"));

        assertEquals(1, result.running());
        assertEquals(2, result.queued());
        assertEquals(3, result.completedToday());
        assertEquals(0.75, result.successRate());
        assertEquals(0.25, result.errorRate());
        assertEquals(9L, result.requestCount24h());
    }

    /**
     * 实例数 / QPS / P95 / P99 没有数据源 —— 必须 null（前端渲染「未接入」），
     * 绝不能是 1 或 0 冒充。
     */
    @Test
    void overviewLeavesUnwiredInfraMetricsNull() {
        when(taskRunRepository.countByTenantIdAndStatus(anyString(), anyString())).thenReturn(0L);

        var result = new RuntimeOverviewService(taskRunRepository).overview(UserPrincipal.mock("reader"));

        assertNull(result.instanceTotal());
        assertNull(result.instanceOnline());
        assertNull(result.qps());
        assertNull(result.p95LatencyMs());
        assertNull(result.p99LatencyMs());
        // 没有终态执行 → 比率也无从谈起
        assertNull(result.successRate());
        assertNull(result.errorRate());
    }
}
