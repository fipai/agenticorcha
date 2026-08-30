package com.nxin.chatbot.llm.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import lombok.Data;

/**
 * chat_stage_detail
 *
 * @author
 */
@Data
public class ChatStageDetail implements Serializable {
    private Long id;

    /**
     * list id
     */
    private Long listId;

    /**
     * 用户id
     */
    private Long boId;

    /**
     * 集团id
     */
    private Long groupId;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 场级id
     */
    private Long factoryId;

    /**
     * 轮次
     */
    private String messageRound;

    /**
     * 问题id
     */
    private String questionId;

    /**
     * 会话Id
     */
    private String conversationId = "";
    /**
     * 数字人code
     */
    private String humanCode;
    /**
     * 数字人名称
     */
    private String humanName;

    /**
     * 通道Index
     */
    private Integer channelIndex;

    /**
     * 回调内容
     */
    private String content;

    /**
     * 1:问题 2:思考 3：回答
     */
    private Integer contentType;

    /**
     * 回调类型
     */
    private String callbackType;

    /**
     * 回调的时间戳
     */
    private Long callbackTimestamp;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 状态码
     */
    private Boolean status;


    /**
     * icon
     */
    private String portraitUrl;
    @Serial
    private static final long serialVersionUID = 1711003970L;
}