package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.vo.QuestionModelCountVo;
import com.nxin.chatbot.digital.vo.StatisticTotalVo;
import com.nxin.chatbot.digital.vo.TokenUsageGroupVo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Token 统计聚合辅助。
 */
public final class TokenUsageStatisticSupport {

    private static final int DEFAULT_RANK_LIMIT = 10;
    private static final int MAX_RANK_LIMIT = 100;
    private static final int MODEL_COUNT_BUCKET_THRESHOLD = 5;

    private TokenUsageStatisticSupport() {
    }

    public static StatisticParam normalizeRankLimit(StatisticParam param) {
        StatisticParam normalized = StatisticParamSupport.normalize(param);
        Integer limit = normalized.getRankLimit();
        if (limit == null || limit <= 0) {
            normalized.setRankLimit(DEFAULT_RANK_LIMIT);
        } else if (limit > MAX_RANK_LIMIT) {
            normalized.setRankLimit(MAX_RANK_LIMIT);
        }
        return normalized;
    }

    public static List<TokenUsageGroupVo> withSharePercent(List<TokenUsageGroupVo> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        long total = rows.stream().mapToLong(TokenUsageGroupVo::getTokenCount).sum();
        for (TokenUsageGroupVo row : rows) {
            if (total <= 0) {
                row.setSharePercent(0D);
            } else {
                double percent = row.getTokenCount() * 100D / total;
                row.setSharePercent(BigDecimal.valueOf(percent)
                        .setScale(1, RoundingMode.HALF_UP)
                        .doubleValue());
            }
        }
        return rows;
    }

    /**
     * 为分组行补充缓存命中率（仅基于 cache_hit / cache_miss）。
     */
    public static List<TokenUsageGroupVo> withCacheHitRatePercent(List<TokenUsageGroupVo> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        for (TokenUsageGroupVo row : rows) {
            row.setCacheHitRatePercent(calcCacheHitRatePercent(
                    row.getCacheHitTokenCount(), row.getCacheMissTokenCount()));
        }
        return rows;
    }

    static Double calcCacheHitRatePercent(long hit, long miss) {
        if (hit <= 0 && miss <= 0) {
            return null;
        }
        long denom = hit + miss;
        if (denom <= 0) {
            return null;
        }
        double percent = hit * 100D / denom;
        return BigDecimal.valueOf(percent)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /**
     * 按问答数计算 cache 命中/未命中单问均值（四舍五入为整数）。
     */
    public static void applyCacheQuestionAverages(StatisticTotalVo total) {
        if (total == null) {
            return;
        }
        int questionCount = total.getQuestionTotalCount();
        if (questionCount <= 0) {
            total.setAvgCacheHitTokenPerQuestion(null);
            total.setAvgCacheMissTokenPerQuestion(null);
            return;
        }
        total.setAvgCacheHitTokenPerQuestion(roundAverage(
                total.getCacheHitTokenTotalCount(), questionCount));
        total.setAvgCacheMissTokenPerQuestion(roundAverage(
                total.getCacheMissTokenTotalCount(), questionCount));
    }

    private static long roundAverage(long totalCount, int questionCount) {
        return BigDecimal.valueOf(totalCount)
                .divide(BigDecimal.valueOf(questionCount), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    private static double roundOneDecimal(double value) {
        return BigDecimal.valueOf(value)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /**
     * 将原始「每问模型数 → 问题数」合并为 1/2/3/4/5+ 桶并计算占比。
     */
    public static List<QuestionModelCountVo> bucketQuestionModelCounts(List<QuestionModelCountVo> rawRows) {
        if (rawRows == null || rawRows.isEmpty()) {
            return List.of();
        }
        Map<String, Long> bucketCounts = new LinkedHashMap<>();
        for (int i = 1; i < MODEL_COUNT_BUCKET_THRESHOLD; i++) {
            bucketCounts.put(String.valueOf(i), 0L);
        }
        bucketCounts.put(MODEL_COUNT_BUCKET_THRESHOLD + "+", 0L);

        for (QuestionModelCountVo row : rawRows) {
            if (row == null || row.getModelCount() <= 0) {
                continue;
            }
            String label = row.getModelCount() >= MODEL_COUNT_BUCKET_THRESHOLD
                    ? MODEL_COUNT_BUCKET_THRESHOLD + "+"
                    : String.valueOf(row.getModelCount());
            bucketCounts.merge(label, row.getQuestionCount(), Long::sum);
        }

        long total = bucketCounts.values().stream().mapToLong(Long::longValue).sum();
        List<QuestionModelCountVo> result = new ArrayList<>();
        bucketCounts.forEach((label, count) -> {
            if (count <= 0) {
                return;
            }
            QuestionModelCountVo vo = new QuestionModelCountVo();
            vo.setModelCountLabel(label);
            vo.setModelCount(parseBucketModelCount(label));
            vo.setQuestionCount(count);
            if (total <= 0) {
                vo.setSharePercent(0D);
            } else {
                double percent = count * 100D / total;
                vo.setSharePercent(BigDecimal.valueOf(percent)
                        .setScale(1, RoundingMode.HALF_UP)
                        .doubleValue());
            }
            result.add(vo);
        });
        result.sort(Comparator.comparingInt(QuestionModelCountVo::getModelCount));
        return result;
    }

    private static int parseBucketModelCount(String label) {
        if (label.endsWith("+")) {
            return MODEL_COUNT_BUCKET_THRESHOLD;
        }
        return Integer.parseInt(label);
    }
}
