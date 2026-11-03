package com.fip.agenticorcha.console.api.v1.builder.knowledge;

import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.CreateKnowledgeRequest;
import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.IndexConfigDto;
import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.KnowledgeDto;
import com.fip.agenticorcha.console.api.v1.builder.knowledge.service.KnowledgeService;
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
 * Phase 4 builder-knowledge surface.
 */
@RestController
@RequestMapping("/api/v1/knowledge")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    @GetMapping
    public PageResponse<KnowledgeDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return knowledgeService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public KnowledgeDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return knowledgeService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public KnowledgeDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateKnowledgeRequest req) {
        return knowledgeService.create(principal, req.name(), req.description(), req.datasetIds());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public KnowledgeDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateKnowledgeRequest req) {
        return knowledgeService.update(principal, id, req.name(), req.description());
    }

    @PutMapping("/{id}/index-config")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public KnowledgeDto updateIndexConfig(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody IndexConfigDto req) {
        return knowledgeService.updateIndexConfig(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        knowledgeService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}