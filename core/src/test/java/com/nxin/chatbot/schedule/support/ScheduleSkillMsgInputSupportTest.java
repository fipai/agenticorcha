package com.nxin.chatbot.schedule.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ScheduleSkillMsgInputSupportTest {

    @Test
    void legacyVersion_shouldUseFunctionCode() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setCode("legacy_skill");
        detail.setVersionType(FunctionVersionTypeEnum.LEGACY.getCode());

        JSONObject msg = new JSONObject();
        msg.put("query", "test");
        ScheduleSkillMsgInputSupport.applySkillToMsgInput(msg, detail);

        Assertions.assertEquals("legacy_skill", msg.getString("functionCode"));
        Assertions.assertFalse(msg.containsKey("atSkillId"));
        Assertions.assertFalse(msg.containsKey("sourceKey"));
    }

    @Test
    void standardVersion_shouldUseAtSkillIdAndSourceKey() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setCode("std_skill");
        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());

        JSONObject msg = new JSONObject();
        msg.put("query", "test");
        msg.put("functionCode", "stale");
        ScheduleSkillMsgInputSupport.applySkillToMsgInput(msg, detail);

        Assertions.assertEquals("ai_brain", msg.getString("sourceKey"));
        Assertions.assertEquals("115", msg.getString("atSkillId"));
        Assertions.assertFalse(msg.containsKey("functionCode"));
    }

    @Test
    void nullVersionType_shouldDefaultToLegacy() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(10L);
        detail.setCode("default_legacy");
        detail.setVersionType(null);

        JSONObject msg = new JSONObject();
        ScheduleSkillMsgInputSupport.applySkillToMsgInput(msg, detail);

        Assertions.assertEquals("default_legacy", msg.getString("functionCode"));
    }
}
