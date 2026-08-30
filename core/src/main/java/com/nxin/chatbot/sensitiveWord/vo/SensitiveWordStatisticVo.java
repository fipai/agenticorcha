package com.nxin.chatbot.sensitiveWord.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 敏感词统计结果 VO
 * 
 * @author system
 * @date 2025-01-XX
 */
@Data
public class SensitiveWordStatisticVo implements Serializable {

    /**
     * 日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date date;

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
    private static final long serialVersionUID = 5499172759230178418L;
}

