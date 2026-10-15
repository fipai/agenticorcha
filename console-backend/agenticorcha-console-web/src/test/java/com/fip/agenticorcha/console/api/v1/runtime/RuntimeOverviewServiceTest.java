package com.fip.agenticorcha.console.api.v1.runtime;

import com.fip.agenticorcha.console.api.v1.runtime.overview.service.RuntimeOverviewService;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuntimeOverviewServiceTest {
    @Mock TaskRunRepository taskRunRepository;

    @Test
    void overviewUsesTenantTaskRunFactsInsteadOfFixedDemoMetrics() {
        when(taskRunRepository.countByTenantId("default-tenant")).thenReturn(5L);
        when(taskRunRepository.countByTenantIdAndStatus("default-tenant", "RUNNING")).thenReturn(1L);
        when(taskRunRepository.countByTenantIdAndStatus("default-tenant", "PENDING")).thenReturn(2L);
        when(taskRunRepository.countByTenantIdAndStatus("default-tenant", "SUCCEEDED")).thenReturn(2L);
        when(taskRunRepository.countByTenantIdAndStatus("default-tenant", "FAILED")).thenReturn(0L);

        var result = new RuntimeOverviewService(taskRunRepository).overview(UserPrincipal.mock("reader"));

        assertEquals(1, result.running());
        assertEquals(2, result.queued());
        assertEquals(2, result.completedToday());
        assertEquals(1.0, result.successRate());
        assertEquals(5L, result.requestCount24h());
    }
}
