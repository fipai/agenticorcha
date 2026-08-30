package com.nxin.agenticorcha.console.api.v1.runtime.memory;

import com.nxin.agenticorcha.console.api.v1.runtime.memory.dto.MemoryStatsDto;
import com.nxin.agenticorcha.console.api.v1.runtime.memory.service.MemoryService;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 5 runtime-memory surface. Read = member/admin/owner; delete = admin/owner.
 */
@RestController
@RequestMapping("/api/v1/runtime/memory")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class MemoryController {

    private final MemoryService memoryService;

    @GetMapping
    public MemoryStatsDto stats(@AuthenticationPrincipal UserPrincipal principal) {
        return memoryService.stats(principal);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        memoryService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}