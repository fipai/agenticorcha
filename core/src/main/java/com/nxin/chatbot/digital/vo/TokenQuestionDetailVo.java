package com.nxin.chatbot.digital.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 单问 Token 下钻明细。
 */
@Data
public class TokenQuestionDetailVo implements Serializable {

    private String questionId;

    private String modelName;

    private String channelSource;

    private Long tokenNum;

    private Long inputTokenNum;

    private Long outputTokenNum;

    private Long cacheHitTokenNum;

    private Long cacheMissTokenNum;

    private Long cacheWriteTokenNum;

    private String threadId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

    @Serial
    private static final long serialVersionUID = 1L;

    public static TokenQuestionDetailVo from(ChatMessageToken token) {
        if (token == null) {
            return null;
        }
        TokenQuestionDetailVo vo = new TokenQuestionDetailVo();
        vo.setQuestionId(token.getQuestionId());
        vo.setModelName(token.getModelName());
        vo.setChannelSource(token.getChannelSource());
        vo.setTokenNum(token.getTokenNum());
        vo.setInputTokenNum(token.getInputTokenNum());
        vo.setOutputTokenNum(token.getOutputTokenNum());
        vo.setCacheHitTokenNum(token.getCacheHitTokenNum());
        vo.setCacheMissTokenNum(token.getCacheMissTokenNum());
        vo.setCacheWriteTokenNum(token.getCacheWriteTokenNum());
        vo.setThreadId(token.getThreadId());
        vo.setCreateTime(token.getCreateTime());
        return vo;
    }
}
