package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * Token 消耗按维度分组汇总（模型 / 通道 / 数字人 / 用户）。
 */
@Data
public class TokenUsageGroupVo implements Serializable {

    private String modelName;

    private String channelSource;

    private String humanCode;

    private Long userId;

    private long tokenCount;

    private long inputTokenCount;

    private long outputTokenCount;

    private long cacheHitTokenCount;

    private long cacheMissTokenCount;

    private long cacheWriteTokenCount;

    /**
     * 占当前结果集 Token 总量百分比（0–100，保留 1 位小数）
     */
    private Double sharePercent;

    /**
     * 缓存命中率（0–100，保留 1 位小数）：cache_hit / (cache_hit + cache_miss)
     */
    private Double cacheHitRatePercent;

    @Serial
    private static final long serialVersionUID = 1L;
}
