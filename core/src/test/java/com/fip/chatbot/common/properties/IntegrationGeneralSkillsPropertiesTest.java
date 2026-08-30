package com.nxin.chatbot.common.properties;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class IntegrationGeneralSkillsPropertiesTest {

    @Test
    void matchesAnyConfiguredApiKey() {
        IntegrationGeneralSkillsProperties properties = new IntegrationGeneralSkillsProperties();
        ReflectionTestUtils.setField(properties, "configJson",
            "{\"apiKeys\":[\"key-a\",\" key-b \",\"\"]}");

        Assertions.assertTrue(properties.matchesApiKey("key-a"));
        Assertions.assertTrue(properties.matchesApiKey("key-b"));
        Assertions.assertFalse(properties.matchesApiKey("key-c"));
        Assertions.assertFalse(properties.matchesApiKey(""));
    }

    @Test
    void emptyConfigRejectsApiKey() {
        IntegrationGeneralSkillsProperties properties = new IntegrationGeneralSkillsProperties();
        ReflectionTestUtils.setField(properties, "configJson", "");

        Assertions.assertFalse(properties.matchesApiKey("any"));
    }
}
