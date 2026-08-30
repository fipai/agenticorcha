package com.nxin.agenticorcha.console.api.v1.builder.agents.service;

import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDetailDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentStatus;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.OwnerType;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.SkillRefDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import com.nxin.agenticorcha.console.integration.fip.FipAgentClient;
import com.nxin.agenticorcha.console.integration.fip.FipAgentRawClient;
import com.nxin.agenticorcha.console.integration.fip.FipSkillClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pure-unit tests for {@link AgentService}. No Spring context — we mock the
 * two fip clients and exercise the field-normalization logic directly.
 */
class AgentServiceTest {

    private FipAgentClient fipAgentClient;
    private FipAgentRawClient fipAgentRawClient;
    private FipSkillClient fipSkillClient;
    private AgentService service;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        fipAgentClient = mock(FipAgentClient.class);
        fipAgentRawClient = mock(FipAgentRawClient.class);
        fipSkillClient = mock(FipSkillClient.class);
        service = new AgentService(fipAgentClient, fipAgentRawClient, fipSkillClient);
        principal = new UserPrincipal(
                "u-1", "alice", "tenant-1",
                java.util.Set.of("admin"), java.util.Set.of("platform_admin"),
                java.util.Set.of("agenticorcha"), "JWT");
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
        when(fipAgentRawClient.getAgent("a1")).thenReturn(agentMap("a1"));

        AgentDto dto = service.getAgent(principal, "a1");

        assertThat(dto.id()).isEqualTo("a1");
        assertThat(dto.ownerType()).isEqualTo(OwnerType.PLATFORM);
        assertThat(dto.identity()).isEqualTo("AgenticOrcha");
    }

    @Test
    void getAgentThrowsResourceNotFoundOnEmptyBody() {
        when(fipAgentRawClient.getAgent("missing")).thenReturn(Map.of());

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
        when(fipAgentRawClient.getAgent("a1")).thenReturn(agentMap("a1"));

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

    @Test
    void getAgentDetailReturnsEmptySkillsWhenFipSkillDown() {
        when(fipAgentRawClient.getAgent("a1")).thenReturn(agentMap("a1"));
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