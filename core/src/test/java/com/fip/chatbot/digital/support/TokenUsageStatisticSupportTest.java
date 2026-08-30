package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.digital.vo.QuestionModelCountVo;
import com.nxin.chatbot.digital.vo.StatisticTotalVo;
import com.nxin.chatbot.digital.vo.TokenUsageGroupVo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TokenUsageStatisticSupportTest {

    @Test
    void withSharePercent_distributesByTokenTotal() {
        TokenUsageGroupVo a = new TokenUsageGroupVo();
        a.setTokenCount(750);
        TokenUsageGroupVo b = new TokenUsageGroupVo();
        b.setTokenCount(250);
        TokenUsageStatisticSupport.withSharePercent(List.of(a, b));
        assertEquals(75.0, a.getSharePercent());
        assertEquals(25.0, b.getSharePercent());
    }

    @Test
    void bucketQuestionModelCounts_mergesFivePlusAndSharePercent() {
        QuestionModelCountVo one = new QuestionModelCountVo();
        one.setModelCount(1);
        one.setQuestionCount(80);
        QuestionModelCountVo five = new QuestionModelCountVo();
        five.setModelCount(5);
        five.setQuestionCount(3);
        QuestionModelCountVo seven = new QuestionModelCountVo();
        seven.setModelCount(7);
        seven.setQuestionCount(2);

        List<QuestionModelCountVo> buckets = TokenUsageStatisticSupport.bucketQuestionModelCounts(
                List.of(one, five, seven));

        assertEquals(2, buckets.size());
        assertEquals("1", buckets.get(0).getModelCountLabel());
        assertEquals(80, buckets.get(0).getQuestionCount());
        assertEquals(94.1, buckets.get(0).getSharePercent());
        assertEquals("5+", buckets.get(1).getModelCountLabel());
        assertEquals(5, buckets.get(1).getQuestionCount());
        assertEquals(5.9, buckets.get(1).getSharePercent());
    }

    @Test
    void applyCacheQuestionAverages_dividesByQuestionCount() {
        StatisticTotalVo total = new StatisticTotalVo();
        total.setQuestionTotalCount(4);
        total.setCacheHitTokenTotalCount(800);
        total.setCacheMissTokenTotalCount(200);

        TokenUsageStatisticSupport.applyCacheQuestionAverages(total);

        assertEquals(200L, total.getAvgCacheHitTokenPerQuestion());
        assertEquals(50L, total.getAvgCacheMissTokenPerQuestion());
    }

    @Test
    void applyCacheQuestionAverages_noQuestionCount() {
        StatisticTotalVo total = new StatisticTotalVo();
        total.setQuestionTotalCount(0);
        total.setCacheHitTokenTotalCount(10);

        TokenUsageStatisticSupport.applyCacheQuestionAverages(total);

        assertEquals(null, total.getAvgCacheHitTokenPerQuestion());
        assertEquals(null, total.getAvgCacheMissTokenPerQuestion());
    }

    @Test
    void calcCacheHitRatePercent_hitAndMiss() {
        assertEquals(92.2, TokenUsageStatisticSupport.calcCacheHitRatePercent(41472, 3524));
    }

    @Test
    void calcCacheHitRatePercent_noCacheData() {
        assertEquals(null, TokenUsageStatisticSupport.calcCacheHitRatePercent(0, 0));
    }
}
