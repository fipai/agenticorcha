package com.nxin.agenticorcha.console.api.v1.dashboard.service;

import com.nxin.agenticorcha.console.api.v1.builder.agents.service.AgentService;
import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;
import com.nxin.agenticorcha.console.api.v1.dashboard.dto.TokenUsageDto;
import com.nxin.agenticorcha.console.api.v1.builder.agents.dto.AgentDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 5 service for {@code GET /api/v1/dashboard/token}.
 *
 * <p>Sources:
 * <ul>
 *   <li>{@code byAgent} — derived from the tenant-visible agent list
 *       (stub value {@code index * 1000} per agent so the frontend has
 *       something to render). The fip token-metrics endpoint is not yet
 *       exposed; when it is, swap to a fip call and remove the derivation.</li>
 *   <li>{@code byVendor} — fixed stub {@code openai → 0, anthropic → 0,
 *       kimi → 0} so the UI always shows known keys with zero values.</li>
 *   <li>{@code timeseries} — 24 hourly buckets ending at {@link Instant#now()}.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TokenService {

    private static final int TIMESERIES_HOURS = 24;
    private static final long STUB_TOKENS_PER_AGENT = 1000L;
    private static final int RECENT_AGENTS_FOR_STUB = 8;

    private final AgentService agentService;

    public TokenUsageDto tokenUsage(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }

        PageResponse<AgentDto> page = agentService.listAgents(
                principal, new PageRequest(1, RECENT_AGENTS_FOR_STUB));
        List<AgentDto> recent = page.items() != null ? page.items() : List.of();

        Map<String, Long> byAgent = new LinkedHashMap<>();
        long totalTokens = 0L;
        for (int i = 0; i < recent.size(); i++) {
            AgentDto a = recent.get(i);
            if (a == null || a.id() == null) continue;
            long t = (i + 1L) * STUB_TOKENS_PER_AGENT;
            byAgent.put(a.id(), t);
            totalTokens += t;
        }

        Map<String, Long> byVendor = new LinkedHashMap<>();
        byVendor.put("openai", 0L);
        byVendor.put("anthropic", 0L);
        byVendor.put("kimi", 0L);

        List<TimeBucket> timeseries = buildHourlyTimeseries();
        long total = timeseries.stream().mapToLong(TimeBucket::tokens).sum();

        log.debug("tokenUsage tenant={} agents={} totalTokens={} bucketTotal={}",
                principal.tenantId(), byAgent.size(), totalTokens, total);

        return new TokenUsageDto(
                totalTokens,
                totalTokens / 2,
                totalTokens - totalTokens / 2,
                byAgent,
                byVendor,
                timeseries
        );
    }

    private static List<TimeBucket> buildHourlyTimeseries() {
        Instant now = Instant.now();
        List<TimeBucket> out = new ArrayList<>(TIMESERIES_HOURS);
        for (int i = TIMESERIES_HOURS - 1; i >= 0; i--) {
            Instant ts = now.minus(Duration.ofHours(i));
            out.add(new TimeBucket(ts, 0L));
        }
        return out;
    }
}