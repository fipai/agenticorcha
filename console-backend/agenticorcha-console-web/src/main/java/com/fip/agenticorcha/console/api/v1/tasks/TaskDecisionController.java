package com.fip.agenticorcha.console.api.v1.tasks;

import com.fip.agenticorcha.console.api.v1.tasks.dto.SubmitDecisionRequest;
import com.fip.agenticorcha.console.api.v1.tasks.service.TaskDecisionService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class TaskDecisionController {
    private final TaskDecisionService service;

    @PostMapping("/{taskId}/runs/{runId}/submit-decision")
    public Map<String, Object> submitDecision(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID taskId,
            @PathVariable UUID runId,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitDecisionRequest request) {
        return service.submit(principal, taskId, runId, request, idempotencyKey);
    }
}
