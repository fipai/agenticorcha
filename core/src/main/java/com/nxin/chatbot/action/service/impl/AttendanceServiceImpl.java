package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.DepartmentDto;
import com.nxin.chatbot.action.domain.PersonDto;
import com.nxin.chatbot.action.service.AttendanceService;
import com.nxin.chatbot.action.vo.AttendanceParams;
import com.nxin.chatbot.common.properties.DsjApiProperties;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.DateUtils;
import com.nxin.common.utils.HttpClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * 考勤
 *
 * @author slj
 * @date 2023/04/27 10:52
 **/
@Service
public class AttendanceServiceImpl implements AttendanceService {
    private static Logger logger = LoggerFactory.getLogger(AttendanceServiceImpl.class);

    @Autowired
    private DsjApiProperties dsjApiProperties;

    /**
     * 1、考勤汇总接口
     *
     * @param attendanceParams 考勤参数
     * @return 考勤数据
     */
    @Override
    public SysResult<?> getAttendanceSummary(AttendanceParams attendanceParams) {
        Map<String, String> header = new HashMap<>(1);
        header.put("cookie", "NX_LOG=090780436b8d473486f9ae1bd10f0802; Hm_lvt_552dc469f41a8cdde31652fba0e1a1ed=1686624162,1686826536; _cas_sid=7536fdfd4d57481e84d2238b346d776a; _cas_uid=16168262877720067794; nxin_stat_ss=CVPXP1CMW9_14_168730954085");
        String oaResult = HttpClientService.doPostJson("https://open.nxin.com/api/nxin.qlwoa.homecard.attendancesummary/1.0", header, JSON.toJSONString(attendanceParams));
        logger.info("【考勤汇总】:【{}】：oa返回结果：{}", attendanceParams.getTs(), oaResult);
        JSONObject re = JSON.parseObject(oaResult);
        if (re.getIntValue(Constants.CODE) == Constants.SUCCESS) {
            return SysResult.success(re.getJSONObject(Constants.DATA));
        }
        return SysResult.fail(-1, "抱歉，未获取到当前月考勤数据", "cookie 过期了。");
    }

    /**
     * 2、数据中台考勤信息
     * <p>
     * 1334	AEBB2169-6512-4B65-9A63-643E73B3C9F8	auto_2个人考勤统计
     * 1336	5B6FE398-1B3A-456A-BD5C-6370EC8583B7	auto_3部门考勤统计
     * 1337	A214D8FB-754E-479D-BE94-D214305031B1	auto-1根据个人获取企业和日期区间
     * 1338	93C40CB0-4D87-40AE-8C64-CB025B601997	auto_1获取负责的部门列表
     *
     * @param attendanceParams 考勤参数
     * @return 考勤数据
     */
    @Override
    public SysResult<?> getAttendancePersonOrDepartment(AttendanceParams attendanceParams) {

        Long currentBoId = attendanceParams.getBoId();
//        currentBoId = 1673225L;
//        currentBoId = 2379311L;
        //1、查询当前人考勤企业及考勤周期
        JSONArray periods = getAttendancePeriod(currentBoId, attendanceParams.getDateRange());
        if (0 == periods.size()) {
            return SysResult.fail("抱歉未查询到您的考勤公司，请联系您公司的人力老师帮助处理！");
        }
        String dataRange = attendanceParams.getDateRange();
        String enId = periods.getJSONObject(0).getString("enterpriseid");

        if (0 == attendanceParams.getType()) {
            return SysResult.fail("非常抱歉未识别到您要查询的考勤数据！您可以使用以下两种更准确的方式查询！");
        }

        //分支1：自己
        if (1 == attendanceParams.getType()) {
            // 2、查询个人考勤数据
            logger.info("【{}】考勤周期={}", attendanceParams.getTs(), periods.get(0).toString());
            JSONArray r = getAttendancePerson(attendanceParams.getBoId(), dataRange, enId);
            if (0 == r.size()) {
                return SysResult.fail("抱歉未查询到您的考勤数据，请联系您公司的人力老师帮助处理！");
            }
            JSONObject aData = r.getJSONObject(0);
            logger.info("【{}】考勤数据={}", attendanceParams.getTs(), aData);
            if (aData.size() == 0) {
                return SysResult.success("抱歉未查询到您的考勤情况！请联系服务您的人力老师核对情况！");
            }
            return SysResult.success(handlerAttendanceMessage("您的考勤情况：", periods.getJSONObject(0), aData));

        }
        //分支2：人的姓名
        if (2 == attendanceParams.getType() || -1 == attendanceParams.getType()) {
            ArrayList<PersonDto> p = getPersons(currentBoId, attendanceParams.getName());

            if (p.size() > 0) {
                String msg = "";
                for (int i = 0; i < p.size(); i++) {
                    PersonDto item = p.get(i);
                    logger.info("人名对应信息：{}", item.toString());
                    JSONArray att = getAttendancePerson(item.getBoId(), dataRange, enId);
                    msg = msg + handlerAttendanceMessage(item.getName() + "的考勤情况：", periods.getJSONObject(0), att.getJSONObject(0));
                }
                return SysResult.success(msg);

            }
        }

        //分支3：本部门
        if (3 == attendanceParams.getType()) {
            ArrayList<DepartmentDto> d1 = getDepartments(currentBoId, attendanceParams.getName(), true);
            if (d1.size() > 0) {
                String msg = handleDepartmentsAttendance(d1, dataRange, enId, periods);
                if (!StringUtils.isEmpty(msg)) {
                    return SysResult.success(msg);
                }
            }
        }

        //分支4：指定部门
        if (4 == attendanceParams.getType() || -1 == attendanceParams.getType()) {
            ArrayList<DepartmentDto> d = getDepartments(currentBoId, attendanceParams.getName(), false);
            if (d.size() > 0) {
                String msg = handleDepartmentsAttendance(d, dataRange, enId, periods);
                if (!StringUtils.isEmpty(msg)) {
                    return SysResult.success(msg);
                }
            }
        }
        return SysResult.fail("抱歉未查询到您的考勤数据，请联系您公司的人力老师帮助处理！");
    }


    /**
     * ## 1、获取 用户  boId 考勤周期 dataRange 对应的考勤企业
     * <p>
     * enterpriseid
     * ddate
     * startdate
     * enddate
     *
     * @param boId      boId
     * @param dataRange 考勤周期
     * @return 企业列表
     */
    private JSONArray getAttendancePeriod(Long boId, String dataRange) {
        JSONObject p1 = new JSONObject(4);
        //1337
        p1.put("guid", "A214D8FB-754E-479D-BE94-D214305031B1");
        p1.put("type", "11");
        p1.put("bo_id", boId);
        p1.put("dt", dataRange);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }


    /**
     * ## 2、获取用户考勤数据
     *
     * @param boId      用户id
     * @param dataRange 考勤周期 月初日
     * @param enterId   考勤企业id
     * @return 考勤数据
     */
    private JSONArray getAttendancePerson(Long boId, String dataRange, String enterId) {
        JSONObject p1 = new JSONObject(5);
        //1334
        p1.put("guid", "AEBB2169-6512-4B65-9A63-643E73B3C9F8");
        p1.put("type", "11");
        p1.put("bo_id", boId);
        p1.put("dt", dataRange);
        p1.put("enterid", enterId);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }

    /**
     * ## 3、获取部门考勤数据
     *
     * @param dataRange 考勤周期 月初日
     * @param endData   考勤周期结尾日
     * @param depId     考勤部门id
     * @param enterId   考勤企业id
     * @return 考勤数据
     */
    private JSONArray getAttendanceDepartment(String dataRange, String endData, Long depId, String enterId) {
        JSONObject p1 = new JSONObject(5);
        //1336
        p1.put("guid", "5B6FE398-1B3A-456A-BD5C-6370EC8583B7");
        p1.put("type", "11");
        p1.put("dt", dataRange);
        p1.put("dt2", endData);
        p1.put("enterid", enterId);
        p1.put("marketid", depId);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }

    /**
     * ## 3.1 处理多部门考勤数据
     *
     * @param ds        部门数据
     * @param dataRange 考勤周期
     * @param enId      enId
     * @param periods   periods
     * @return 考勤数据
     */
    private String handleDepartmentsAttendance(ArrayList<DepartmentDto> ds, String dataRange, String enId, JSONArray periods) {
        String msg = "";
        String endData = periods.getJSONObject(0).getString("enddate");
        for (int i = 0; i < ds.size(); i++) {
            DepartmentDto item = ds.get(i);
            logger.info("部门信息：{}", item.toString());
            JSONArray att = getAttendanceDepartment(dataRange, endData, item.getMarketId(), enId);
            msg = msg + handlerAttendanceMessage(item.getMarketName() + "的考勤情况：", periods.getJSONObject(0), att.getJSONObject(0));
        }
        return msg;
    }

    /**
     * ## 3、 处理返回内容格式
     * SELECT
     * cast(max(d.attendday) as int) AS attendday -- 应出勤天数
     * ,cast(max(d.actualattendday) as int) AS actualattendday -- 实际出勤天数
     * ,cast(max(d.actualday) as int) AS actualday -- 实际出勤天数：应出勤天数中的实际出勤的天数
     * ,cast(max(d.absenceday) as int) AS absenceday --  缺勤天数：规定上班日内没有一次打卡（未打卡日期中若有外出和出差则需去除）
     * ,cast(max(d.workoverday) as int) AS workoverday -- 非工作日出勤天数
     * ,cast(max(d.avgworkmin) as decimal(18,2)) AS actualonworkmin -- 出勤平均时长：应出勤天数中的实际出勤的天数的工作时长 / 应出勤天数中的实际出勤的天数
     * ,cast(ROUND(max(d.avgworkmin)/60,2) as decimal(18,2)) AS actualonworkhour -- 平均工时
     * ,cast(SUM(IF(e.attendtype=2017032512297420003 AND e.unitid=2016030812297428984,e.value,0)) as int) AS chidaocount -- 迟到
     * ,cast(SUM(IF(e.attendtype=2017032512297420002 AND e.unitid=2016030812297428984,e.value,0)) as int) AS zaotuicount -- 早退
     * ,cast(SUM(IF(e.attendtype=2017032512297420017 AND e.unitid=2016030812297428984,e.value,0)) as int) AS quekacount -- 缺卡
     * ,cast(SUM(IF(e.attendtype=2017032512297420001 AND e.unitid=2016030812297428984,e.value,0)) as int) AS kuanggongcount -- 旷工
     * FROM business_hr_attendancesummarydetail d
     * INNER JOIN business_hr_attendancesummary ha ON ha.numericalorder = d.numericalorder and ha.AttendEnterpriseID={{enterid}}
     * and d.is_delete=0 and ha.is_delete=0
     * INNER JOIN business_hr_person hp ON d.personid=hp.personid and hp.is_delete=0
     * LEFT JOIN business_hr_attendancesummaryextend e ON ha.numericalorder=e.numericalorder AND e.personid=hp.personid and e.is_delete=0
     * WHERE ha.datadate = {{dt}}  AND  hp.bo_id={{bo_id}}
     *
     * @param range          周期数据
     * @param attendanceData 考勤数据
     * @return 对话回复
     */
    private String handlerAttendanceMessage(String des, JSONObject range, JSONObject attendanceData) {
        String startDate = DateUtils.convertDateFormat(range.getString("startdate"), null, null);
        String endDate = DateUtils.convertDateFormat(range.getString("enddate"), null, null);
        String attendday = attendanceData.getString("attendday");
        String actualattendday = attendanceData.getString("actualattendday");
        String actualday = attendanceData.getString("actualday");
        String workoverday = attendanceData.getString("workoverday");
        String absenceday = attendanceData.getString("absenceday");
        String actualonworkhour = attendanceData.getString("actualonworkhour");
        String chidaocount = attendanceData.getString("chidaocount");
        String zaotuicount = attendanceData.getString("zaotuicount");
        String quekacount = attendanceData.getString("quekacount");
        String kuanggongcount = attendanceData.getString("kuanggongcount");

        String result = String.format("%s 考勤周期：%s -- %s, <br> " +
                        " 应出勤: %s天, 实际出勤: %s天, <br> " +
                        " 工作日出勤： %s天, 非工作日出勤： %s天, <br> " +
                        " 缺勤：%s天, 平均工时：%sh, <br> " +
                        " 迟到：%s次, 早退：%s次, <br> " +
                        " 缺卡：%s次, 旷工：%s天。"
                , des
                , startDate
                , endDate
                , attendday
                , actualattendday
                , actualday
                , workoverday
                , absenceday
                , actualonworkhour
                , chidaocount
                , zaotuicount
                , quekacount
                , kuanggongcount
        );
        logger.info("【考勤数据】：{}", result);
        return result;
    }

    /**
     * ## 4、获取 用户 所管理的人员
     *
     * @param boId boId
     * @return 企业列表
     */
    private JSONArray getDepartmentMember(Long boId) {
        JSONObject p1 = new JSONObject(4);
        //1343
        p1.put("guid", "34672FE4-B59E-4472-9A03-E450B8DA3B7A");
        p1.put("type", "11");
        p1.put("bo_id", boId);
//        p1.put("dt", dataRange);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }

    /**
     * ## 4.1 获取通过 name 匹配到的用户
     *
     * @param boId boId
     * @return 企业列表
     */
    private ArrayList<PersonDto> getPersons(Long boId, String name) {
        JSONArray me = getDepartmentMember(boId);
        ArrayList<PersonDto> re = new ArrayList<>(me.size());
        logger.info("管理的人员列表：{}", me.toJSONString());
        if (me.size() > 0) {
            for (int i = 0; i < me.size(); i++) {
                JSONObject item = me.getJSONObject(i);
                String n = item.getString("name");
                Long b = item.getLong("bo_id");
                if (n.contains(name)) {
                    re.add(new PersonDto(n, b));
                }
            }
        }
        return re;
    }

    /**
     * ## 5、获取 用户 所管理的部门
     *
     * @param boId boId
     * @return 企业列表
     */
    private JSONArray getManageDepartments(Long boId) {
        JSONObject p1 = new JSONObject(4);
        //1338
        p1.put("guid", "93C40CB0-4D87-40AE-8C64-CB025B601997");
        p1.put("type", "11");
        p1.put("bo_id", boId);
//        p1.put("dt", dataRange);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }
    /**
     * ## 5、获取 用户 所管理的部门
     *
     * @param boId boId
     * @return 企业列表
     * CEE368BD-FFC8-4ECB-BB98-9BAA5A0FFE19
     */
    private JSONArray getDirectManageDepartment(Long boId) {
        JSONObject p1 = new JSONObject(4);
        //1338
        p1.put("guid", "CEE368BD-FFC8-4ECB-BB98-9BAA5A0FFE19");
        p1.put("type", "11");
        p1.put("bo_id", boId);
//        p1.put("dt", dataRange);
        JSONArray list = dsjApiProperties.getArrayData(p1.toJSONString(),5);
        return list;
    }

    /**
     * ## 5.1 获取匹配的部门
     *
     * @param boId boId
     * @return 企业列表
     */
    private ArrayList<DepartmentDto> getDepartments(Long boId, String name, Boolean type) {
        JSONArray de;
        if (type) {
            de = getDirectManageDepartment(boId);
        } else {
            de = getManageDepartments(boId);
        }
        logger.info("管理的部门列表：{}", de.toJSONString());
        ArrayList<DepartmentDto> re = new ArrayList<>(de.size());
        if (de.size() > 0) {
            if (type) {
                JSONObject item0 = de.getJSONObject(0);
                re.add(handleDepartmentDto(item0));
            }
            else {
                for (int i = 0; i < de.size(); i++) {
                    /**
                     * marketid
                     * marketname
                     * marketfullname
                     * enterpriseid
                     * enterprisename
                     * enterprisefullname
                     */
                    JSONObject item = de.getJSONObject(i);
                    String mName = item.getString("marketname");
                    if (mName.contains(name)) {
                        re.add(handleDepartmentDto(item));
                    }
                }
            }

        }
        return re;
    }



    /**
     * ## 5.2 处理部门信息
     *
     * @param item 部门信息
     * @return 部门信息
     */
    private DepartmentDto handleDepartmentDto(JSONObject item) {
        String mName = item.getString("marketname");
        Long mId = item.getLong("marketid");
        Long eId = item.getLong("enterpriseid");
        String eName = item.getString("enterprisename");
        return new DepartmentDto(mId, mName, eId, eName);
    }


}
