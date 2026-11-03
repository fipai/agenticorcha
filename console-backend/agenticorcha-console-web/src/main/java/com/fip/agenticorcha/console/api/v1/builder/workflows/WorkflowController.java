package com.fip.agenticorcha.console.api.v1.builder.workflows;

import com.fip.agenticorcha.console.api.v1.builder.workflows.dto.WorkflowDto;
import com.fip.agenticorcha.console.api.v1.builder.workflows.service.WorkflowService;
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
 * Phase 4 builder-workflows surface (self-managed, PG-backed).
 */
@RestController
@RequestMapping("/api/v1/workflows")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class WorkflowController {

    private final WorkflowService workflowService;

    @GetMapping
    public PageResponse<WorkflowDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return workflowService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public WorkflowDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return workflowService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public WorkflowDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody WorkflowDto req) {
        return workflowService.create(principal, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public WorkflowDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody WorkflowDto req) {
        return workflowService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        workflowService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}