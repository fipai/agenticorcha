package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.rasa.vo.WebhookVo;

/**
 * 在 {@code LLMChannelFactory} 路由完成后，将实际选用的 LLM 通道写入 {@link WebhookVo}，
 * 供日志、历史入库、token 统计等链路统一读取。
 */
public final class ResolvedChannelSupport {

    private ResolvedChannelSupport() {
    }

    /**
     * 将路由结果写入请求上下文。
     */
    public static void apply(WebhookVo webhookVo, BotChannel botChannel) {
        apply(webhookVo, botChannel, null, null);
    }

    /**
     * 将路由结果与技能/选路原因一并写入请求上下文。
     */
    public static void apply(WebhookVo webhookVo, BotChannel botChannel,
                             ChannelRouteReason routeReason, FunctionDetail skill) {
        if (webhookVo == null || botChannel == null) {
            return;
        }
        if (botChannel.getBotId() != null) {
            webhookVo.setResolvedBotId(botChannel.getBotId());
        }
        if (botChannel.getRoleType() != null) {
            webhookVo.setResolvedRoleType(botChannel.getRoleType().intValue());
        }
        webhookVo.setChannelSource(resolveChannelSource(botChannel.getRoleType()));
        if (StringUtils.isNotBlank(botChannel.getName())) {
            webhookVo.setResolvedChannelName(botChannel.getName().trim());
        }
        if (routeReason != null) {
            webhookVo.setChannelRouteReason(routeReason.getCode());
        }
        if (skill != null) {
            webhookVo.setResolvedSkillId(skill.getId());
            if (StringUtils.isNotBlank(skill.getCode())) {
                webhookVo.setResolvedFunctionCode(skill.getCode().trim());
            }
        }
    }

    /**
     * 与 {@code chat_message_token.channel_source} 口径一致。
     */
    public static String resolveChannelSource(Byte roleType) {
        if (roleType == null) {
            return "";
        }
        String roleTypeId = roleType.toString();
        if (RoleType.ZXH2.getId().equals(roleTypeId)) {
            return "zxh2";
        }
        if (RoleType.FAST_CHANNEL.getId().equals(roleTypeId)) {
            return "fast";
        }
        if (RoleType.OPENCLAW.getId().equals(roleTypeId)) {
            return "openclaw";
        }
        if (RoleType.CLAWAGENT.getId().equals(roleTypeId)) {
            return "clawagent";
        }
        for (RoleType type : RoleType.values()) {
            if (type.getId().equals(roleTypeId)) {
                return type.name().toLowerCase();
            }
        }
        return "unknown";
    }

    /**
     * 优先使用路由阶段写入的 channelSource，缺失时回退到通道实现内默认值。
     */
    public static String effectiveChannelSource(WebhookVo webhookVo, String fallback) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getChannelSource())) {
            return webhookVo.getChannelSource();
        }
        return StringUtils.trimToEmpty(fallback);
    }

    /**
     * 历史入库 roleType：优先实际路由通道，否则数字人默认 roleType。
     */
    public static int resolveHistoryRoleType(WebhookVo webhookVo, Byte digitalHumanRoleType) {
        if (webhookVo != null && webhookVo.getResolvedRoleType() != null) {
            return webhookVo.getResolvedRoleType();
        }
        return digitalHumanRoleType != null ? digitalHumanRoleType.intValue() : 0;
    }
}
