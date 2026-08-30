package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.param.StatisticParam;

import java.util.Calendar;
import java.util.Date;

/**
 * 管理端统计查询参数归一化（与图表、汇总卡共用）。
 */
public final class StatisticParamSupport {

    private StatisticParamSupport() {
    }

    /**
     * 前端占位 humanCode=0、空字符串等不参与过滤；组织 ID 去空白；结束日含当天。
     */
    public static StatisticParam normalize(StatisticParam param) {
        if (param == null) {
            return new StatisticParam();
        }
        if (StringUtils.isNotBlank(param.getHumanCode())) {
            String code = param.getHumanCode().trim();
            if ("0".equals(code)) {
                param.setHumanCode(null);
            } else {
                param.setHumanCode(code);
            }
        }
        if (param.getEnterpriseId() != null) {
            String enterpriseId = param.getEnterpriseId().trim();
            param.setEnterpriseId(StringUtils.isBlank(enterpriseId) || "0".equals(enterpriseId) ? null : enterpriseId);
        }
        if (param.getGroupId() != null) {
            String groupId = param.getGroupId().trim();
            param.setGroupId(StringUtils.isBlank(groupId) || "0".equals(groupId) ? null : groupId);
        }
        expandEndDayToEndOfDay(param);
        return param;
    }

    /**
     * JSON {@code yyyy-MM-dd} 反序列化为当天 00:00:00，直接 {@code create_time <= endDay} 会丢掉结束日白天数据。
     */
    static void expandEndDayToEndOfDay(StatisticParam param) {
        Date endDay = param.getEndDay();
        if (endDay == null) {
            return;
        }
        Calendar cal = Calendar.getInstance();
        cal.setTime(endDay);
        if (cal.get(Calendar.HOUR_OF_DAY) != 0
                || cal.get(Calendar.MINUTE) != 0
                || cal.get(Calendar.SECOND) != 0) {
            return;
        }
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        cal.set(Calendar.MILLISECOND, 999);
        param.setEndDay(cal.getTime());
    }

    public static boolean hasFilter(StatisticParam param) {
        if (param == null) {
            return false;
        }
        return param.getStartDay() != null
                || param.getEndDay() != null
                || param.getSystemId() != null
                || StringUtils.isNotBlank(param.getHumanCode())
                || param.getUserId() != null
                || StringUtils.isNotBlank(param.getModelName())
                || StringUtils.isNotBlank(param.getEnterpriseId())
                || StringUtils.isNotBlank(param.getGroupId());
    }
}
