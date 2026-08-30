package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 单问调用模型数量分布桶。
 */
@Data
public class QuestionModelCountVo implements Serializable {

    /**
     * 展示标签：1、2、3、4、5+
     */
    private String modelCountLabel;

    /**
     * 原始模型数（分桶前，5+ 桶为 5）
     */
    private int modelCount;

    private long questionCount;

    private Double sharePercent;

    @Serial
    private static final long serialVersionUID = 1L;
}
