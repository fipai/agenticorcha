package com.fip.agenticorcha.console.api.v1.runtime.overview.service;

import com.fip.agenticorcha.console.api.v1.runtime.overview.dto.RuntimeOverviewDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/** Runtime overview derived from tenant-scoped task-run facts. */
@Service
public class RuntimeOverviewService {
    private TaskRunRepository taskRunRepository;

    public RuntimeOverviewService() {}

    public RuntimeOverviewService(TaskRunRepository taskRunRepository) {
        this.taskRunRepository = taskRunRepository;
    }

    @Autowired(required = false)
    public void setTaskRunRepository(TaskRunRepository taskRunRepository) {
        this.taskRunRepository = taskRunRepository;
    }

    public RuntimeOverviewDto overview(UserPrincipal principal) {
        if (taskRunRepository == null) {
            return new RuntimeOverviewDto(0, 0, 0.0, 0.0, 0, 0, 0, List.of(), 0, 0, 0, 0.0);
        }
        String tenantId = tenant(principal);
        long total = taskRunRepository.countByTenantId(tenantId);
        long running = taskRunRepository.countByTenantIdAndStatus(tenantId, "RUNNING");
        long queued = taskRunRepository.countByTenantIdAndStatus(tenantId, "PENDING");
        long completed = taskRunRepository.countByTenantIdAndStatus(tenantId, "SUCCEEDED");
        long failed = taskRunRepository.countByTenantIdAndStatus(tenantId, "FAILED");
        double terminal = completed + failed;
        double successRate = terminal == 0 ? 0.0 : completed / terminal;
        return new RuntimeOverviewDto(
                1, 1, 0.0, terminal == 0 ? 0.0 : failed / terminal,
                0, 0, total, List.of(), (int) running, (int) queued, (int) completed, successRate
        );
    }

    private static String tenant(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new IllegalArgumentException("tenant missing");
        }
        return principal.tenantId();
    }
}
