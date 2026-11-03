package com.fip.agenticorcha.console.api.v1.runtime.logs;

import com.fip.agenticorcha.console.api.v1.runtime.logs.dto.LogQueryRequest;
import com.fip.agenticorcha.console.api.v1.runtime.logs.dto.RuntimeLogDto;
import com.fip.agenticorcha.console.api.v1.runtime.logs.service.RuntimeLogService;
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

/**
 * Phase 5 runtime-logs surface. Reads from the {@code runtime_logs} PG
 * table (V3 migration).
 */
@RestController
@RequestMapping("/api/v1/runtime/logs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class RuntimeLogController {

    private final RuntimeLogService runtimeLogService;

    @GetMapping
    public PageResponse<RuntimeLogDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(value = "level", required = false) String level,
            @RequestParam(value = "agentId", required = false) String agentId,
            @RequestParam(value = "skillId", required = false) String skillId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        LogQueryRequest query = new LogQueryRequest(from, to, level, agentId, skillId, page, pageSize);
        return runtimeLogService.list(principal, query);
    }

    @GetMapping("/{id}")
    public RuntimeLogDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return runtimeLogService.get(principal, id);
    }
}