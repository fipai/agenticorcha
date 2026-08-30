package com.nxin.chatbot.sensitiveWord.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 敏感词总数统计结果 VO
 * 统计 check_result 三种状态的总数：1-通过，2-疑似，3-拒绝
 * 
 * @author system
 * @date 2025-01-XX
 */
@Data
public class SensitiveWordTotalStatisticVo implements Serializable {

    /**
     * 通过数量（check_result = 1）
     */
    private Integer passCount;

    /**
     * 疑似数量（check_result = 2）
     */
    private Integer suspectCount;

    /**
     * 拒绝数量（check_result = 3）
     */
    private Integer rejectCount;

    @Serial
    private static final long serialVersionUID = 3545850383457595637L;
}

