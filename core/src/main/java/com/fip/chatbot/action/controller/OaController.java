package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.service.AttendanceService;
import com.nxin.chatbot.action.vo.AttendanceParams;
import com.nxin.chatbot.action.vo.SignParams;
import com.nxin.common.entity.SysResult;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 考勤相关
 *
 * @author slj
 * @date 2023/04/27 10:49
 **/
@RestController
@RequestMapping("/api/oa/v1/")
public class OaController {

    private static Logger logger = LoggerFactory.getLogger(OaController.class);

    @Resource
    private AttendanceService attendanceService;

    /**
     * 1、获取考勤信息
     *
     * @return 考勤信息
     */
    @PostMapping("attendance/info")
    public SysResult<?> getAttendance(HttpServletRequest request, @RequestBody AttendanceParams attendanceParams) {
        logger.info("【action-oa】【{}】查询考勤数据 sender = {}", attendanceParams.getTs(), attendanceParams.toString());
//        return attendanceService.getAttendanceSummary(attendanceParams);
        return attendanceService.getAttendancePersonOrDepartment(attendanceParams);

    }

    /**
     * 2、我要打卡
     *
     * @return 是否打开成功
     */
    @PostMapping("clockIn")
    public SysResult<?> sign(@RequestBody SignParams signParams) {

        return SysResult.success("XXX：您已打卡成功");
    }

}
