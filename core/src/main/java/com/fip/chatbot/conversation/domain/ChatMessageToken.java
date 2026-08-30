package com.nxin.chatbot.conversation.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 对话token消耗表
 * chat_message_token
 */
@Data
public class ChatMessageToken implements Serializable {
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
     * 模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613
     */
    private String modelName;

    /**
     * 消耗token数量
     */
    private Long tokenNum;

    /**
     * 输入 token 数
     */
    private Long inputTokenNum;

    /**
     * 输出 token 数
     */
    private Long outputTokenNum;

    /**
     * 缓存命中 token 数
     */
    private Long cacheHitTokenNum;

    /**
     * 缓存未命中 token 数
     */
    private Long cacheMissTokenNum;

    /**
     * 缓存写入 token 数
     */
    private Long cacheWriteTokenNum;

    /**
     * 上游 thread_id
     */
    private String threadId;

    /**
     * 通道来源：zxh2/fast/openclaw/legacy
     */
    private String channelSource;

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

    private static final long serialVersionUID = 1L;
}