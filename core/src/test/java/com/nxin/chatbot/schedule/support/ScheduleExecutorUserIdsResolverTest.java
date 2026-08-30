package com.nxin.chatbot.schedule.support;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class ScheduleExecutorUserIdsResolverTest {

    @Test
    void resolve_shouldMergeAndDedupeWhenBothPresent() {
        List<Long> merged = ScheduleExecutorUserIdsResolver.resolve(List.of(200L, 300L, 200L), 100L);
        Assertions.assertEquals(List.of(100L, 200L, 300L), merged);
    }

    @Test
    void resolve_executorUserIdFirstWhenDuplicateInList() {
        List<Long> merged = ScheduleExecutorUserIdsResolver.resolve(List.of(100L, 200L), 100L);
        Assertions.assertEquals(List.of(100L, 200L), merged);
    }

    @Test
    void resolve_onlyExecutorUserIds() {
        Assertions.assertEquals(List.of(200L, 300L), ScheduleExecutorUserIdsResolver.resolve(List.of(200L, 300L), null));
    }

    @Test
    void resolve_singleFieldFallback() {
        Assertions.assertEquals(List.of(100L), ScheduleExecutorUserIdsResolver.resolve(null, 100L));
    }
}
