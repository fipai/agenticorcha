package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EnterpriseChannelDesensitizeCopyTest {

    @Test
    void forEnterpriseView_doesNotMutateSource() {
        BotChannel source = new BotChannel();
        source.setBotId(1L);
        source.setAppKey("super-secret-app-key-value");
        source.setAuthValue("Bearer real-token-value-here");

        BotChannel view = EnterpriseChannelDesensitizeSupport.forEnterpriseView(source);

        Assertions.assertEquals("super-secret-app-key-value", source.getAppKey());
        Assertions.assertEquals("Bearer real-token-value-here", source.getAuthValue());
        Assertions.assertNotEquals(source.getAppKey(), view.getAppKey());
        Assertions.assertTrue(view.getAppKey().contains("*"));
        Assertions.assertTrue(view.getAuthValue().contains("*"));
    }
}
