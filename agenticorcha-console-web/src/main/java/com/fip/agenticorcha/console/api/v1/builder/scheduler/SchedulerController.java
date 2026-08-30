package com.nxin.agenticorcha.console.api.v1.builder.scheduler;

import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.CreateSchedulerJobRequest;
import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;
import com.nxin.agenticorcha.console.api.v1.builder.scheduler.service.SchedulerService;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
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
 * Phase 4 builder-scheduler surface. Reuses chat-service scheduler logic
 * through {@link SchedulerService} → {@code SchedulerJobGateway}.
 */
@RestController
@RequestMapping("/api/v1/scheduler/jobs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class SchedulerController {

    private final SchedulerService schedulerService;

    @GetMapping
    public PageResponse<SchedulerJobDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return schedulerService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public SchedulerJobDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return schedulerService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SchedulerJobDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateSchedulerJobRequest req) {
        return schedulerService.create(principal, req.name(), req.cron(),
                req.targetType(), req.targetId());
    }

    @PutMapping("/{id}/toggle")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SchedulerJobDto toggle(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return schedulerService.toggle(principal, id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        schedulerService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}