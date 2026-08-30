package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 技能选路成功后的运行时 enrichment：角色定义覆盖、轮次缓存、prompt 拼接、技能元信息。
 */
@Component
@RequiredArgsConstructor
public class SkillRouteEnrichmentSupport {

    private final RedisCache redisCache;
    private final FunctionSkillService functionSkillService;

    public void applyRoleDefinition(DigitalHuman curHuman, FunctionDetail skill) {
        if (curHuman == null || skill == null) {
            return;
        }
        String roleDefinition = skill.getRoleDefinition();
        if (StringUtils.isNotBlank(roleDefinition) && StringUtils.isNotBlank(roleDefinition.trim())) {
            curHuman.setDefinition(roleDefinition);
        }
    }

    public void applySkillRuntime(WebhookVo webhookVo, BotChannel botChannel, FunctionDetail skill, String datasetToken) {
        if (skill == null || botChannel == null || webhookVo == null) {
            return;
        }
        redisCache.setCacheObject(
                RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()), skill, 1, TimeUnit.HOURS);
        if (shouldAppendFunctionPromptToUserQuestion(botChannel)) {
            appendFunctionPrompt(webhookVo, skill);
        }
        botChannel.setFunctionSkillMetaInfo(
                functionSkillService.getFunctionSkillMetaInfo(skill.getId(), datasetToken));
    }

    private static boolean shouldAppendFunctionPromptToUserQuestion(BotChannel botChannel) {
        if (botChannel == null || botChannel.getRoleType() == null) {
            return true;
        }
        String roleType = botChannel.getRoleType().toString();
        return !RoleType.ZXH2.getId().equals(roleType)
                && !RoleType.OPENCLAW.getId().equals(roleType)
                && !RoleType.CLAWAGENT.getId().equals(roleType)
                && !RoleType.FAST_CHANNEL.getId().equals(roleType);
    }

    private static void appendFunctionPrompt(WebhookVo webhookVo, FunctionDetail functionDetail) {
        String prompt = functionDetail.getPrompt();
        if (StringUtils.isBlank(prompt) || webhookVo.getMessages() == null) {
            return;
        }
        String title = webhookVo.getMessages().getTitle();
        if (StringUtils.isBlank(title)) {
            return;
        }
        webhookVo.getMessages().setTitle(title.trim() + "（" + prompt.trim() + "）");
    }
}
