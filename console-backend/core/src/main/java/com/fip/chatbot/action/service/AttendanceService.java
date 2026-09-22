package com.fip.chatbot.action.service;

import com.fip.chatbot.action.vo.AttendanceParams;
import com.fip.common.entity.SysResult;

/**
 * 考勤
 *
 * @author slj
 */
public interface AttendanceService {
    /**
     * 1、考勤汇总接口
     *
     * @param attendanceParams 考勤参数
     * @return 考勤数据
     */
    SysResult<?> getAttendanceSummary(AttendanceParams attendanceParams);

    /**
     * 2、数据中台考勤信息
     *
     * @param attendanceParams 考勤参数
     * @return 考勤数据
     */
    SysResult<?> getAttendancePersonOrDepartment(AttendanceParams attendanceParams);
}
