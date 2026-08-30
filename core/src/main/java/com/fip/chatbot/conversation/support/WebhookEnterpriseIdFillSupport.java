package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.apache.commons.lang3.StringUtils;

/**
 * 对话 Webhook 缺 {@code enterpriseId} 时，用数字人归属回填（签发 toolToken 之前）。
 */
public final class WebhookEnterpriseIdFillSupport {

    private WebhookEnterpriseIdFillSupport() {
    }

    public static void fillFromDigitalHuman(WebhookVo webhookVo, DigitalHuman human) {
        if (webhookVo == null || human == null) {
            return;
        }
        if (StringUtils.isNotBlank(webhookVo.getEnterpriseId())) {
            return;
        }
        Long enterpriseId = human.getEnterpriseId();
        if (enterpriseId == null || enterpriseId <= 0) {
            return;
        }
        webhookVo.setEnterpriseId(String.valueOf(enterpriseId));
    }
}
