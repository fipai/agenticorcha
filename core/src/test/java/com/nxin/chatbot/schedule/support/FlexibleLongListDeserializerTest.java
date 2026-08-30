package com.nxin.chatbot.schedule.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class FlexibleLongListDeserializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldDeserializeStringArrayToExecutorUserIds() throws Exception {
        ScheduleTaskCreateRequest request = objectMapper.readValue(
                "{\"executorUserIds\":[\"1673225\",\"200\"]}",
                ScheduleTaskCreateRequest.class);
        Assertions.assertEquals(List.of(1673225L, 200L), request.getExecutorUserIds());
    }

    @Test
    void coerceLong_shouldParseStringAndNumber() {
        Assertions.assertEquals(1673225L, ScheduleExecutorUserIdsResolver.coerceLong("1673225"));
        Assertions.assertEquals(200L, ScheduleExecutorUserIdsResolver.coerceLong(200));
        Assertions.assertNull(ScheduleExecutorUserIdsResolver.coerceLong(""));
        Assertions.assertNull(ScheduleExecutorUserIdsResolver.coerceLong("abc"));
    }
}
