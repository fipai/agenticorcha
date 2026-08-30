package com.nxin.chatbot.llm.enums;

import lombok.Getter;

/**
 * LLM 通道路由原因，与 {@code WebhookVo.channelRouteReason} 对应。
 */
@Getter
public enum ChannelRouteReason {
    HUMAN_DEFAULT("human_default", "数字人默认通道"),
    SKILL_FUNCTION_CODE("skill_function_code", "技能 functionCode 绑定"),
    SKILL_AT_SKILL_ID("skill_at_skill_id", "AI 大脑 @技能 atSkillId"),
    MSG_CHANNEL_ID("msg_channel_id", "msgInput.channelId 显式选路"),
    MSG_BOT_ID("msg_bot_id", "msgInput.botId 显式指定"),
    MSG_HUMAN_CODE("msg_human_code", "@数字人 humanCode"),
    MSG_CHANNEL_ID_FALLBACK("msg_channel_id_fallback", "channelId 未绑定，降级默认通道");

    private final String code;
    private final String label;

    ChannelRouteReason(String code, String label) {
        this.code = code;
        this.label = label;
    }
}
