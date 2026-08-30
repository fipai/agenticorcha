package com.nxin.chatbot.conversation.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * dto
 */
@Data
public class ChatMessageTokenDto implements Serializable {
    /**
     * stage list id
     */
    private Long stageListId;
    /**
     * 消耗token数量
     */
    private Integer tokenNum;


    /**
     * 问题id
     */
    private String questionId;


    @Serial
    private static final long serialVersionUID = 4246302997809714894L;
}