package com.nxin.chatbot.conversation.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;
import java.util.List;

/**
 * 会话分组表
 * chat_message_conversation_group
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ChatMessageConversationGroup extends PageInfo {
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 系统id
     */
    private Integer systemId;

    /**
     * 分组名称
     */
    private String groupName;

    /**
     * 是否置顶：0-否,1-是
     */
    private Integer isPinned;

    /**
     * 置顶时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date pinTime;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date createTime;

    /**
     * 更新时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date updateTime;

    /**
     * 分组内会话列表（扩展返回字段，不落库）
     */
    private List<ChatMessageConversation> sessionList;

}
