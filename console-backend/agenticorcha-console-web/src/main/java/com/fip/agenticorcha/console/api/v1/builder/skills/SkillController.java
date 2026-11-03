package com.fip.agenticorcha.console.api.v1.builder.skills;

import com.fip.agenticorcha.console.api.v1.builder.skills.dto.CreateSkillRequest;
import com.fip.agenticorcha.console.api.v1.builder.skills.dto.SkillDto;
import com.fip.agenticorcha.console.api.v1.builder.skills.service.SkillService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;

import java.util.List;
import java.util.Map;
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
 * Phase 3 builder-skills surface.
 *
 * <p>Member-level reads; admin/owner mutations.
 */
@RestController
@RequestMapping("/api/v1/skills")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class SkillController {

    private final SkillService skillService;

    @GetMapping
    public PageResponse<SkillDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return skillService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public SkillDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return skillService.get(principal, id);
    }

    @GetMapping("/{id}/bindings")
    public List<Map<String, Object>> bindings(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return skillService.listBindings(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SkillDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateSkillRequest req) {
        return skillService.create(principal, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public SkillDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateSkillRequest req) {
        return skillService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        skillService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
