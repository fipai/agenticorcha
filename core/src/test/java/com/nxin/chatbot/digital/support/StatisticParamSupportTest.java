package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.digital.domain.param.StatisticParam;
import org.junit.jupiter.api.Test;

import java.util.Calendar;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatisticParamSupportTest {

    @Test
    void normalize_clearsPlaceholderHumanCode() {
        StatisticParam param = new StatisticParam();
        param.setHumanCode("0");
        StatisticParamSupport.normalize(param);
        assertNull(param.getHumanCode());
    }

    @Test
    void hasFilter_detectsDateAndUser() {
        StatisticParam param = new StatisticParam();
        assertFalse(StatisticParamSupport.hasFilter(param));
        param.setUserId(1L);
        assertTrue(StatisticParamSupport.hasFilter(param));
    }

    @Test
    void normalize_trimsOrgIds() {
        StatisticParam param = new StatisticParam();
        param.setEnterpriseId(" 10001 ");
        param.setGroupId("  ");
        StatisticParamSupport.normalize(param);
        org.junit.jupiter.api.Assertions.assertEquals("10001", param.getEnterpriseId());
        assertNull(param.getGroupId());
    }

    @Test
    void normalize_treatsZeroOrgIdAsUnset() {
        StatisticParam param = new StatisticParam();
        param.setEnterpriseId("0");
        param.setGroupId("0");
        StatisticParamSupport.normalize(param);
        assertNull(param.getEnterpriseId());
        assertNull(param.getGroupId());
    }

    @Test
    void hasFilter_detectsEnterpriseAndGroup() {
        StatisticParam param = new StatisticParam();
        param.setEnterpriseId("10001");
        assertTrue(StatisticParamSupport.hasFilter(param));
        param.setEnterpriseId(null);
        param.setGroupId("99");
        assertTrue(StatisticParamSupport.hasFilter(param));
    }

    @Test
    void normalize_expandsEndDayToEndOfDay() {
        StatisticParam param = new StatisticParam();
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.AUGUST, 13, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        param.setEndDay(cal.getTime());
        StatisticParamSupport.normalize(param);
        Date end = param.getEndDay();
        Calendar actual = Calendar.getInstance();
        actual.setTime(end);
        assertEquals(23, actual.get(Calendar.HOUR_OF_DAY));
        assertEquals(59, actual.get(Calendar.MINUTE));
        assertEquals(59, actual.get(Calendar.SECOND));
    }
}
