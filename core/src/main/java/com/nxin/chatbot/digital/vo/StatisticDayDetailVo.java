package com.nxin.chatbot.digital.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 统计
 * StatisticParam
 */
@Data
public class StatisticDayDetailVo implements Serializable {

    /**
     * 问题数
     */
    private int questionCount;

    /**
     * 用户数
     */
    private int userCount;


    /**
     *  会话数
     */
    private int conversationCount;


    /**
     * 数字人数量
     */
    private int humanCount;


    /**
     * 消耗token数
     */
    private long tokenCount;

    /**
     * 输入 token 数
     */
    private long inputTokenCount;

    /**
     * 输出 token 数
     */
    private long outputTokenCount;

    /**
     * 缓存命中 token 数
     */
    private long cacheHitTokenCount;

    /**
     * 缓存未命中 token 数
     */
    private long cacheMissTokenCount;

    /**
     * 日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date date;


    /**
     * 模型名称
     */
    private String modelName;

    /**
     * 通道来源（channelDayList 使用）
     */
    private String channelSource;

    /**
     * 问题Id
     */
    private String questionId;

    @Serial
    private static final long serialVersionUID = 1216200972317647105L;
}