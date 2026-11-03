package com.fip.agenticorcha.console.api.v1.dashboard.service;

import com.fip.agenticorcha.console.api.v1.dashboard.dto.TimeBucket;
import com.fip.agenticorcha.console.api.v1.dashboard.dto.TokenUsageDto;
import com.fip.agenticorcha.console.common.datasource.DataSource;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipDashboardClient;
import com.fip.agenticorcha.console.integration.fip.FipPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@code GET /api/v1/dashboard/token} 的服务层。
 *
 * <p>数据源是 unified gateway 的 {@code /api/v1/dashboard/token} —— 那是对
 * {@code token_usage} 表的真实聚合（每条 chat 结束后由 agent gateway 上报）。
 *
 * <p>gateway 不可用 → 全部字段 null + {@code dataSource=UNAVAILABLE}，
 * 不抛 502。上游可用但库里没记录 → 真实的 0 + {@code dataSource=REAL}。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TokenService {

    private static final int WINDOW_DAYS = 30;
    private static final int BUCKET_DAYS = 1;

    private final FipDashboardClient dashboardClient;

    public TokenUsageDto tokenUsage(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }

        Optional<Map<String, Object>> body = dashboardClient.token(WINDOW_DAYS, BUCKET_DAYS);
        if (body.isEmpty()) {
            return new TokenUsageDto(null, null, null, Map.of(), Map.of(), List.of(),
                    DataSource.UNAVAILABLE);
        }

        Map<String, Object> raw = body.get();
        Long total = FipPayload.asLong(raw.get("totalTokens"));
        Long prompt = FipPayload.asLong(raw.get("promptTokens"));
        Long completion = FipPayload.asLong(raw.get("completionTokens"));
        Map<String, Long> byAgent = FipPayload.asLongMap(raw.get("byAgent"));
        Map<String, Long> byVendor = FipPayload.asLongMap(raw.get("byVendor"));
        List<TimeBucket> timeseries = readTimeseries(raw.get("timeseries"));

        log.debug("token usage total={} byAgent={} byVendor={} buckets={}",
                total, byAgent.size(), byVendor.size(), timeseries.size());

        return new TokenUsageDto(total, prompt, completion, byAgent, byVendor, timeseries,
                DataSource.REAL);
    }

    private static List<TimeBucket> readTimeseries(Object raw) {
        List<TimeBucket> out = new ArrayList<>();
        for (Map<String, Object> item : FipPayload.asMapList(raw)) {
            Instant ts = FipPayload.asInstant(item.get("timestamp"));
            Long tokens = FipPayload.asLong(item.get("tokens"));
            if (ts == null || tokens == null) {
                continue;
            }
            out.add(new TimeBucket(ts, tokens));
        }
        return out;
    }
}
