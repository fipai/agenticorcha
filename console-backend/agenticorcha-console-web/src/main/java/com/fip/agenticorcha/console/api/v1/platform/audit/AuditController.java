package com.fip.agenticorcha.console.api.v1.platform.audit;

import com.fip.agenticorcha.console.api.v1.platform.audit.dto.AuditLogDto;
import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditQuery;
import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditService;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Phase 6 platform-audit surface. Cross-tenant (admin/owner only) —
 * no tenant predicate; {@code tenantId} is an optional filter.
 */
@RestController
@RequestMapping("/api/v1/audit/logs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class AuditController {

    private final AuditService auditService;

    @GetMapping
    public PageResponse<AuditLogDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(value = "actorId", required = false) String actorId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "resource", required = false) String resource,
            @RequestParam(value = "tenantId", required = false) String tenantId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        AuditQuery q = new AuditQuery(from, to, actorId, action, resource, tenantId, page, pageSize);
        return auditService.list(principal, q);
    }

    @GetMapping("/{id}")
    public AuditLogDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return auditService.get(principal, id);
    }

    /**
     * Action vocabulary actually present in the table. The UI's filter is
     * built from this, so it can never offer an action the backend does
     * not record.
     */
    @GetMapping("/actions")
    public List<String> actions(@AuthenticationPrincipal UserPrincipal principal) {
        return auditService.listActions(principal);
    }
}
