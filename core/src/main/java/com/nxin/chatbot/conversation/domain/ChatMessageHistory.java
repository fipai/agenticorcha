package com.nxin.chatbot.conversation.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 聊天记录
 * chat_message_history
 */
@Data
public class ChatMessageHistory implements Serializable {
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 数字人识别码 dh type 202307131200 00001
     */
    private String humanCode;

    /**
     * 通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0
     */
    private Integer roleType;

    /**
     * 消息会话/轮次
     */
    private String conversationId;

    /**
     * 问题id
     */
    private String questionId;
    /**
     * 请求问题参数
     */
    private String params;

    /**
     * 聊天记录
     */
    private String content;

    /**
     * 序号
     */
    private Integer position;

    /**
     * 消耗token数
     */
    private Integer tokenNum;

    /**
     * 是否包含数字人回复：0-否, 1-是
     */
    private Boolean hasHumanResponse;

    /**
     * 是否已读：0-未读, 1-已读（针对数字人回复）
     */
    private Boolean isRead;

    /**
     * 阅读时间
     */
    private Date readTime;

    /**
     * 当前记录中的消息总数
     */
    private Integer messageCount;

    /**
     * 最后一条消息类型：user/human
     */
    private String lastMessageType;

    /**
     * 系统id
     */
    private Integer systemId;

    /**
     * 企业ID（Org）；{@code 0}=未设置
     */
    private String enterpriseId;

    /**
     * 业务集团ID（WebhookVo.groupId / chat_stage.group_id）；{@code 0}=未设置。
     * <p>与会话文件夹 {@code chat_message_conversation.group_id} 同名不同义。</p>
     */
    private String groupId;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;


}