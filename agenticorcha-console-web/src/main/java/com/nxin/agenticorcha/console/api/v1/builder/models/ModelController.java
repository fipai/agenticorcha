package com.nxin.agenticorcha.console.api.v1.builder.models;

import com.nxin.agenticorcha.console.api.v1.builder.models.dto.ModelDto;
import com.nxin.agenticorcha.console.api.v1.builder.models.service.ModelService;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 3 builder-models surface (read-only).
 */
@RestController
@RequestMapping("/api/v1/models")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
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
}
