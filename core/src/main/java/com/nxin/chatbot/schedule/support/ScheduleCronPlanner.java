package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import org.springframework.scheduling.support.CronExpression;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;

/**
 * 计算下一次触发时间（上海时区）
 */
public final class ScheduleCronPlanner {

    private static final ZoneId Z = ZoneId.of("Asia/Shanghai");

    private ScheduleCronPlanner() {
    }

    public static Date firstTrigger(ScheduleTaskDef def) {
        if (StringUtils.isNotBlank(def.getCronExpr())) {
            CronExpression ce = CronExpression.parse(def.getCronExpr());
            ZonedDateTime next = ce.next(ZonedDateTime.now(Z));
            if (next == null) {
                return null;
            }
            return Date.from(next.toInstant());
        }
        return def.getOnceTriggerTime();
    }

    public static Date nextAfterCron(ScheduleTaskDef def, Date afterTime) {
        if (StringUtils.isBlank(def.getCronExpr())) {
            return null;
        }
        CronExpression ce = CronExpression.parse(def.getCronExpr());
        ZonedDateTime base = afterTime == null
                ? ZonedDateTime.now(Z)
                : afterTime.toInstant().atZone(Z).plusNanos(1_000_000);
        ZonedDateTime next = ce.next(base);
        if (next == null) {
            return null;
        }
        return Date.from(next.toInstant());
    }
}
