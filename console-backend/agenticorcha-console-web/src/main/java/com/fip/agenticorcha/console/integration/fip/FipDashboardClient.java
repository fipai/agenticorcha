package com.fip.agenticorcha.console.integration.fip;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.Optional;

/**
 * Dashboard 聚合类读端点的客户端。
 *
 * <p>只走 {@code fipDashboardRestTemplate}（1.5s connect / 3s read，无重试）。
 * 失败一律返回 {@link Optional#empty()}，由 service 层翻译成
 * {@code DataSource.UNAVAILABLE} + 字段置 null，而不是抛 502：
 * 指标页缺一个数字不该让整页报错。
 */
@Component
@Slf4j
public class FipDashboardClient {

    private final RestTemplate rest;

    public FipDashboardClient(@Qualifier("fipDashboardRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    /**
     * 活跃度聚合：DAU / 调用次数 / 每日曲线。
     *
     * @param days 回看天数
     */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> activity(int days) {
        try {
            Map<String, Object> body = rest.getForObject(
                    "/api/v1/dashboard/activity?days={days}", Map.class, days);
            return Optional.ofNullable(body);
        } catch (Exception e) {
            log.warn("gateway activity aggregate unavailable: {}", e.toString());
            return Optional.empty();
        }
    }

    /**
     * Token 用量聚合：总量 / 分项 / byAgent / byVendor / 时序。
     *
     * @param days       回看天数
     * @param bucketDays 每个 bucket 覆盖的天数
     */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> token(int days, int bucketDays) {
        try {
            Map<String, Object> body = rest.getForObject(
                    "/api/v1/dashboard/token?days={days}&bucket_days={bucketDays}",
                    Map.class, days, bucketDays);
            return Optional.ofNullable(body);
        } catch (Exception e) {
            log.warn("gateway token aggregate unavailable: {}", e.toString());
            return Optional.empty();
        }
    }
}
