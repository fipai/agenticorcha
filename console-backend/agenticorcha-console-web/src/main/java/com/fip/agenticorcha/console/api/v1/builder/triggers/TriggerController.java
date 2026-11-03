package com.fip.agenticorcha.console.api.v1.builder.triggers;

import com.fip.agenticorcha.console.api.v1.builder.triggers.dto.CreateTriggerRequest;
import com.fip.agenticorcha.console.api.v1.builder.triggers.dto.TriggerDto;
import com.fip.agenticorcha.console.api.v1.builder.triggers.dto.UpdateTriggerRequest;
import com.fip.agenticorcha.console.api.v1.builder.triggers.service.TriggerService;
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
 * Phase 4 builder-triggers surface.
 */
@RestController
@RequestMapping("/api/v1/triggers")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class TriggerController {

    private final TriggerService triggerService;

    @GetMapping
    public PageResponse<TriggerDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return triggerService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public TriggerDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return triggerService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public TriggerDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateTriggerRequest req) {
        return triggerService.create(principal, req.name(), req.type(), req.schedule(), req.agentId());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        triggerService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public TriggerDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody UpdateTriggerRequest req) {
        return triggerService.update(principal, id, req.name(), req.type(),
                req.schedule(), req.agentId(), req.enabled());
    }
}