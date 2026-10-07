package com.fip.agenticorcha.console.api.v1.builder.agents.service;

import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.AgentStatus;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.CreateAgentRequest;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.OwnerType;
import com.fip.agenticorcha.console.api.v1.builder.agents.dto.SkillRefDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipAgentClient;
import com.fip.agenticorcha.console.integration.fip.FipAgentConfigClient;
import com.fip.agenticorcha.console.integration.fip.FipAgentWriteClient;
import com.fip.agenticorcha.console.integration.fip.FipSkillClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pure-unit tests for {@link AgentService}. No Spring context — we mock the
 * two fip clients and exercise the field-normalization logic directly.
 */
class AgentServiceTest {

    private FipAgentClient fipAgentClient;
    private FipAgentConfigClient fipAgentConfigClient;
    private FipAgentWriteClient fipAgentWriteClient;
    private FipSkillClient fipSkillClient;
    private AgentService service;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        fipAgentClient = mock(FipAgentClient.class);
        fipAgentConfigClient = mock(FipAgentConfigClient.class);
        fipAgentWriteClient = mock(FipAgentWriteClient.class);
        fipSkillClient = mock(FipSkillClient.class);
        service = new AgentService(fipAgentClient, fipAgentConfigClient,
                fipAgentWriteClient, fipSkillClient);
        principal = new UserPrincipal(
                "u-1", "alice", "tenant-1",
                java.util.Set.of("admin"), java.util.Set.of("platform_admin"),
                java.util.Set.of("agenticorcha"), "JWT",
                "Alice", "alice@example.com", "");
    }

    @Test
    void ownerTypeOneMapsToPersonal() {
        Map<String, Object> raw = baseAgent();
        raw.put("owner_type", 1);
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.ownerType()).isEqualTo(OwnerType.PERSONAL);
    }

    @Test
    void ownerTypeTwoMapsToPlatform() {
        Map<String, Object> raw = baseAgent();
        raw.put("owner_type", 2);
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.ownerType()).isEqualTo(OwnerType.PLATFORM);
    }

    @Test
    void ownerTypeStringMapsToPlatform() {
        Map<String, Object> raw = baseAgent();
        raw.put("owner_type", "2");
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.ownerType()).isEqualTo(OwnerType.PLATFORM);
    }

    @Test
    void nullDescriptionBecomesEmptyString() {
        Map<String, Object> raw = baseAgent();
        raw.remove("description");
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.description()).isEmpty();
    }

    @Test
    void missingUpdatedAtDefaultsToNow() {
        Map<String, Object> raw = baseAgent();
        raw.remove("updated_at");
        Instant before = Instant.now();
        AgentDto dto = AgentService.toAgentDto(raw);
        Instant after = Instant.now();

        assertThat(dto.updatedAt()).isBetween(before, after);
    }

    @Test
    void missingIdentityDefaultsToAgenticOrcha() {
        Map<String, Object> raw = baseAgent();
        raw.remove("AGENT_IDENTITY_NAME");
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.identity()).isEqualTo("AgenticOrcha");
    }

    @Test
    void pausedFlagMapsToPausedStatus() {
        Map<String, Object> raw = baseAgent();
        raw.put("paused", true);
        AgentDto dto = AgentService.toAgentDto(raw);

        assertThat(dto.status()).isEqualTo(AgentStatus.PAUSED);
    }

    @Test
    void listAgentsPaginatesClientSide() {
        when(fipAgentClient.listAgents()).thenReturn(List.of(
                agentMap("a1"), agentMap("a2"), agentMap("a3"),
                agentMap("a4"), agentMap("a5"), agentMap("a6")));

        PageResponse<AgentDto> page = service.listAgents(principal, new PageRequest(1, 2));

        assertThat(page.total()).isEqualTo(6);
        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).id()).isEqualTo("a1");
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    void listAgentsRespectsSecondPage() {
        when(fipAgentClient.listAgents()).thenReturn(List.of(
                agentMap("a1"), agentMap("a2"), agentMap("a3"),
                agentMap("a4"), agentMap("a5"), agentMap("a6")));

        PageResponse<AgentDto> page = service.listAgents(principal, new PageRequest(2, 2));

        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).id()).isEqualTo("a3");
    }

    @Test
    void getAgentReturnsNormalizedDto() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        AgentDto dto = service.getAgent(principal, "a1");

        assertThat(dto.id()).isEqualTo("a1");
        assertThat(dto.ownerType()).isEqualTo(OwnerType.PLATFORM);
        assertThat(dto.identity()).isEqualTo("AgenticOrcha");
    }

    @Test
    void getAgentThrowsResourceNotFoundOnEmptyBody() {
        when(fipAgentClient.getAgent("missing")).thenReturn(Map.of());

        assertThatThrownBy(() -> service.getAgent(principal, "missing"))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void getAgentThrowsValidationOnBlankId() {
        assertThatThrownBy(() -> service.getAgent(principal, "  "))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void getAgentDetailJoinsSkillsByAgentId() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        Map<String, Object> s1 = new HashMap<>();
        s1.put("name", "skill-a");
        s1.put("type", "tool");
        s1.put("display_name", "Skill A");
        s1.put("agent_id", "a1");

        Map<String, Object> s2 = new HashMap<>();
        s2.put("name", "skill-b");
        s2.put("type", "llm");
        s2.put("agent_id", "other");

        when(fipSkillClient.listSkills()).thenReturn(List.of(s1, s2));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.agent().id()).isEqualTo("a1");
        assertThat(detail.skills()).hasSize(1);
        SkillRefDto skill = detail.skills().get(0);
        assertThat(skill.name()).isEqualTo("skill-a");
        assertThat(skill.displayName()).isEqualTo("Skill A");
        assertThat(detail.versions()).isEmpty();
    }

    /**
     * Phase P0-A — 共享 skill 修复主测试场景。
     *
     * <p>gateway 现在对每个 skill 返回 {@code agent_ids[]} (所有 binding),
     * {@code agent_id} 字段保留为第一个 binding 的 agent_id (legacy 向后兼容)。
     * 共享 skill 被两个 agent 同时绑定时, 两个 agent 的 detail 都要能命中。
     */
    @Test
    void getAgentDetailIncludesSharedSkillVisibleToBothAgents() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        Map<String, Object> shared = new HashMap<>();
        shared.put("name", "shared-fast-search");
        shared.put("type", "tool");
        shared.put("display_name", "Fast Search");
        shared.put("agent_id", "a1");                    // legacy: 第一个 binding
        shared.put("agent_ids", List.of("a1", "a2"));     // 所有 binding

        Map<String, Object> onlyA2 = new HashMap<>();
        onlyA2.put("name", "agent2-only");
        onlyA2.put("agent_id", "a2");
        onlyA2.put("agent_ids", List.of("a2"));

        when(fipSkillClient.listSkills()).thenReturn(List.of(shared, onlyA2));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.skills()).hasSize(1);
        assertThat(detail.skills().get(0).name()).isEqualTo("shared-fast-search");
    }

    @Test
    void getAgentDetailSharedSkillAlsoVisibleFromSecondAgent() {
        // 同一个 shared skill, 这次查 a2 的视图, 也要命中。
        when(fipAgentClient.getAgent("a2")).thenReturn(agentMap("a2"));

        Map<String, Object> shared = new HashMap<>();
        shared.put("name", "shared-fast-search");
        shared.put("agent_id", "a1");                    // legacy 字段错指向 a1
        shared.put("agent_ids", List.of("a1", "a2"));     // 但 agent_ids 包含 a2

        when(fipSkillClient.listSkills()).thenReturn(List.of(shared));

        AgentDetailDto detail = service.getAgentDetail(principal, "a2");

        assertThat(detail.skills()).hasSize(1);
        assertThat(detail.skills().get(0).name()).isEqualTo("shared-fast-search");
    }

    /**
     * Phase P0-A — 旧 payload 兼容: 没有 agent_ids[] 字段时, 仍用单 agent_id 匹配。
     */
    @Test
    void getAgentDetailFallsBackToLegacyAgentIdWhenAgentIdsAbsent() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        Map<String, Object> legacy = new HashMap<>();
        legacy.put("name", "legacy-skill");
        legacy.put("agent_id", "a1");
        // 故意不放 agent_ids[]

        Map<String, Object> other = new HashMap<>();
        other.put("name", "other-skill");
        other.put("agent_id", "a2");

        when(fipSkillClient.listSkills()).thenReturn(List.of(legacy, other));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.skills()).hasSize(1);
        assertThat(detail.skills().get(0).name()).isEqualTo("legacy-skill");
    }

    /**
     * Phase P0-A — agent_ids=空 + agent_id=空 的 skill 既不算绑定任何 agent,
     * 也不会被任意 agent 的 filter 选中(避免误把"未绑定" skill 显示到任一 agent)。
     */
    @Test
    void getAgentDetailSkipsUnboundSkill() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        Map<String, Object> unbound = new HashMap<>();
        unbound.put("name", "orphan");
        unbound.put("agent_id", "");
        unbound.put("agent_ids", List.of());

        when(fipSkillClient.listSkills()).thenReturn(List.of(unbound));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.skills()).isEmpty();
    }

    @Test
    void getAgentDetailReturnsEmptySkillsWhenFipSkillDown() {
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));
        when(fipSkillClient.listSkills())
                .thenThrow(new BizException(ErrorCode.FIP_UNREACHABLE, "down", new RuntimeException()));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.agent().id()).isEqualTo("a1");
        assertThat(detail.skills()).isEmpty();
        assertThat(detail.versions()).isEmpty();
    }

    @Test
    void toSkillRefDtoMapsFipFields() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("name", "n");
        raw.put("type", "t");
        raw.put("display_name", "DN");
        raw.put("description", "desc");
        raw.put("version", "1.0.0");

        SkillRefDto dto = AgentService.toSkillRefDto(raw);

        assertThat(dto.name()).isEqualTo("n");
        assertThat(dto.displayName()).isEqualTo("DN");
        assertThat(dto.version()).isEqualTo("1.0.0");
    }

    // ──────────────── Phase P1-A — SkillRefDto.agentIds / sharedCount ────────────────

    @Test
    void toSkillRefDtoReadsAgentIdsArrayForSharedBadge() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("name", "fast-search");
        raw.put("display_name", "快速检索");
        raw.put("agent_ids", List.of("a1", "a2", "a3"));

        SkillRefDto dto = AgentService.toSkillRefDto(raw);

        assertThat(dto.agentIds()).containsExactly("a1", "a2", "a3");
        assertThat(dto.sharedCount()).isEqualTo(3);
    }

    @Test
    void toSkillRefDtoFallsBackToLegacyAgentIdWhenArrayAbsent() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("name", "solo");
        raw.put("agent_id", "a1");

        SkillRefDto dto = AgentService.toSkillRefDto(raw);

        assertThat(dto.agentIds()).containsExactly("a1");
        assertThat(dto.sharedCount()).isEqualTo(1);
    }

    @Test
    void toSkillRefDtoReportsSharedCountOneWhenNoAgentIdsAtAll() {
        // Legacy payload with no agent_id and no agent_ids[] — treat as
        // single-binding (no shared badge).
        Map<String, Object> raw = new HashMap<>();
        raw.put("name", "unbound-skill");

        SkillRefDto dto = AgentService.toSkillRefDto(raw);

        assertThat(dto.agentIds()).isEmpty();
        assertThat(dto.sharedCount()).isEqualTo(1);
    }

    @Test
    void readSkillAgentIdsTrimsAndSkipsNulls() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("agent_ids", java.util.Arrays.asList("a1", null, " a2 ", "  ", "a3"));

        List<String> ids = AgentService.readSkillAgentIds(raw);

        assertThat(ids).containsExactly("a1", "a2", "a3");
    }

    @Test
    void getAgentDetailSkillRefDtoCarriesAgentIdsForSharedBadge() {
        // End-to-end: a skill bound to (a1, a2, a3) appears under a1's detail
        // and its SkillRefDto carries the full agentIds list (so the UI can
        // render the "shared" badge).
        when(fipAgentClient.getAgent("a1")).thenReturn(agentMap("a1"));

        Map<String, Object> shared = new HashMap<>();
        shared.put("name", "fast-search");
        shared.put("display_name", "快速检索");
        shared.put("agent_ids", List.of("a1", "a2", "a3"));

        Map<String, Object> solo = new HashMap<>();
        solo.put("name", "weekly-report");
        solo.put("agent_id", "a1");

        when(fipSkillClient.listSkills()).thenReturn(List.of(shared, solo));

        AgentDetailDto detail = service.getAgentDetail(principal, "a1");

        assertThat(detail.skills()).hasSize(2);

        SkillRefDto fastSearch = detail.skills().stream()
                .filter(s -> "fast-search".equals(s.name()))
                .findFirst().orElseThrow();
        assertThat(fastSearch.agentIds()).containsExactly("a1", "a2", "a3");
        assertThat(fastSearch.sharedCount()).isEqualTo(3);

        SkillRefDto weekly = detail.skills().stream()
                .filter(s -> "weekly-report".equals(s.name()))
                .findFirst().orElseThrow();
        assertThat(weekly.agentIds()).containsExactly("a1");
        assertThat(weekly.sharedCount()).isEqualTo(1);
    }

    @Test
    void createAgentNormalizesFipResponse() {
        // fip returns the dual-field map; verify the service normalizes it via
        // toAgentDto (owner_type=2 → PLATFORM, identity defaults, status RUNNING).
        when(fipAgentWriteClient.createAgent(any())).thenReturn(Map.of(
                "agent_id", "9",
                "name", "客服助手",
                "description", "处理客户问题",
                "owner_type", 2,
                "owner_id", "tenant-1",
                "version_type", 2,
                "AGENT_IDENTITY_NAME", "AgenticOrcha",
                "status", "RUNNING",
                "updated_at", 1756483200L));

        AgentDto created = service.createAgent(principal,
                new CreateAgentRequest("客服助手", "处理客户问题",
                        OwnerType.PLATFORM, "AgenticOrcha", "tenant-1"));

        assertThat(created.id()).isEqualTo("9");
        assertThat(created.name()).isEqualTo("客服助手");
        assertThat(created.description()).isEqualTo("处理客户问题");
        assertThat(created.ownerType()).isEqualTo(OwnerType.PLATFORM);
        assertThat(created.ownerId()).isEqualTo("tenant-1");
        assertThat(created.identity()).isEqualTo("AgenticOrcha");
        assertThat(created.status()).isEqualTo(AgentStatus.RUNNING);
        assertThat(created.updatedAt()).isNotNull();
        // Verify the body forwarded to fip is the toMap() shape, not the request record
        org.mockito.ArgumentCaptor<Map<String, Object>> captor =
                org.mockito.ArgumentCaptor.forClass(Map.class);
        org.mockito.Mockito.verify(fipAgentWriteClient).createAgent(captor.capture());
        assertThat(captor.getValue()).containsKeys("name");
        assertThat(captor.getValue()).doesNotContainKey("owner_type"); // dropped per toMap() contract
    }

    @Test
    void createAgentDefaultsIdentityWhenMissingInResponse() {
        // HashMap (not Map.of) so we can model missing fip fields as null —
        // toAgentDto must default identity to "AgenticOrcha" in that case.
        java.util.HashMap<String, Object> fipResp = new java.util.HashMap<>();
        fipResp.put("agent_id", "10");
        fipResp.put("name", "agent-x");
        fipResp.put("description", "desc");
        fipResp.put("owner_type", 1);              // PERSONAL
        fipResp.put("owner_id", null);
        fipResp.put("version_type", 2);
        fipResp.put("AGENT_IDENTITY_NAME", null);   // missing → defaulted
        fipResp.put("status", "RUNNING");
        fipResp.put("updated_at", 1756483200L);
        when(fipAgentWriteClient.createAgent(any())).thenReturn(fipResp);

        AgentDto created = service.createAgent(principal,
                new CreateAgentRequest("agent-x", "desc", OwnerType.PERSONAL, "  ", null));

        assertThat(created.identity()).isEqualTo("AgenticOrcha");
        assertThat(created.ownerType()).isEqualTo(OwnerType.PERSONAL);
    }

    @Test
    void createAgentPropagates4xxFromFip() {
        // Service must NOT swallow HttpClientErrorException — let ApiV1ControllerAdvice
        // map it to RESOURCE_CONFLICT / RESOURCE_NOT_FOUND / etc.
        org.springframework.web.client.HttpClientErrorException conflict =
                new org.springframework.web.client.HttpClientErrorException(
                        org.springframework.http.HttpStatus.CONFLICT, "Conflict",
                        org.springframework.http.HttpHeaders.EMPTY,
                        "{\"detail\":\"agent name exists\"}".getBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
        when(fipAgentWriteClient.createAgent(any())).thenThrow(conflict);

        assertThatThrownBy(() -> service.createAgent(principal,
                new CreateAgentRequest("agent-y", "desc", null, null, null)))
                .isSameAs(conflict);
    }

    @Test
    void createAgentThrowsValidationOnBlankName() {
        assertThatThrownBy(() -> service.createAgent(principal,
                new CreateAgentRequest("  ", "desc", OwnerType.PLATFORM, null, null)))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void createAgentThrowsForbiddenOnNullPrincipal() {
        assertThatThrownBy(() -> service.createAgent(null,
                new CreateAgentRequest("agent-z", "desc", OwnerType.PLATFORM, null, null)))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
    }

    // --- helpers ---

    private static Map<String, Object> baseAgent() {
        Map<String, Object> m = new HashMap<>();
        m.put("agent_id", "a-base");
        m.put("name", "base");
        m.put("description", "base desc");
        m.put("owner_type", 2);
        m.put("owner_id", "tenant-1");
        m.put("version_type", 2);
        m.put("AGENT_IDENTITY_NAME", "AgenticOrcha");
        m.put("updated_at", 1756483200L);
        return m;
    }

    private static Map<String, Object> agentMap(String id) {
        Map<String, Object> m = baseAgent();
        m.put("agent_id", id);
        m.put("name", "agent-" + id);
        return m;
    }
}