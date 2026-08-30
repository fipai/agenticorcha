package com.nxin.chatbot.llm.domain;

import java.io.Serializable;
import java.util.Date;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;


/**
 * chat_history
 * @author 
 */
@Data
public class ChatHistory implements Serializable {
    private Long id;

    /**
     * 消息轮次
     */
    private String messageRound;

    /**
     * 模型聊天记录
     */
    private String content;
    /**
     * 数据人角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi
     */
    @Min(value = 0, message = "请选择角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi")
    @Max(value = 100, message = "请选择角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi")
    private Byte roleType;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建时间
     */
    private Date createTime;

    private static final long serialVersionUID = 1L;

    public ChatHistory() {
    }

    public ChatHistory(String messageRound, String content) {
        this.messageRound = messageRound;
        this.content = content;
    }

    public ChatHistory(String messageRound, String content, Byte roleType) {
        this.messageRound = messageRound;
        this.content = content;
        this.roleType = roleType;
    }
}