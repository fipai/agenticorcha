package com.nxin.chatbot.llm.dto;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.LLMChannelAndData;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;

/**
 * msgInput 通道路由解析结果。
 */
public record MsgInputRouteOutcome(
        boolean continueFollowingBranches,
        LLMChannelAndData immediateReturn,
        BotChannel botChannel,
        DigitalHuman curHuman,
        ChannelRouteReason routeReason,
        FunctionDetail resolvedSkill) {

    public static MsgInputRouteOutcome continueChain() {
        return new MsgInputRouteOutcome(true, null, null, null, null, null);
    }

    public static MsgInputRouteOutcome fail(LLMChannelAndData data) {
        return new MsgInputRouteOutcome(false, data, null, null, null, null);
    }

    public static MsgInputRouteOutcome success(
            BotChannel botChannel,
            DigitalHuman curHuman,
            ChannelRouteReason routeReason,
            FunctionDetail resolvedSkill) {
        return new MsgInputRouteOutcome(false, null, botChannel, curHuman, routeReason, resolvedSkill);
    }
}
