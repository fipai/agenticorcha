package com.fip.agenticorcha.console.api.v1.builder.scheduler;

import com.fip.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerTaskDto;
import com.fip.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerTaskRequest;
import com.fip.agenticorcha.console.api.v1.builder.scheduler.service.SchedulerTaskService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 调度任务 CRUD —— 代理 gateway 的 {@code /api/v1/tasks}。
 *
 * <p>路径刻意与 Console 自己的 {@code /api/v1/tasks}（任务实例 / run 生命周期）
 * 分开：那是 PG {@code task_definitions} + {@code task_runs} 的领域，
 * 这里是 cron 调度，落在 gateway 的 {@code tasks} 表上。
 */
@RestController
@RequestMapping("/api/v1/scheduler/tasks")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class SchedulerTaskController {

    private final SchedulerTaskService schedulerTaskService;

    @GetMapping
    public PageResponse<SchedulerTaskDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return schedulerTaskService.list(principal, pageReq);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SchedulerTaskDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SchedulerTaskRequest req) {
        return schedulerTaskService.create(principal, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SchedulerTaskDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody SchedulerTaskRequest req) {
        return schedulerTaskService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        schedulerTaskService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
