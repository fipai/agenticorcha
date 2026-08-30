package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统计
 * StatisticParam
 */
@Data
public class StatisticTotalVo implements Serializable {

    /**
     * 总问题数
     */
    private int questionTotalCount;

    /**
     * 总用户数
     */
    private int userTotalCount;

    /**
     * token总数
     */
    private long tokenTotalCount;

    /**
     * 输入 token 总数
     */
    private long inputTokenTotalCount;

    /**
     * 输出 token 总数
     */
    private long outputTokenTotalCount;

    /**
     * 缓存命中 token 总数
     */
    private long cacheHitTokenTotalCount;

    /**
     * 缓存未命中 token 总数
     */
    private long cacheMissTokenTotalCount;

    /**
     * 单问平均缓存命中 token（cache_hit 总量 / 问答数，整数）
     */
    private Long avgCacheHitTokenPerQuestion;

    /**
     * 单问平均缓存未命中 token（cache_miss 总量 / 问答数，整数）
     */
    private Long avgCacheMissTokenPerQuestion;

    /**
     * 会话总数（筛选条件下 distinct conversation_id）
     */
    private int conversationTotalCount;

    /**
     * 活跃数字人数量（筛选条件下 distinct human_code）
     */
    private int humanTotalCount;

    @Serial
    private static final long serialVersionUID = 1216200972317647105L;
}