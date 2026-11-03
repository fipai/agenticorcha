package com.fip.agenticorcha.console.api.v1.tasks;

import com.fip.agenticorcha.console.api.v1.tasks.dto.CreateTaskRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDetailDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableContentDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.ReviewDecisionRequest;
import com.fip.agenticorcha.console.api.v1.tasks.service.TaskService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class TaskController {
    private final TaskService taskService;

    @GetMapping
    public PageResponse<TaskDto> list(@AuthenticationPrincipal UserPrincipal principal,
                                      @Valid PageRequest pageRequest) {
        return taskService.list(principal, pageRequest);
    }

    @GetMapping("/{id}")
    public TaskDto get(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return taskService.get(principal, id);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping
    public TaskDto create(@AuthenticationPrincipal UserPrincipal principal,
                          @Valid @RequestBody CreateTaskRequest request) {
        return taskService.create(principal, request);
    }

    @GetMapping("/{id}/runs")
    public List<TaskRunDto> runs(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return taskService.runs(principal, id);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/runs")
    public TaskRunDto run(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return taskService.run(principal, id);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/triggers/webhook")
    public TaskRunDto triggerWebhook(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable UUID id,
                                     @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        return taskService.triggerWebhook(principal, id, idempotencyKey);
    }

    @GetMapping("/{id}/runs/{runId}")
    public TaskRunDetailDto runDetail(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable UUID id, @PathVariable UUID runId) {
        return taskService.runDetail(principal, id, runId);
    }

    @GetMapping("/runs/conversations/{conversationId}")
    public BusinessDeliverableContentDto conversationContent(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String conversationId) {
        return taskService.getConversationContent(principal, conversationId);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/runs/{runId}/retry")
    public TaskRunDto retry(@AuthenticationPrincipal UserPrincipal principal,
                            @PathVariable UUID id, @PathVariable UUID runId) {
        return taskService.retry(principal, id, runId);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/runs/{runId}/cancel")
    public TaskRunDto cancel(@AuthenticationPrincipal UserPrincipal principal,
                             @PathVariable UUID id, @PathVariable UUID runId) {
        return taskService.cancel(principal, id, runId);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/runs/{runId}/review/approve")
    public TaskRunDto approveReview(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable UUID id, @PathVariable UUID runId) {
        return taskService.approveReview(principal, id, runId);
    }

    @PreAuthorize("hasAnyRole('member','admin','owner')")
    @PostMapping("/{id}/runs/{runId}/review/reject")
    public TaskRunDto rejectReview(@AuthenticationPrincipal UserPrincipal principal,
                                   @PathVariable UUID id, @PathVariable UUID runId,
                                   @RequestBody(required = false) ReviewDecisionRequest request) {
        return taskService.rejectReview(principal, id, runId, request == null ? null : request.reason());
    }
}
