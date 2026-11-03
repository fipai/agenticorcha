package com.fip.agenticorcha.console.api.v1.builder.components;

import com.fip.agenticorcha.console.api.v1.builder.components.dto.ComponentDto;
import com.fip.agenticorcha.console.api.v1.builder.components.dto.CreateComponentRequest;
import com.fip.agenticorcha.console.api.v1.builder.components.service.ComponentService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 4 builder-components surface (self-managed, PG-backed).
 */
@RestController
@RequestMapping("/api/v1/components")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class ComponentController {

    private final ComponentService componentService;

    @GetMapping
    public PageResponse<ComponentDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq,
            @RequestParam(value = "type", required = false) String type) {
        return componentService.list(principal, pageReq, type);
    }

    @GetMapping("/{id}")
    public ComponentDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return componentService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ComponentDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateComponentRequest req) {
        return componentService.create(principal, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ComponentDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateComponentRequest req) {
        return componentService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        componentService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}