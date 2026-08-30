package com.nxin.chatbot.schedule.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;

/**
 * 定时任务执行时，按技能 {@code version_type} 写入 {@code msgInput} 路由字段：
 * <ul>
 *   <li>兼容版（1）：{@code functionCode}</li>
 *   <li>标准版（2）：{@code sourceKey=ai_brain} + {@code atSkillId=function_detail.id}</li>
 * </ul>
 */
public final class ScheduleSkillMsgInputSupport {

    private ScheduleSkillMsgInputSupport() {
    }

    public static void applySkillToMsgInput(JSONObject msg, FunctionDetail detail) {
        if (msg == null || detail == null) {
            return;
        }
        if (FunctionVersionTypeEnum.isStandard(detail.getVersionType())) {
            msg.put("sourceKey", FunctionCategoryEnum.AI_BRAIN.getCode());
            msg.put("atSkillId", String.valueOf(detail.getId()));
            msg.remove("functionCode");
            return;
        }
        String code = detail.getCode();
        if (code != null && !code.isBlank()) {
            msg.put("functionCode", code.trim());
        }
        msg.remove("atSkillId");
    }
}
