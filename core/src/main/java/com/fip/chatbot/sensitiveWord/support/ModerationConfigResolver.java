package com.nxin.chatbot.sensitiveWord.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;

/**
 * 解析 Apollo {@code moderation.config} JSON，按用户/数字人命中情况合成审核开关。
 * <p>
 * <b>severe 档位</b>：{@code severe.user.list} 或 {@code severe.agent.code} 命中，或 boId 与 agentCode 均无法解析时；
 * 问题/回复远程文本与问题图片远程<strong>强制开启</strong>，本地规则由 {@code severe.localAIRule.open} 控制。
 * <b>default 档位</b>：未命中名单且能解析上下文时，各 {@code default.*.open} 独立生效；
 * 若数字人 code 在 {@code answer.text.moderation.agent.code} 中，回复远程文本审核强制开启。
 * </p>
 */
public final class ModerationConfigResolver {

    private static final Logger log = LoggerFactory.getLogger(ModerationConfigResolver.class);

    private ModerationConfigResolver() {
    }

    /**
     * 合成审核开关。boId 与 agentCode 均为空时按 severe 档位（保守策略）。
     */
    public static ModerationRuntimeFlags resolveFlags(String boId, String agentCode, JSONObject configRoot) {
        if (configRoot == null) {
            log.warn("Moderation config is missing, return allOff flags, boId={}, agentCode={}", boId, agentCode);
            return ModerationRuntimeFlags.allOff();
        }
        String normalizedBoId = normalizeId(boId);
        String normalizedAgentCode = normalizeId(agentCode);
        // 1. 无法识别用户/数字人 → 保守走 severe
        boolean contextMissing = normalizedBoId == null && normalizedAgentCode == null;
        // 2. severe.user 或 severe.agent 任一命中 → 同一套最严格档位
        boolean severe = contextMissing || isSevereSubject(normalizedBoId, normalizedAgentCode, configRoot);
        ModerationRuntimeFlags flags = severe
            ? buildSevereFlags(configRoot)
            : buildDefaultFlags(configRoot, normalizedAgentCode);
        String profile = severe ? "severe" : "default";
        String severeReason = severe ? (contextMissing ? "contextMissing" : "severeListHit") : null;
        log.info(
                "moderation resolveFlags boId={} agentCode={} profile={} severeReason={} "
                        + "severeProfile={} localRule={} qTextRemote={} qImageRemote={} aTextRemote={} imageStrategyId={}",
                boId, agentCode, profile, severeReason,
                flags.severeProfile(), flags.localRuleEnabled(), flags.questionTextRemoteEnabled(),
                flags.questionImageRemoteEnabled(), flags.answerTextRemoteEnabled(), flags.imageCensorStrategyId());
        return flags;
    }

    /**
     * 是否命中 severe 名单（user 与 agent 为 OR 关系，命中任一侧均走最严格档位）。
     */
    public static boolean isSevereSubject(String boId, String agentCode, JSONObject configRoot) {
        if (configRoot == null) {
            return false;
        }
        return isUserInSevereList(boId, configRoot) || isAgentInSevereList(agentCode, configRoot);
    }

    /** boId 是否在 severe.user.list。 */
    public static boolean isUserInSevereList(String boId, JSONObject configRoot) {
        if (configRoot == null) {
            return false;
        }
        String normalizedBoId = normalizeId(boId);
        return normalizedBoId != null && parseStringSet(configRoot.getJSONArray(
            ConstantsSystem.MODERATION_CFG_SEVERE_USER_LIST)).contains(normalizedBoId);
    }

    /** 数字人 code 是否在 severe.agent.code。 */
    public static boolean isAgentInSevereList(String agentCode, JSONObject configRoot) {
        if (configRoot == null) {
            return false;
        }
        String normalizedAgentCode = normalizeId(agentCode);
        return normalizedAgentCode != null && parseStringSet(configRoot.getJSONArray(
            ConstantsSystem.MODERATION_CFG_SEVERE_AGENT_CODE)).contains(normalizedAgentCode);
    }

    /** 数字人 code：优先 {@link DigitalHuman#getCode()}，否则 {@link #resolveAgentCode(String, WebhookVo)}。 */
    public static String resolveDigitalHumanCode(DigitalHuman digitalHuman, WebhookVo webhookVo) {
        if (digitalHuman != null && StringUtils.isNotBlank(digitalHuman.getCode())) {
            return digitalHuman.getCode().trim();
        }
        return resolveAgentCode(null, webhookVo);
    }

    /** 数字人 code：入参 humanCode &gt; webhookVo.code &gt; webhookVo.humanCode。 */
    public static String resolveAgentCode(String humanCode, WebhookVo webhookVo) {
        if (StringUtils.isNotBlank(humanCode)) {
            return humanCode.trim();
        }
        if (webhookVo == null) {
            return null;
        }
        if (StringUtils.isNotBlank(webhookVo.getCode())) {
            return webhookVo.getCode().trim();
        }
        if (StringUtils.isNotBlank(webhookVo.getHumanCode())) {
            return webhookVo.getHumanCode().trim();
        }
        return null;
    }

    /**
     * 从会话取 boId：优先实体字段 {@link ChatMessageConversation#getUserId()}，
     * 再回退 {@code params.userId}（历史列表接口曾用 params 承载）。
     */
    public static String resolveBoIdFromConversation(ChatMessageConversation conversation) {
        if (conversation == null) {
            return null;
        }
        if (conversation.getUserId() != null) {
            return String.valueOf(conversation.getUserId());
        }
        if (conversation.getParams() == null) {
            return null;
        }
        Object userId = conversation.getParams().get("userId");
        if (userId == null) {
            return null;
        }
        return String.valueOf(userId).trim();
    }

    /** severe：远程全开；本地仅看 severe.localAIRule.open。 */
    private static ModerationRuntimeFlags buildSevereFlags(JSONObject configRoot) {
        return new ModerationRuntimeFlags(
            isFlagEnabled(configRoot, ConstantsSystem.MODERATION_CFG_SEVERE_LOCAL_AI_RULE_OPEN),
            true,
            true,
            true,
            configRoot.getInteger(ConstantsSystem.MODERATION_CFG_IMAGE_CENSOR_STRATEGY_ID),
            true
        );
    }

    /**
     * 是否命中回复远程审核数字人名单（仅 default 档位生效，与 default.answer.text.moderation.open 叠加）。
     */
    public static boolean isAnswerTextModerationAgent(String agentCode, JSONObject configRoot) {
        if (configRoot == null) {
            return false;
        }
        String normalizedAgentCode = normalizeId(agentCode);
        return normalizedAgentCode != null && parseStringSet(configRoot.getJSONArray(
            ConstantsSystem.MODERATION_CFG_ANSWER_TEXT_MODERATION_AGENT_CODE)).contains(normalizedAgentCode);
    }

    /** default：各 default.*.open 独立控制；名单内数字人强制开启回复远程审核。 */
    private static ModerationRuntimeFlags buildDefaultFlags(JSONObject configRoot, String agentCode) {
        boolean answerTextRemote = isFlagEnabled(configRoot, ConstantsSystem.MODERATION_CFG_DEFAULT_ANSWER_TEXT_OPEN)
            || isAnswerTextModerationAgent(agentCode, configRoot);
        return new ModerationRuntimeFlags(
            isFlagEnabled(configRoot, ConstantsSystem.MODERATION_CFG_DEFAULT_LOCAL_AI_RULE_OPEN),
            isFlagEnabled(configRoot, ConstantsSystem.MODERATION_CFG_DEFAULT_QUESTION_TEXT_OPEN),
            isFlagEnabled(configRoot, ConstantsSystem.MODERATION_CFG_DEFAULT_QUESTION_IMAGE_OPEN),
            answerTextRemote,
            configRoot.getInteger(ConstantsSystem.MODERATION_CFG_IMAGE_CENSOR_STRATEGY_ID),
            false
        );
    }

    /** 配置开关：仅 {@code "1"} 视为开启。 */
    static boolean isFlagEnabled(JSONObject configRoot, String propertyKey) {
        return "1".equals(StringUtils.trimToEmpty(configRoot.getString(propertyKey)));
    }

    /** JSONArray 元素统一转 trim 后的字符串 Set（支持配置里写数字或字符串）。 */
    private static Set<String> parseStringSet(JSONArray array) {
        Set<String> set = new HashSet<>();
        if (array == null || array.isEmpty()) {
            return set;
        }
        for (int i = 0; i < array.size(); i++) {
            Object item = array.get(i);
            if (item == null) {
                continue;
            }
            String value = String.valueOf(item).trim();
            if (!value.isEmpty()) {
                set.add(value);
            }
        }
        return set;
    }

    private static String normalizeId(String id) {
        if (StringUtils.isBlank(id)) {
            return null;
        }
        return id.trim();
    }
}
