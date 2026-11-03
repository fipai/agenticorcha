package com.fip.agenticorcha.console.api.v1.builder.models;

import com.fip.agenticorcha.console.api.v1.builder.models.dto.CreateModelRequest;
import com.fip.agenticorcha.console.api.v1.builder.models.dto.ModelDto;
import com.fip.agenticorcha.console.api.v1.builder.models.service.ModelService;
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
 * builder-models surface — full CRUD on fip's {@code /api/v1/models}.
 */
@RestController
@RequestMapping("/api/v1/models")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class ModelController {

    private final ModelService modelService;

    @GetMapping
    public PageResponse<ModelDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return modelService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public ModelDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return modelService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ModelDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateModelRequest req) {
        return modelService.create(principal, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ModelDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateModelRequest req) {
        return modelService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        modelService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
