package com.nxin.chatbot.schedule.support;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class ScheduleExecutorUserNamesResolverTest {

    @Test
    void resolve_shouldAlignWithResolvedIds() {
        List<Long> resolved = ScheduleExecutorUserIdsResolver.resolve(List.of(200L, 300L, 200L), 100L);
        List<String> names = ScheduleExecutorUserNamesResolver.resolve(
                List.of("李四", "王五"),
                "张三",
                List.of(200L, 300L),
                100L,
                resolved);
        Assertions.assertEquals(List.of("张三", "李四", "王五"), names);
    }

    @Test
    void resolve_primaryNameWinsWhenDuplicateInList() {
        List<Long> resolved = List.of(100L, 200L);
        List<String> names = ScheduleExecutorUserNamesResolver.resolve(
                List.of("列表张三", "李四"),
                "主张三",
                List.of(100L, 200L),
                100L,
                resolved);
        Assertions.assertEquals(List.of("主张三", "李四"), names);
    }

    @Test
    void resolve_missingNamesFilledWithEmpty() {
        List<String> names = ScheduleExecutorUserNamesResolver.resolve(
                null,
                null,
                List.of(100L),
                100L,
                List.of(100L));
        Assertions.assertEquals(List.of(""), names);
    }
}
