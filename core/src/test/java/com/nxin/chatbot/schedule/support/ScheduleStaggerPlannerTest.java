package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Date;

class ScheduleStaggerPlannerTest {

    @Test
    void applyStagger_shouldSpreadAcrossBatchSpan() {
        Date base = new Date(1_700_000_000_000L);
        // 5 人、总跨度 30s → 步进 7.5s；index=4 落在批次末尾 +30s
        Date last = ScheduleStaggerPlanner.applyStagger(base, 4, 5, 30);
        Assertions.assertEquals(base.getTime() + 30_000L, last.getTime());

        Date second = ScheduleStaggerPlanner.applyStagger(base, 1, 5, 30);
        Assertions.assertEquals(base.getTime() + 7_500L, second.getTime());
    }

    @Test
    void applyStagger_zeroSpan_returnsBase() {
        Date base = new Date();
        Assertions.assertEquals(base, ScheduleStaggerPlanner.applyStagger(base, 3, 5, 0));
    }

    @Test
    void resolveIntervalMs_twoExecutors_usesFullSpan() {
        Assertions.assertEquals(30_000L, ScheduleStaggerPlanner.resolveIntervalMs(30, 2));
    }

    @Test
    void validateSpan_shouldRejectBatchSpanTooWide() {
        Assertions.assertThrows(NonRetryableScheduleException.class,
                () -> ScheduleStaggerPlanner.validateSpan(5, 700, 600, 120));
    }

    @Test
    void validateSpan_twoExecutors_intervalEqualsSpan() {
        Assertions.assertThrows(NonRetryableScheduleException.class,
                () -> ScheduleStaggerPlanner.validateSpan(2, 150, 600, 120));
    }
}
