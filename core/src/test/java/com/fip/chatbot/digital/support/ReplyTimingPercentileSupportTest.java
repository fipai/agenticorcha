package com.nxin.chatbot.digital.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nxin.chatbot.digital.vo.ReplyTimingMetricSampleVo;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReplyTimingPercentileSupportTest {

    @Test
    void percentileMs_nearestRankP95() {
        assertEquals(95, ReplyTimingPercentileSupport.percentileMs(
                List.of(10, 20, 30, 40, 50, 60, 70, 80, 90, 100), 0.95));
        assertEquals(100, ReplyTimingPercentileSupport.percentileMs(
                List.of(100, 90, 80, 70, 60, 50, 40, 30, 20, 10), 0.95));
    }

    @Test
    void percentileMs_thirteenSamples_matchesSlowListMax() {
        List<Integer> samples = List.of(
                2609, 2719, 3064, 3251, 4152, 4494, 6091, 8045, 8345, 9889, 11166, 33882, 74049);
        assertEquals(74049, ReplyTimingPercentileSupport.percentileMs(samples, 0.95));
    }

    @Test
    void percentileMs_emptyReturnsNull() {
        assertNull(ReplyTimingPercentileSupport.percentileMs(List.of(), 0.95));
        assertNull(ReplyTimingPercentileSupport.percentileMs(null, 0.95));
    }

    @Test
    void p95ByGroupKey_groupsByEntryPoint() {
        ReplyTimingMetricSampleVo a1 = sample("web", 100);
        ReplyTimingMetricSampleVo a2 = sample("web", 200);
        ReplyTimingMetricSampleVo b1 = sample("api", 50);

        Map<String, Integer> p95 = ReplyTimingPercentileSupport.p95ByGroupKey(List.of(a1, a2, b1));

        assertEquals(200, p95.get("web"));
        assertEquals(50, p95.get("api"));
    }

    @Test
    void p95ByStatDate_groupsByDay() {
        ReplyTimingMetricSampleVo d1 = daySample("2026-07-01", 100);
        ReplyTimingMetricSampleVo d2 = daySample("2026-07-01", 300);
        ReplyTimingMetricSampleVo d3 = daySample("2026-07-02", 80);

        Map<String, Integer> p95 = ReplyTimingPercentileSupport.p95ByStatDate(List.of(d1, d2, d3));

        assertEquals(300, p95.get("2026-07-01"));
        assertEquals(80, p95.get("2026-07-02"));
    }

    @Test
    void enrichMissingGroup_returnsNullLookup() {
        Map<String, Integer> p95 = ReplyTimingPercentileSupport.p95ByGroupKey(List.of(sample("web", 100)));
        assertNull(p95.get("missing"));
    }

    private static ReplyTimingMetricSampleVo sample(String groupKey, int totalMs) {
        ReplyTimingMetricSampleVo vo = new ReplyTimingMetricSampleVo();
        vo.setGroupKey(groupKey);
        vo.setTotalMs(totalMs);
        return vo;
    }

    private static ReplyTimingMetricSampleVo daySample(String day, int totalMs) {
        ReplyTimingMetricSampleVo vo = new ReplyTimingMetricSampleVo();
        vo.setStatDate(Date.valueOf(day));
        vo.setTotalMs(totalMs);
        return vo;
    }
}
