package com.nxin.agenticorcha.console.api.v1.builder.agents;

import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.service.AgentService;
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
 * Phase 2 builder-agents surface. All three endpoints are gated by
 * {@code hasAnyRole('member','admin','owner')} — a tenant member of any
 * tier is allowed to read.
 */
@RestController
@RequestMapping("/api/v1/agents")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class AgentController {

    private final AgentService agentService;

    /**
     * GET /api/v1/agents — paginated list of agents visible to the current tenant.
     */
    @GetMapping
    public PageResponse<AgentDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return agentService.listAgents(principal, pageReq);
    }

    /**
     * GET /api/v1/agents/{id} — single agent by id.
     */
    @GetMapping("/{id}")
    public AgentDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return agentService.getAgent(principal, id);
    }

    /**
     * GET /api/v1/agents/{id}/detail — agent + skill refs + version history.
     */
    @GetMapping("/{id}/detail")
    public AgentDetailDto detail(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return agentService.getAgentDetail(principal, id);
    }
}