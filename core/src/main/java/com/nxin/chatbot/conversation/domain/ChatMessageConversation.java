package com.nxin.chatbot.conversation.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 会话表
 * chat_message_conversation
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ChatMessageConversation extends PageInfo implements Serializable {
    private Long id;

    /**
     * 消息会话/轮次
     */
    private String conversationId;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 数字人识别码 dh type 202307131200 00001
     */
    private String humanCode;

    /**
     * 扩展端侧设备ID 例如机器人id
     */
    private String exId;

    /**
     * 企业Id
     */
    private String enterpriseId;

    /**
     * 轮次标题 截取第一个问题前100
     */
    private String title;

    /**
     * 通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0
     */
    private Integer roleType;

    /**
     * 会话类型：1-正常会话，2-任务会话，3-爱思claw消息推送
     */
    private Integer conversationType;

    /**
     * 会话分组id，0表示未分组
     */
    private Long groupId;

    /**
     * 是否置顶会话：0-否,1-是
     */
    private Integer isPinned;

    /**
     * 会话置顶时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date sessionPinTime;

    /**
     * 用户未读的数字人回复数量
     */
    private Integer unreadCount;

    /**
     * 用户最后已读的问题id
     */
    private String lastReadQuestionId;

    /**
     * 用户最后阅读时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date lastReadTime;

    /**
     * 消息总数
     */
    private Integer messageTotal;

    /**
     * 用户消息数量
     */
    private Integer userMessageCount;

    /**
     * 数字人消息数量
     */
    private Integer humanMessageCount;

    /**
     * 用户最后提问时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date lastUserMessageTime;

    /**
     * 数字人最后回复时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss" , timezone = "GMT+8")
    private Date lastHumanMessageTime;

    /**
     * 系统id
     */
    private Integer systemId;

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
     * 客户端IP地址
     */
    private String ipAddress;

    /**
     * 请求url
     */
    private String reqUrl;

    /**
     * 消息历史游标（chat_message_history.id）。
     * 向上翻页时传当前列表最旧一条消息的 id，列表仅返回 id 小于该值的更早消息。
     */
    private Long historyId;

    /**
     * 会话列表：需排除的 conversationId 列表。
     */
    private List<String> excludeConversationIdList;

    /**
     * 会话消息列表：结束时间戳（毫秒），仅返回 create_time 早于等于该时间的消息。
     */
    private Long endTimestamp;

    @Serial
    private static final long serialVersionUID = 1L;

    public static ChatMessageConversation getConversation(WebhookVo webhookVo, String systemId, DigitalHuman digitalHuman, long time, String name) {
        ChatMessageConversation con = new ChatMessageConversation();
        con.setConversationId(webhookVo.getConversationId());
        if (!StringUtils.isBlank(name)) {
            con.setTitle(name);
        } else {
            if (webhookVo.getMessages().getTitle().length() > 100) {
                con.setTitle(webhookVo.getMessages().getTitle().substring(0, 100));
            } else {
                con.setTitle(webhookVo.getMessages().getTitle());
            }
        }

        if (null != webhookVo.getMsgInput()){
            JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            if (msgInput.containsKey("exId")){
                con.setExId(msgInput.get("exId").toString());
            }
        }
        if (StringUtils.isNotEmpty(webhookVo.getEnterpriseId())){
            con.setEnterpriseId(webhookVo.getEnterpriseId());
        }
        con.setUserId(Long.parseLong(webhookVo.getBoId()));
        con.setSystemId(Integer.parseInt(systemId));
        con.setHumanCode(digitalHuman.getCode());
        con.setRoleType(ResolvedChannelSupport.resolveHistoryRoleType(webhookVo, digitalHuman.getRoleType()));
        con.setConversationType(1);
        // 初始化统计字段
        con.setUnreadCount(0);
        con.setLastReadQuestionId("");
        con.setMessageTotal(0);
        con.setUserMessageCount(0);
        con.setHumanMessageCount(0);
        return con;
    }
}
