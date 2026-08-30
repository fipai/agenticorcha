package com.nxin.chatbot.schedule.support;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ScheduleTaskFailureMessagesTest {

    @Test
    void toUserHint_tokenFail_shouldReturnReadableMessage() {
        String hint = ScheduleTaskFailureMessages.toUserHint("TOKEN_FAIL", "dataset-token api-key 未配置");
        Assertions.assertTrue(hint.contains("数据权限票据"));
    }

    @Test
    void toUserHint_stsResponse_shouldReturnReadableMessage() {
        String hint = ScheduleTaskFailureMessages.toUserHint("RE", "STS 响应为空");
        Assertions.assertTrue(hint.contains("数据权限票据"));
    }
}
