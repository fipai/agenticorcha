package com.nxin.agenticorcha.console.api.v1.builder.scheduler.service;

import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Service for the {@code /api/v1/scheduler/jobs*} surface.
 *
 * <p>Phase 4 — reuses chat-service scheduler logic through
 * {@link SchedulerJobGateway}. The gateway decouples the console-side
 * authorization ({@link UserPrincipal} → {@code tenantId}) from the
 * chat-service scheduler's own (chat-specific, executor-user) model, per
 * PHASE4-PLAN §9 risk register ("chat-service scheduler 旧代码绑定老鉴权").
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SchedulerService {

    private final SchedulerJobGateway gateway;

    public PageResponse<SchedulerJobDto> list(UserPrincipal principal, PageRequest pageReq) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        List<SchedulerJobDto> all = gateway.list(principal.tenantId());
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        List<SchedulerJobDto> slice = new ArrayList<>(to - from);
        slice.addAll(all.subList(from, to));
        return PageResponse.of(slice, total, pageReq.page(), pageReq.pageSize());
    }

    public SchedulerJobDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "job id is required");
        }
        return gateway.get(principal.tenantId(), id)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                        "scheduler job not found: " + id));
    }

    public SchedulerJobDto create(UserPrincipal principal, String name, String cron,
                                   String targetType, String targetId) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "job name is required");
        }
        if (cron == null || cron.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "cron is required");
        }
        return gateway.create(principal.tenantId(), name, cron, targetType, targetId);
    }

    public SchedulerJobDto toggle(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "job id is required");
        }
        boolean ok = gateway.toggle(principal.tenantId(), id);
        if (!ok) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "scheduler job not toggled: " + id);
        }
        return get(principal, id);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "job id is required");
        }
        if (!gateway.delete(principal.tenantId(), id)) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND,
                    "scheduler job not found: " + id);
        }
    }
}