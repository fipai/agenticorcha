package com.nxin.chatbot.digital.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 筛选期内调用多个模型的问题排行。
 */
@Data
public class TokenMultiModelQuestionVo implements Serializable {

    private String questionId;

    private int modelCount;

    private long tokenCount;

    private Long userId;

    private String humanCode;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
