package com.fip.chatbot.llm.dto;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.llm.enums.ChannelRouteReason;

/**
 * 技能场景通道解析结果。
 */
public record SkillChannelResolve(BotChannel botChannel, ChannelRouteReason routeReason) {

    public static SkillChannelResolve empty() {
        return new SkillChannelResolve(null, null);
    }

    public static SkillChannelResolve of(BotChannel botChannel, ChannelRouteReason routeReason) {
        return new SkillChannelResolve(botChannel, routeReason);
    }
}
