package com.fip.chatbot.rasa.vo;

import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.common.utils.DateTimeUtils;
import com.fip.chatbot.common.utils.StringUtils;
import com.fip.chatbot.llm.service.channel.zxh.ZXHChatStreamResponseBase;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.Date;

/**
 * webhook 参数类
 *
 * @author slj
 * @date 2023/06/08 10:22
 **/
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = false)
public class WebhookVo extends Webhook {
    /**
     * 请求时间戳
     */
    String ts = DateTimeUtils.dateFormat(new Date(), DateTimeUtils.DATE_TIME_MILLI_FORMAT);
    /**
     * 对话信息
     */
    Messages messages;
    /**
     * 业务code
     */
    String code;
    /**
     * 业务类型 1-ZNT公众号id  3-数字人
     */
    Integer type;
    /**
     * 对话id
     */
    String conversationId;
    /**
     * 用户id
     */
    String boId;
    /**
     * 企业id
     */
    String enterpriseId;
    /**
     * 集团id
     */
    String groupId;
    /**
     * 场名
     */
    String farmName;
    /**
     * 场 ID
     */
    String factoryId;
    /**
     * 场 类型
     */
    Integer systems;
    /**
     * 会话轮次
     */
    String messageRound;
    /**
     * 问话id
     */
    String questionId = "-1";
    /**
     * 用户ip所在地址(地址省/市)
     */
    String locationInfo = "";

    /**
     * 用户ip地址
     */
    String ipAddress = "";
    /**
     * msgInput ---扩展消息字段--原数据
     */
    String msgInput;

    /**
     * OpenIM 应用 id（im-hook 传入），用于异步回调路由至 im-hook；智农通旧链路为 null
     */
    private Integer appId;

    /**
     * 1-企联网/智农通  164-三智数字人 3-ai.nxin.com
     */
    private String systemId;
    private Integer position;
    private String createTime = String.valueOf(System.currentTimeMillis());
    /**
     * 接口通道：znt-znt消息通道 chat_bot-chat_bot消息通道 2025-02-22
     */
    private String messageChannel;
    /**
     * 路由后实际使用的通道 botId（LLMChannelFactory 写入）
     */
    private Long resolvedBotId;
    /**
     * 路由后实际通道 roleType（bot_channel.role_type）
     */
    private Integer resolvedRoleType;
    /**
     * 路由后实际通道来源，与 chat_message_token.channel_source 口径一致
     */
    private String channelSource;
    /**
     * 路由后实际通道名称（bot_channel.name）
     */
    private String resolvedChannelName;
    /**
     * 路由原因（见 {@link com.fip.chatbot.llm.enums.ChannelRouteReason}）
     */
    private String channelRouteReason;
    /**
     * 路由命中的技能 id（function_detail.id）
     */
    private Long resolvedSkillId;
    /**
     * 路由命中的技能 code（function_detail.code）
     */
    private String resolvedFunctionCode;
    /**
     * 消息推送：sse 通道 2025-02-22
     */
    private String sseChannel;

    private Boolean captionShow = false;

    /**
     * 是否包含敏感词
     */
    private  Boolean hasSensitive = false;

    /**
     * 请求URL
     */
    private String reqUrl;

    private String humanCode;
    private Integer async = 0;
    /**
     * 耗时分析入口枚举，非持久化（chat_bot / chat_bot_async / znt / bypass / schedule）
     */
    private String timingEntryPoint;
    /** 新任务中心与旧异步会话链路之间的关联 ID。 */
    private String taskRunId;
    private String taskTenantId;
    private ZXHChatStreamResponseBase captionSearchItem;
    // 1-正常会话 2-任务会话 3-openclaw 会话
    private Integer conversationType = 1;

    public String getFactoryKey() {
        return resolveFactoryKey(this.systems, this.factoryId);
    }

    public static String resolveFactoryKey(Integer systems, String factoryId) {
        if (systems == null || StringUtils.isEmpty(factoryId)) {
            return null;
        }
        //1：猪场 pigFarmId
        //2：鸡场 chickenFarmId
        //3：羊场 sheepFarmId
        //7：兔场 rabbitFarmId
        //8：鸭场 duckFarmId
        return switch (systems) {
            case 1 -> "pigFarmId";
            case 2 -> "chickenFarmId";
            case 3 -> "sheepFarmId";
            case 7 -> "rabbitFarmId";
            case 8 -> "duckFarmId";
            default -> null;
        };
    }

    public static String getChatChannelSender(String boId, String conversationId, String questionId) {
//        String res = "";
//        if (StringUtils.isEmpty(boId)) {
//            res += "0_";
//        }
//        return res + conversationId + "_" + questionId;
        return questionId;
    }

    public JSONObject getCustoms() {
        JSONObject custom = new JSONObject(2);
        custom.put("humanCode", humanCode);
        custom.put("sseChannel", sseChannel);
        return custom;
    }

}
