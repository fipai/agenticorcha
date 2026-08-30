package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.StopWatch;
import org.apache.hc.core5.net.URIBuilder;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/8/2
 **/
@Slf4j
public class ZxzUtils{

    // 避免调用接口没有权限 数智猪场 写死1597974（刘宗宁）
    public static final String PIG_FARM_ID_OF_SZ = "2103231752110001077";
    public static final String USER_ID_OF_SZ = "1597974";

    /**
     * 获取预警绑定人员
     * @param warningCode
     * @param compId
     * @return
     */
    public static JSONObject getPersonWarningTaskList(String warningCode, String compId) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("warningCode", warningCode);
        resultObj.put("names", "");
        resultObj.put("ids", "");
        if (StringUtils.isBlank(warningCode)) {
            log.error("getPersonWarningTaskList() warningCode 为空！");
            return resultObj;
        }
        String reqSrc = Constants.PROJECT_NAME.replace('-', '_');
        String url = "https://open.nxin.com/api/nxin.device.warning.getPersonWarningTaskList/5.0?open_req_src=" + reqSrc + "&warning_code=" + warningCode;
        Map<String, String> headers = new HashMap<>();
        headers.put("compId", compId);
        StopWatch started = StopWatch.createStarted();
        String response = HttpClientService.doGet(url, headers);
        started.stop();
        log.info("[请求完成 getPersonWarningTaskList() 耗时：[{}] url:[{}] response:[{}]]", started.getTime(), url, response);
        JSONObject reqResObj = JSONObject.parseObject(response);
        int code = reqResObj.getIntValue("code");
        if (code != 0) {
            log.error("getPersonWarningTaskList() 请求异常 warningCode:[{}]", warningCode);
            return resultObj;
        }
        JSONArray jsonArray = reqResObj.getJSONArray("data");
        StringBuilder name = new StringBuilder();
        StringBuilder id = new StringBuilder();
        for (Object o : jsonArray) {
            JSONObject taskItem = JSONObject.parseObject(o.toString());
            String taskStatus = taskItem.getString("taskStatus");
            // 请求成功
            if ("0".equals(taskStatus)) {
                name.append(taskItem.getString("candidateOperatorNames")).append(" ");
                JSONArray jsonArray1 = taskItem.getJSONArray("candidateOperators");
                StringBuilder ids = new StringBuilder();
                for (Object operators : jsonArray1) {
                    ids.append(operators).append(" ");
                }
                id.append(ids).append(" ");
            }
        }
        resultObj.put("names", name.toString());
        resultObj.put("ids", id.toString());
        return resultObj;
    }


    /**
     * 获取栋舍/猪场负责人列表
     * @param warningCode
     * @param compId
     * {
     * 	"code": 0,
     * 	"data": {
     * 		"fieldPrincipalName": "刘宗宁",
     * 		"personDTO": [],
     * 		"fieldPrincipalId": "1597974"
     * 	    },
     * 	"msg": ""
     * }
     * @return
     */
    public static JSONObject getFieldPrincipals(String userId, String enterpriseId,String seedFieldId, String pigFarmId) throws URISyntaxException {
        URIBuilder builder = new URIBuilder("https://open.nxin.com/api/nxin.device.warning.getFieldPrincipals/5.0");
        builder.addParameter("open_req_src", Constants.PROJECT_NAME.replace('-', '_'));
        builder.addParameter("comp_id", enterpriseId);
        builder.addParameter("field_id", pigFarmId);
        if (StringUtils.isNotBlank(seedFieldId)){
            builder.addParameter("seed_field_id", seedFieldId);
        }
        // 避免数智猪场没有权限 写死1597974（刘宗宁）
        if (ZxzUtils.PIG_FARM_ID_OF_SZ.equals(pigFarmId)){
            userId = ZxzUtils.USER_ID_OF_SZ;
        }
        URI uri = builder.build();
        JSONObject resultObj = new JSONObject();
        Map<String, String> headers = new HashMap<>();
        headers.put("userId", userId);
        StopWatch started = StopWatch.createStarted();
        String response = HttpClientService.doGet(uri.toString(), headers);
        started.stop();
        log.info("[请求完成 getFieldPrincipals() 耗时：[{}] url:[{}] ", started.getTime(), uri);
        JSONObject reqResObj = JSONObject.parseObject(response);
        int code = reqResObj.getIntValue("code");
        if (code != 0) {
            log.error("getPersonWarningTaskList() 请求异常 userId:[{}]", userId);
            return resultObj;
        }
        return reqResObj.getJSONObject("data");
    }

    /**
     * 预警转任务
     * @param warningCode
     * @param operatorId
     * @param operatorName
     * @param taskDescription
     * @return
     * @throws URISyntaxException
     */
    public static JSONObject saveWarnTask(String warningCode,  String operatorId,String operatorName, String taskDescription) throws URISyntaxException {
        JSONObject resultObj = new JSONObject();
        String msg = String.format("预警%s已配发任务给%s，请他%s",warningCode, operatorName, taskDescription);
        if (StringUtils.isBlank(taskDescription)){
            msg = String.format("预警%s已配发任务给%s",warningCode, operatorName);
        }
        resultObj.put("operateResult", msg);
        String url = "https://open.nxin.com/api/nxin.device.warning.saveWarningTask/5.0";
        JSONObject paramBody = new JSONObject();
        paramBody.put("warningCode", warningCode);
        paramBody.put("operatorId", operatorId);
        paramBody.put("initiateWordResource", taskDescription);
        paramBody.put("isUpdate", "2");
        Map<String, String> headers = new HashMap<>();
        headers.put("userId", operatorId);
        StopWatch started = StopWatch.createStarted();
        String response = HttpClientService.doPostJson(url, headers, paramBody.toString());
        started.stop();
        log.info("[请求完成 getFieldPrincipals() 耗时：[{}] url:[{}] ", started.getTime(), url);
        JSONObject reqResObj = JSONObject.parseObject(response);
        int code = reqResObj.getIntValue("code");
        if (code != 0) {
            log.error("saveWarnTask() 请求异常 warningCode:[{}]", warningCode);
             resultObj.put("operateResult", "配发失败请稍后再试！");
            return resultObj;
        }
        return resultObj;
    }


}
