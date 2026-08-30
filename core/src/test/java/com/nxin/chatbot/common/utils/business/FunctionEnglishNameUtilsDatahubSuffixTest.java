package com.nxin.chatbot.common.utils.business;

import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FunctionEnglishNameUtilsDatahubSuffixTest {

    @Test
    void applyDatahubSuffix_appendsWhenMissing() {
        assertEquals("pig_cost-datahub", FunctionEnglishNameUtils.applyDatahubEnglishNameSuffix("pig_cost"));
        assertEquals("mySkill-datahub", FunctionEnglishNameUtils.applyDatahubEnglishNameSuffix("mySkill"));
    }

    @Test
    void applyDatahubSuffix_idempotent() {
        assertEquals("pig_cost-datahub", FunctionEnglishNameUtils.applyDatahubEnglishNameSuffix("pig_cost-datahub"));
        assertEquals("pig_cost-DATAHUB", FunctionEnglishNameUtils.applyDatahubEnglishNameSuffix("pig_cost-DATAHUB"));
    }

    @Test
    void applyEnglishNameSuffixForFetchMode_onlyDatahub() {
        assertEquals("pig_cost", FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
            "pig_cost", DatasetFetchModeEnum.LEGACY.getCode()));
        assertEquals("pig_cost-datahub", FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode(
            "pig_cost", DatasetFetchModeEnum.DATAHUB.getCode()));
        assertEquals("pig_cost", FunctionEnglishNameUtils.applyEnglishNameSuffixForFetchMode("pig_cost", null));
    }

    @Test
    void hasDatahubEnglishNameSuffix() {
        assertTrue(FunctionEnglishNameUtils.hasDatahubEnglishNameSuffix("abc-datahub"));
        assertTrue(FunctionEnglishNameUtils.hasDatahubEnglishNameSuffix("abc-DATAHUB"));
        assertFalse(FunctionEnglishNameUtils.hasDatahubEnglishNameSuffix("abc_data"));
    }
}
