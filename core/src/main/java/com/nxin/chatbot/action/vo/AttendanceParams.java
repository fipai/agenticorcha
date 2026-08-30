package com.nxin.chatbot.action.vo;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.BaseEntity;
import com.nxin.common.utils.DateUtils;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 考勤参数
 *
 * @author slj
 * @date 2023/04/27 14:43
 **/
@Data
@EqualsAndHashCode(callSuper = false)
@ToString(callSuper = true)
public class AttendanceParams extends ActionsParams {

    /**
     * 个人
     */
    public static final Pattern PERSON_TYPE = Pattern.compile("(我|我的|本人)");

    /**
     * 部门
     */
    public static final Pattern DEPARTMENT_TYPE = Pattern.compile("(部门|我的部门|本部门)");
    /**
     * 本月
     */
    public static final Pattern INSTANT = Pattern.compile("(本周|本月|今日|今天)");

    /**
     * 月
     */
    public static final Pattern MONTH_NUMBER = Pattern.compile("^\\d+(?=月)$");
    private static Logger logger = LoggerFactory.getLogger(AttendanceParams.class);
    /**
     * 考勤类型
     */
    Integer actionType = -1;


    /**
     * 查询:用户名 部门名
     */
    String name;

    /**
     * 查询考勤周期
     */
    String timeRange;

    /**
     * 用户id
     */
    String userId;

    /**
     * 消息体
     */
    String message;

    public AttendanceParams() {
    }

    public AttendanceParams(String name, String timeRange, String sender) {
        this.name = name;
        this.timeRange = timeRange;
        this.sender = sender;
    }

    /**
     * 1、考勤类型：获取是请求个人考勤/部门考勤
     * 0-未识别 1-本人人 2-个人 3-本部门 4-部门 5-公司
     *
     * @return 考勤类型
     */
    public int getType() {
        if (this.actionType != -1) {
            return actionType;
        }
        if (StringUtils.isEmpty(name)) {
            return 0;
        } else if (PERSON_TYPE.matcher(name).matches()) {
            return 1;
        } else if (DEPARTMENT_TYPE.matcher(name).matches()) {
            return 3;
        }
        return -1;
    }



    /**
     * 3、获取考勤周期
     *
     * @return 考勤周期
     */
    public String getDateRange() {

        if (null != timeRange) {
            //1、解构时间
            Date date = DateUtils.parseDate(timeRange);
            if (null != date) {
                // 1.1 返回月初时间 yyyy-MM-dd
                return DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD, DateUtils.getMonthStart(date));
            }
            else {
                // 2.1 本周 今天 今日 本月 空
                if (INSTANT.matcher(timeRange).matches()) {
                    return DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD, DateUtils.getMonthStart(new Date()));
                }

                // 2.2 月 例如 1月  2月 ...
                Matcher m = MONTH_NUMBER.matcher(timeRange);
                if (m.find()) {
                    return DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD, DateUtils.getMonthStart(Integer.parseInt(m.group())));
                }

                // 2.3

            }
        }

        // 默认返回当前月初考勤周期
        return DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD, DateUtils.getMonthStart(new Date()));

    }

}
