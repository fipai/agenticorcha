package com.fip.agenticorcha.console.api.v1.builder.datasets;

import com.fip.agenticorcha.console.api.v1.builder.datasets.dto.CreateDatasetRequest;
import com.fip.agenticorcha.console.api.v1.builder.datasets.dto.DatasetDto;
import com.fip.agenticorcha.console.api.v1.builder.datasets.service.DatasetService;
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
 * Phase 4 builder-datasets surface.
 *
 * <p>Member-level reads; admin/owner mutations. fip proxy for reads; writes
 * are stubbed until fip exposes the corresponding endpoints
 * (PHASE4-PLAN §9 risk register).
 */
@RestController
@RequestMapping("/api/v1/datasets")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class DatasetController {

    private final DatasetService datasetService;

    @GetMapping
    public PageResponse<DatasetDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return datasetService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public DatasetDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return datasetService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public DatasetDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateDatasetRequest req) {
        return datasetService.create(principal, req.name(), req.format(), req.version());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        datasetService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public DatasetDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateDatasetRequest req) {
        return datasetService.update(principal, id, req.name(), req.format(), req.version());
    }
}