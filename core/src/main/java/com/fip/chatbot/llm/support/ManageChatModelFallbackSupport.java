package com.nxin.chatbot.llm.support;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * {@code msgInput.fromAdmin=true} 时，使用 Apollo 配置的 {@code model_type}、{@code model_name} 覆盖通道绑定模型。
 * <p>每次请求从 {@link ConfigService} 读取，Apollo 变更后无需重启。</p>
 */
@Slf4j
@Component
public class ManageChatModelFallbackSupport {

    static final String KEY_MODEL_TYPE = "chatbot.manage-chat.model-type";
    static final String KEY_MODEL_NAME = "chatbot.manage-chat.model-name";

    public void applyIfNeeded(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        if (digitalHuman == null || !isFromAdmin(webhookVo)) {
            return;
        }
        Integer modelType = resolveModelType();
        String modelName = resolveModelName();
        if (modelType == null && modelName == null) {
            log.warn("[manage-chat] fromAdmin=true 但未配置 {} / {}，保持原模型", KEY_MODEL_TYPE, KEY_MODEL_NAME);
            return;
        }
        log.info("[manage-chat] fromAdmin 覆盖模型 questionId={} modelType {} -> {}，modelName {} -> {}",
                webhookVo.getQuestionId(), digitalHuman.getModelType(), modelType,
                digitalHuman.getModelName(), modelName);
        if (modelType != null) {
            digitalHuman.setModelType(modelType);
        }
        if (modelName != null) {
            digitalHuman.setModelName(modelName);
            if (botChannel != null) {
                botChannel.setModelName(modelName);
            }
        }
    }

    Integer resolveModelType() {
        String raw = ConfigService.getAppConfig().getProperty(KEY_MODEL_TYPE, null);
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("[manage-chat] Apollo {} 非法: {}", KEY_MODEL_TYPE, raw);
            return null;
        }
    }

    String resolveModelName() {
        return StringUtils.trimToNull(ConfigService.getAppConfig().getProperty(KEY_MODEL_NAME, null));
    }

    private static boolean isFromAdmin(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getMsgInput())) {
            return false;
        }
        try {
            JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            return Boolean.TRUE.equals(msgInput.getBoolean("fromAdmin"));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
