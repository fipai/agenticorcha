package com.nxin.chatbot.llm.support;

import com.ctrip.framework.apollo.Config;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageChatModelFallbackSupportTest {

    @Mock
    private Config apolloConfig;

    @InjectMocks
    private ManageChatModelFallbackSupport support;

    @Test
    void applyIfNeeded_shouldOverrideWhenFromAdmin() {
        try (var apollo = mockStatic(ConfigService.class)) {
            apollo.when(ConfigService::getAppConfig).thenReturn(apolloConfig);
            when(apolloConfig.getProperty(ManageChatModelFallbackSupport.KEY_MODEL_TYPE, null)).thenReturn("1");
            when(apolloConfig.getProperty(ManageChatModelFallbackSupport.KEY_MODEL_NAME, null))
                    .thenReturn("deepseek-v4-flash");

            WebhookVo webhookVo = new WebhookVo();
            webhookVo.setQuestionId("q1");
            webhookVo.setMsgInput("{\"fromAdmin\":true,\"sourceKey\":\"ai_brain\"}");
            DigitalHuman human = new DigitalHuman();
            human.setModelType(2);
            human.setModelName("deepseek-v4-flash-aicore");
            BotChannel botChannel = new BotChannel();
            botChannel.setModelName("deepseek-v4-flash-aicore");

            support.applyIfNeeded(webhookVo, human, botChannel);

            Assertions.assertEquals(1, human.getModelType());
            Assertions.assertEquals("deepseek-v4-flash", human.getModelName());
            Assertions.assertEquals("deepseek-v4-flash", botChannel.getModelName());
        }
    }

    @Test
    void applyIfNeeded_shouldSkipWithoutFromAdmin() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"sourceKey\":\"ai_brain\"}");
        DigitalHuman human = new DigitalHuman();
        human.setModelType(2);
        human.setModelName("deepseek-v4-flash-aicore");

        support.applyIfNeeded(webhookVo, human, new BotChannel());

        Assertions.assertEquals(2, human.getModelType());
        Assertions.assertEquals("deepseek-v4-flash-aicore", human.getModelName());
    }
}
