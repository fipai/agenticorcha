package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WebhookEnterpriseIdFillSupportTest {

    @Test
    void fillsWhenWebhookBlank() {
        WebhookVo vo = new WebhookVo();
        DigitalHuman human = new DigitalHuman();
        human.setEnterpriseId(9001L);
        WebhookEnterpriseIdFillSupport.fillFromDigitalHuman(vo, human);
        Assertions.assertEquals("9001", vo.getEnterpriseId());
    }

    @Test
    void keepsExistingEnterpriseId() {
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("1");
        DigitalHuman human = new DigitalHuman();
        human.setEnterpriseId(9001L);
        WebhookEnterpriseIdFillSupport.fillFromDigitalHuman(vo, human);
        Assertions.assertEquals("1", vo.getEnterpriseId());
    }

    @Test
    void ignoresZeroOrNullHumanEnterpriseId() {
        WebhookVo vo = new WebhookVo();
        DigitalHuman human = new DigitalHuman();
        human.setEnterpriseId(0L);
        WebhookEnterpriseIdFillSupport.fillFromDigitalHuman(vo, human);
        Assertions.assertTrue(vo.getEnterpriseId() == null || vo.getEnterpriseId().isBlank());
    }
}
