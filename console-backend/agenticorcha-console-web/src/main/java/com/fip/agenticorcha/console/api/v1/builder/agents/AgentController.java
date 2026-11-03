package com.fip.agenticorcha.console.api.v1.builder.agents;

import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.CreateAgentRequest;
import com.fip.agenticorcha.console.api.v1.builder.agents.service.AgentService;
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

import java.util.Map;

/**
 * Phase 2 builder-agents surface. Read endpoints are gated by
 * {@code hasAnyRole('viewer','member','admin','owner')} — a tenant member of any
 * tier, including the read-only {@code viewer}, is allowed to read.
 * Write endpoints require admin/owner.
 */
@RestController
@RequestMapping("/api/v1/agents")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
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

    /**
     * POST /api/v1/agents — create a new agent. Forwards to fip's
     * {@code POST /api/v1/agents}.
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public AgentDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateAgentRequest req) {
        return agentService.createAgent(principal, req);
    }

    /**
     * PUT /api/v1/agents/{id} — update an existing agent. Forwards to
     * fip's {@code PUT /api/v1/agents/{id}}.
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public AgentDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateAgentRequest req) {
        return agentService.updateAgent(principal, id, req);
    }

    /**
     * DELETE /api/v1/agents/{id} — delete an agent. Forwards to fip's
     * {@code DELETE /api/v1/agents/{id}}.
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        agentService.deleteAgent(principal, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/config")
    public Map<String, Object> config(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return agentService.getAgentConfig(principal, id);
    }

    @PutMapping("/{id}/config")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public Map<String, Object> updateConfig(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @RequestBody Map<String, Object> body) {
        return agentService.updateAgentConfig(principal, id, body);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public Map<String, Object> publish(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return agentService.publishAgent(principal, id);
    }
}
