package com.nxin.chatbot.action;

import com.nxin.chatbot.action.service.AttendanceService;
import com.nxin.chatbot.action.vo.AttendanceParams;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import jakarta.annotation.Resource;

/**
 * 考勤测试
 *
 * @author slj
 * @date 2023/07/11 14:07
 **/
@SpringBootTest
@RunWith(SpringRunner.class)
public class AttendanceTests {

    @Resource
    AttendanceService attendanceService;
    /**
     * 1、考勤参数解析测试
     */
    @Test()
    void parseParams() {
        System.out.println("本月="+ AttendanceParams.INSTANT.matcher("本月").matches());
        System.out.println("本周="+AttendanceParams.INSTANT.matcher("本周").matches());
        System.out.println("今日="+AttendanceParams.INSTANT.matcher("今日").matches());
        System.out.println("今天="+AttendanceParams.INSTANT.matcher("今天").matches());

        AttendanceParams a = new AttendanceParams("我","本月","1673225_123456_1");
        System.out.println("boId="+a.getBoId());
        System.out.println("type="+a.getType());
        System.out.println("考勤周期="+a.getDateRange());
        AttendanceParams b = new AttendanceParams("","","1673225_123456_1");
        System.out.println("boId="+b.getBoId());
        System.out.println("type="+b.getType());
        System.out.println("考勤周期="+b.getDateRange());
        AttendanceParams c = new AttendanceParams("张三","2023-5","1673225_123456_1");
        System.out.println("boId="+c.getBoId());
        System.out.println("type="+c.getType());
        System.out.println("考勤周期="+c.getDateRange());
        AttendanceParams d = new AttendanceParams("张三","5月","1673225_123456_1");
        System.out.println("boId="+d.getBoId());
        System.out.println("type="+d.getType());
        System.out.println("考勤周期="+d.getDateRange());
    }


    @Test()
    void attendanceData() {

        SysResult<?> r1 = attendanceService.getAttendancePersonOrDepartment(new AttendanceParams("我","1月","1673225_123456_1"));
        System.out.println(r1.toString());

    }

}
