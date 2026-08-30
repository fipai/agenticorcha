package com.nxin.chatbot.llm.openclaw.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.openclaw.service.OpenClawSkillDeployService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenClaw 技能下发挂点辅助（从 WebhookVo 解析参数并触发 sync）。
 */
public final class OpenClawSkillDeployTriggerSupport {

    private static final Logger logger = LoggerFactory.getLogger(OpenClawSkillDeployTriggerSupport.class);

    private OpenClawSkillDeployTriggerSupport() {
    }

    /**
     * pot 已就绪后每条发问：异步触发 CHAT_MESSAGE（立即 sync，忙时抢锁失败则丢弃）。
     *
     * @param deployService 下发服务
     * @param systemId      系统 id
     * @param webhookVo     当前发问上下文
     */
    public static void triggerChatMessage(OpenClawSkillDeployService deployService, Integer systemId,
        WebhookVo webhookVo) {
        triggerChatMessage(deployService, systemId, webhookVo, null);
    }

    public static void triggerChatMessage(OpenClawSkillDeployService deployService, Integer systemId,
        WebhookVo webhookVo, Long humanId) {
        if (deployService == null || webhookVo == null) {
            logger.info("[openclaw-skill-deploy] phase=trigger_skip reason=invalid_params trigger=CHAT_MESSAGE");
            return;
        }
        if (StringUtils.isBlank(webhookVo.getBoId()) || StringUtils.isBlank(webhookVo.getGroupId())) {
            logger.warn("[openclaw-skill-deploy] phase=trigger_skip reason=missing_user_or_group trigger=CHAT_MESSAGE"
                + " questionId={} boId={} groupId={}",
                webhookVo.getQuestionId(), webhookVo.getBoId(), webhookVo.getGroupId());
            return;
        }
        Boolean isFarm = resolveIsFarm(webhookVo);
        Long enterpriseId = resolveEnterpriseId(webhookVo);
        logger.info("[openclaw-skill-deploy] phase=trigger trigger=CHAT_MESSAGE systemId={} userId={} groupId={}"
            + " enterpriseId={} conversationId={} isFarm={} questionId={} humanId={}",
            systemId, webhookVo.getBoId(), webhookVo.getGroupId(), enterpriseId, webhookVo.getConversationId(), isFarm,
            webhookVo.getQuestionId(), humanId);
        deployService.syncForUserAsync(
            systemId,
            Long.parseLong(webhookVo.getBoId()),
            Long.parseLong(webhookVo.getGroupId()),
            enterpriseId,
            isFarm,
            webhookVo.getConversationId(),
            OpenClawSkillDeployService.SyncTrigger.CHAT_MESSAGE,
            humanId);
    }

    /**
     * pod 回调首次就绪：触发 POT_FIRST_READY（旁路会话间隔与用户 cooldown）。
     *
     * @param deployService 下发服务
     * @param systemId      系统 id
     * @param webhookVo     pending 中保存的发问上下文
     */
    public static void triggerPotFirstReady(OpenClawSkillDeployService deployService, Integer systemId,
        WebhookVo webhookVo) {
        triggerPotFirstReady(deployService, systemId, webhookVo, null);
    }

    public static void triggerPotFirstReady(OpenClawSkillDeployService deployService, Integer systemId,
        WebhookVo webhookVo, Long humanId) {
        if (deployService == null || webhookVo == null) {
            logger.info("[openclaw-skill-deploy] phase=trigger_skip reason=invalid_params trigger=POT_FIRST_READY");
            return;
        }
        if (StringUtils.isBlank(webhookVo.getBoId()) || StringUtils.isBlank(webhookVo.getGroupId())) {
            logger.warn("[openclaw-skill-deploy] phase=trigger_skip reason=missing_user_or_group trigger=POT_FIRST_READY"
                + " questionId={} boId={} groupId={}",
                webhookVo.getQuestionId(), webhookVo.getBoId(), webhookVo.getGroupId());
            return;
        }
        Boolean isFarm = resolveIsFarm(webhookVo);
        Long enterpriseId = resolveEnterpriseId(webhookVo);
        logger.info("[openclaw-skill-deploy] phase=trigger trigger=POT_FIRST_READY systemId={} userId={} groupId={}"
            + " enterpriseId={} conversationId={} isFarm={} questionId={} humanId={}",
            systemId, webhookVo.getBoId(), webhookVo.getGroupId(), enterpriseId, webhookVo.getConversationId(), isFarm,
            webhookVo.getQuestionId(), humanId);
        deployService.syncForUserAsync(
            systemId,
            Long.parseLong(webhookVo.getBoId()),
            Long.parseLong(webhookVo.getGroupId()),
            enterpriseId,
            isFarm,
            webhookVo.getConversationId(),
            OpenClawSkillDeployService.SyncTrigger.POT_FIRST_READY,
            humanId);
    }

    /**
     * 与 Zxh2 通道一致：从 {@code webhookVo.msgInput} 读取 {@code isFarm}。
     *
     * @param webhookVo 发问上下文
     * @return 场级标识；未传或非 JSON 时返回 null
     */
    public static Boolean resolveIsFarm(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getMsgInput())) {
            return null;
        }
        try {
            JSONObject json = JSONObject.parseObject(webhookVo.getMsgInput());
            if (json != null && json.containsKey("isFarm")) {
                return json.getBoolean("isFarm");
            }
        } catch (RuntimeException ignored) {
            // msgInput 非 JSON 时忽略
        }
        return null;
    }

    private static Long resolveEnterpriseId(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getEnterpriseId())) {
            return null;
        }
        try {
            return Long.parseLong(webhookVo.getEnterpriseId().trim());
        } catch (NumberFormatException ex) {
            logger.warn("[openclaw-skill-deploy] invalid enterpriseId={}", webhookVo.getEnterpriseId());
            return null;
        }
    }
}
