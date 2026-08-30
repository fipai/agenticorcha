package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import java.util.Calendar;
import java.util.Date;
import java.util.Set;

/**
 * 耗时统计查询参数归一化：日期区间必填（P95 大表性能对策）。
 */
public final class ReplyTimingStatisticParamSupport {

    private static final int DEFAULT_RANK_LIMIT = 10;
    private static final int MAX_RANK_LIMIT = 100;
    private static final int DEFAULT_RANGE_DAYS = 7;
    private static final Set<String> SLOW_LIST_ORDER_COLUMNS = Set.of(
            "id", "totalMs", "firstWaitMs", "preChannelMs");

    private ReplyTimingStatisticParamSupport() {
    }

    public static ReplyTimingStatisticParam normalize(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam p = param != null ? param : new ReplyTimingStatisticParam();
        if (StringUtils.isNotBlank(p.getHumanCode()) && "0".equals(p.getHumanCode().trim())) {
            p.setHumanCode(null);
        }
        ensureDateRange(p);
        if (p.getRankLimit() == null || p.getRankLimit() <= 0) {
            p.setRankLimit(DEFAULT_RANK_LIMIT);
        } else if (p.getRankLimit() > MAX_RANK_LIMIT) {
            p.setRankLimit(MAX_RANK_LIMIT);
        }
        normalizeSlowListOrder(p);
        return p;
    }

    private static void normalizeSlowListOrder(ReplyTimingStatisticParam p) {
        if (StringUtils.isBlank(p.getOrderByColumn()) || !SLOW_LIST_ORDER_COLUMNS.contains(p.getOrderByColumn())) {
            p.setOrderByColumn("id");
        }
        if (p.getSortDesc() == null) {
            p.setSortDesc(true);
        }
    }

    private static void ensureDateRange(ReplyTimingStatisticParam p) {
        Date end = p.getEndDay();
        Date start = p.getStartDay();
        if (end == null && start == null) {
            end = truncateDay(new Date());
            start = addDays(end, -DEFAULT_RANGE_DAYS);
        } else if (end == null) {
            end = addDays(start, DEFAULT_RANGE_DAYS);
        } else if (start == null) {
            start = addDays(end, -DEFAULT_RANGE_DAYS);
        }
        if (start.after(end)) {
            Date tmp = start;
            start = end;
            end = tmp;
        }
        p.setStartDay(truncateDay(start));
        p.setEndDay(truncateDay(end));
    }

    private static Date truncateDay(Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    private static Date addDays(Date date, int days) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.add(Calendar.DAY_OF_MONTH, days);
        return cal.getTime();
    }
}
