package com.nxin.chatbot.llm.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.dto.SkillChannelResolve;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 技能场景通道路由统一入口，按设计文档 §4–§6 固定优先级解析，避免 Factory 内多层回退交织。
 * <p>
 * 三种模式互斥：
 * <ul>
 *   <li>{@link Mode#SCHEDULE} — 仅 {@code function_detail.channel_id}，无则空结果</li>
 *   <li>{@link Mode#AI_BRAIN} — createSkill 模板通道 → msgInput.channelId → atSkill.channel_id → curHuman 默认</li>
 *   <li>{@link Mode#FUNCTION_CODE} — skill.channel_id → msgInput.channelId → curHuman 默认</li>
 * </ul>
 * 选路不再使用 {@code function_detail.human_id}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SkillChannelRouteSupport {

    public enum Mode {
        /** 定时任务 */
        SCHEDULE,
        /** AI 大脑 @技能（非定时） */
        AI_BRAIN,
        /** 兼容版 functionCode */
        FUNCTION_CODE
    }

    private final BotChannelService botChannelService;
    private final DigitalHumanService digitalHumanService;
    private final DigitalHumanChannelService digitalHumanChannelService;

    public static boolean isScheduleTask(WebhookVo webhookVo) {
        return webhookVo != null
                && webhookVo.getConversationType() != null
                && webhookVo.getConversationType() == ConversationType.TASK.getCode();
    }

    public static Mode detectMode(WebhookVo webhookVo, boolean aiBrainPath) {
        if (isScheduleTask(webhookVo)) {
            return Mode.SCHEDULE;
        }
        return aiBrainPath ? Mode.AI_BRAIN : Mode.FUNCTION_CODE;
    }

    /**
     * humanCode 存在且可解析时切换为 @数字人，否则保持会话数字人。
     */
    public DigitalHuman resolveCurHuman(JSONObject msgInput, DigitalHuman sessionHuman) {
        if (msgInput == null || !msgInput.containsKey("humanCode")) {
            return sessionHuman;
        }
        DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(msgInput.getString("humanCode"));
        return human != null ? human : sessionHuman;
    }

    /** 定时任务：仅技能 channel_id */
    public SkillChannelResolve resolveSchedule(FunctionDetail skill) {
        if (skill == null) {
            return SkillChannelResolve.empty();
        }
        BotChannel skillChannel = loadChannel(skill.getChannelId());
        if (skillChannel != null) {
            return SkillChannelResolve.of(skillChannel, ChannelRouteReason.SKILL_AT_SKILL_ID);
        }
        return SkillChannelResolve.empty();
    }

    /** createSkill：仅创建技能模板 channel_id */
    public SkillChannelResolve resolveCreateSkill(FunctionDetail createSkillTemplate) {
        if (createSkillTemplate == null) {
            return SkillChannelResolve.empty();
        }
        BotChannel channel = loadChannel(createSkillTemplate.getChannelId());
        if (channel != null) {
            return SkillChannelResolve.of(channel, ChannelRouteReason.SKILL_AT_SKILL_ID);
        }
        return SkillChannelResolve.empty();
    }

    /** AI 大脑 @技能（非 createSkill）：channelId → atSkill.channel_id → curHuman 默认 */
    public SkillChannelResolve resolveAiBrain(JSONObject msgInput, DigitalHuman curHuman, FunctionDetail atSkill) {
        BotChannel clientChannel = resolveClientBoundChannel(msgInput, curHuman);
        if (clientChannel != null) {
            return SkillChannelResolve.of(clientChannel, ChannelRouteReason.MSG_CHANNEL_ID);
        }
        if (atSkill != null) {
            BotChannel skillChannel = loadChannel(atSkill.getChannelId());
            if (skillChannel != null) {
                return SkillChannelResolve.of(skillChannel, ChannelRouteReason.SKILL_AT_SKILL_ID);
            }
        }
        return resolveHumanDefault(curHuman);
    }

    /** functionCode：skill.channel_id → channelId → curHuman 默认 */
    public SkillChannelResolve resolveFunctionCode(JSONObject msgInput, DigitalHuman curHuman, FunctionDetail skill) {
        if (skill != null) {
            BotChannel skillChannel = loadChannel(skill.getChannelId());
            if (skillChannel != null) {
                return SkillChannelResolve.of(skillChannel, ChannelRouteReason.SKILL_FUNCTION_CODE);
            }
        }
        BotChannel clientChannel = resolveClientBoundChannel(msgInput, curHuman);
        if (clientChannel != null) {
            return SkillChannelResolve.of(clientChannel, ChannelRouteReason.MSG_CHANNEL_ID);
        }
        return resolveHumanDefault(curHuman);
    }

    public SkillChannelResolve resolveHumanDefault(DigitalHuman curHuman) {
        BotChannel channel = loadHumanDefaultChannel(curHuman);
        if (channel != null) {
            return SkillChannelResolve.of(channel, ChannelRouteReason.HUMAN_DEFAULT);
        }
        return SkillChannelResolve.empty();
    }

    /** 独立 channelId 分支：已绑定用 channelId，否则降级 curHuman 默认 */
    public SkillChannelResolve resolveStandaloneChannelId(JSONObject msgInput, DigitalHuman curHuman) {
        Long channelId = parseMsgChannelId(msgInput);
        if (channelId == null) {
            return SkillChannelResolve.empty();
        }
        if (digitalHumanChannelService.isBound(curHuman.getId(), channelId)) {
            BotChannel channel = loadChannel(channelId);
            if (channel != null) {
                return SkillChannelResolve.of(channel, ChannelRouteReason.MSG_CHANNEL_ID);
            }
        } else {
            log.warn("【通道选路】channelId={} 不在数字人 {} 绑定列表，降级默认通道", channelId, curHuman.getId());
        }
        BotChannel fallback = loadHumanDefaultChannel(curHuman);
        if (fallback != null) {
            return SkillChannelResolve.of(fallback, ChannelRouteReason.MSG_CHANNEL_ID_FALLBACK);
        }
        return SkillChannelResolve.empty();
    }

    private BotChannel resolveClientBoundChannel(JSONObject msgInput, DigitalHuman curHuman) {
        Long channelId = parseMsgChannelId(msgInput);
        if (channelId == null) {
            return null;
        }
        if (!digitalHumanChannelService.isBound(curHuman.getId(), channelId)) {
            log.warn("【通道选路】AI大脑/functionCode channelId={} 不在数字人 {} 绑定列表，跳过显式选路",
                    channelId, curHuman.getId());
            return null;
        }
        return loadChannel(channelId);
    }

    private BotChannel loadHumanDefaultChannel(DigitalHuman curHuman) {
        if (curHuman == null) {
            return null;
        }
        Long defaultBotId = digitalHumanChannelService.resolveDefaultBotId(curHuman.getId(), curHuman.getBotId());
        return loadChannel(defaultBotId);
    }

    private BotChannel loadChannel(Long botId) {
        if (botId == null || botId <= 0) {
            return null;
        }
        return botChannelService.getBotChannelCache(botId);
    }

    private static Long parseMsgChannelId(JSONObject msgInput) {
        if (msgInput == null || !msgInput.containsKey("channelId")) {
            return null;
        }
        String raw = msgInput.getString("channelId");
        if (StringUtils.isEmpty(raw)) {
            return null;
        }
        long channelId = msgInput.getLong("channelId");
        return channelId > 0 ? channelId : null;
    }
}
