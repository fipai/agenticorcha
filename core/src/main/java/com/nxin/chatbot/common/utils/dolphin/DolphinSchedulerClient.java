package com.nxin.chatbot.common.utils.dolphin;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.dophin.domain.ProcessDefinition;
import com.nxin.chatbot.dophin.domain.ProcessSchedule;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @Description: 海豚调度
 * @Author: wenyongyuan
 * @Date: 2025/7/22
 **/
@Component
@ConfigurationProperties(prefix = "dolphin")
@Slf4j
@Data
public class DolphinSchedulerClient {
    private String url;

    private Integer userId;

    private String projectCode;

    private Long environmentCode;

    private String token;
    private static final  List<String> DEFINITION_RELEASE_STATE = List.of("OFFLINE", "ONLINE");

    /**
     * 创建自定义流程
     * @param name
     * @param description
     * @param taskCode
     * @param taskParamId
     * @param taskUrl
     * @return
     */
    public ProcessDefinition createProcessDefinition(String name, String description, String taskCode, Integer taskParamId, String taskUrl) {
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/process-definition";
        JSONArray locations = getTaskLocations(taskCode);
        JSONArray taskDefinitionJson = getTaskDefinitionJson(taskCode, description, name, taskParamId, taskUrl);
        JSONArray taskRelationJson = getTaskRelationJson(taskCode);
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("name", name);
        paramMap.put("description", description);
        paramMap.put("locations", locations.toString());
        paramMap.put("taskDefinitionJson", taskDefinitionJson.toString());
        paramMap.put("taskRelationJson", taskRelationJson.toString());
        log.info("创建工作流程,参数：【{}】", baseUrl);
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doPostForm(baseUrl, headMap, paramMap);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("创建工作流程失败,参数：【“{}”】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("创建工作流程失败，" +  resultObj.getString("msg"));
        }
        return JSONObject.parseObject(resultObj.getJSONObject("data").toString(), ProcessDefinition.class);
    }

    /**
     * 更新工作流定义状态
     * @param definitionCode
     * @param name
     * @param releaseState
     * @return
     */
    public boolean updateProcessDefinitionReleaseState(String definitionCode, String name, String releaseState) {
        if (!DEFINITION_RELEASE_STATE.contains(releaseState.toUpperCase(Locale.ROOT))) {
            log.error("更改definitionRelease状态异常，releaseState:【{}】", releaseState);
            throw new RuntimeException("状态异常");
        }
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/process-definition/" + definitionCode +"/release";
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("name", name);
        paramMap.put("releaseState", releaseState);
        log.info("更新的工作流程状态,参数：【“{}”】", baseUrl);
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doPostForm(baseUrl, headMap, paramMap);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        // 已经目标状态
        if (code == 10126){
            log.warn("更新的工作流程状态已为目标状态,不用更改,url：【{}】,releaseState:【{}】", baseUrl, releaseState);
            return true;
        }
        if (code == 50003){
            log.warn("更新工作流程状态,工作流程不存在,不需要更改,url：【{}】,releaseState:【{}】", baseUrl, releaseState);
            return true;
        }
        if (code != 0) {
            log.warn("更新的工作流程状态失败,参数：【“{}”】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("更新工作流程状态失败，" + resultObj.getString("msg"));
        }
        return resultObj.getBoolean("success");
    }



    /**
     * 删除工作流定义
     * @param definitionCode
     * @param name
     * @param releaseState
     * @return
     */
    /**
     * 删除工作流定义
     * @param definitionCode
     * @return
     */
    public boolean deleteProcessDefinition(String definitionCode) {
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/process-definition/" + definitionCode;
        log.info("删除工作流定义,url：【{}】", baseUrl);
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doDelete(baseUrl, headMap, null);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code == 50003){
            log.warn("删除工作流定义,工作流不存在,url：【{}】", baseUrl);
            return true;
        }
        if (code != 0) {
            log.warn("删除工作流定义失败,参数：【{}】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("删除工作流定义失败，" + resultObj.getString("msg"));
        }
        return resultObj.getBoolean("success");
    }

    /**
     * 创建定时
     * @param processDefinitionCode
     * @param startTime
     * @param endTime
     * @param crontab
     * @return
     */
    public ProcessSchedule reqCreateSchedule(String processDefinitionCode, String startTime, String endTime, String crontab) {
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/schedules";
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("processDefinitionCode", processDefinitionCode);
        paramMap.put("environmentCode", environmentCode+"");
        paramMap.put("tenantCode", "default");
        paramMap.put("workerGroup", "default");
        paramMap.put("warningGroupId", "0");
        paramMap.put("processInstancePriority", "MEDIUM");
        paramMap.put("warningType", "NONE");
        paramMap.put("failureStrategy", "CONTINUE");
        JSONObject scheduleParam = assembleSchedule(startTime, endTime, crontab);
        paramMap.put("schedule", scheduleParam.toString());
        log.info("创建定时,参数：【“{}”】", baseUrl);
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doPostForm(baseUrl, headMap, paramMap);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("创建定时失败,参数：【“{}”】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("创建定时失败，"+ resultObj.getString("msg"));
        }
        return JSONObject.parseObject(resultObj.getJSONObject("data").toString(), ProcessSchedule.class);
    }

    /**
     * 更新定时
     * @param processDefinitionCode
     * @param startTime
     * @param endTime
     * @param crontab
     * @param scheduleId
     * @return
     */
    public Boolean updateSchedule(String processDefinitionCode,String startTime, String endTime, String crontab, int scheduleId) {
        // http://10.222.24.64:12345/dolphinscheduler/projects/18395791745024/schedules/372
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/schedules/"+ scheduleId;
        HashMap<String, String> paramMap = new HashMap<>();
        JSONObject scheduleParam = assembleSchedule(startTime, endTime, crontab);
        paramMap.put("schedule", scheduleParam.toString());
        paramMap.put("failureStrategy", "CONTINUE");
        paramMap.put("warningType", "NONE");
        paramMap.put("processDefinitionCode", processDefinitionCode);
        paramMap.put("processInstancePriority", "MEDIUM");
        paramMap.put("environmentCode", environmentCode+"");
        paramMap.put("tenantCode", "default");
        paramMap.put("workerGroup", "default");
        paramMap.put("warningGroupId", "0");
        log.info("更新定时,参数：【“{}”】", baseUrl);
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doPutForm(baseUrl, headMap, paramMap);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("更新定时失败,参数：【“{}”】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("更新定时失败，"+ resultObj.getString("msg"));
        }
        return resultObj.getBoolean("success");
    }

    /**
     * 更新定时发布状态
     * @param scheduleId
     * @param releaseState
     * @return
     */
    public Boolean updateScheduleReleaseState(int scheduleId, String releaseState) {
        // http://10.222.24.64:12345/dolphinscheduler/projects/18395791745024/schedules/372/online
        if (!DEFINITION_RELEASE_STATE.contains(releaseState.toUpperCase(Locale.ROOT))) {
            log.error("updateScheduleReleaseState状态异常，releaseState:【{}】", releaseState);
            throw new RuntimeException("状态异常");
        }
        String baseUrl = url + "/dolphinscheduler/projects/" + projectCode + "/schedules/"+ scheduleId +"/"+releaseState;
        HashMap<String, String> headMap = new HashMap<>();
        headMap.put("token", token);
        String s = HttpClientService.doPostForm(baseUrl, headMap, null);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code == 10126){
            return true;
        }
        if (code == 50003){
            log.warn("更新定时状态,定时不存在,不需要更改,url：【{}】,releaseState:【{}】", baseUrl, releaseState);
            return true;
        }
        if (code != 0) {
            log.warn("更新定时状态失败,参数：【“{}”】,异常：【“{}”】", baseUrl, s);
            throw new RuntimeException("更新定时状态失败，"+ resultObj.getString("msg"));
        }
        return resultObj.getBoolean("success");
    }

    private static JSONArray getTaskLocations(String taskCode) {
        JSONArray locations = new JSONArray();
        JSONObject location = new JSONObject();
        location.put("taskCode", taskCode);
        location.put("x", 212);
        location.put("7", 275);
        locations.add(location);
        return locations;
    }

    /**
     * 定时设置
     * @param startTime
     * @param endTime
     * @param crontab
     * @return
     */
    private static JSONObject assembleSchedule(String startTime, String endTime, String crontab) {
        JSONObject param = new JSONObject();
        param.put("startTime", startTime);
        param.put("endTime", endTime);
        param.put("crontab", crontab);
        param.put("timezoneId", "Asia/Shanghai");
        return param;
    }


    public JSONArray getTaskDefinitionJson(String taskCode, String description, String name, Integer taskParamId, String taskUrl) {
        JSONArray result = new JSONArray();
        // 创建单个任务对象
        JSONObject taskObject = new JSONObject();
        taskObject.put("code", taskCode);
        taskObject.put("delayTime", "0");
        taskObject.put("description", description);
        taskObject.put("environmentCode", environmentCode);
        taskObject.put("failRetryInterval", "1");
        taskObject.put("failRetryTimes", "0");
        taskObject.put("flag", "YES");
        taskObject.put("isCache", "NO");
        taskObject.put("name", name);
        taskObject.put("taskPriority", "MEDIUM");
        taskObject.put("taskType", "HTTP");
        taskObject.put("timeout", 0);
        taskObject.put("timeoutFlag", "CLOSE");
        taskObject.put("timeoutNotifyStrategy", "");
        taskObject.put("workerGroup", "default");
        taskObject.put("cpuQuota", -1);
        taskObject.put("memoryMax", -1);
        taskObject.put("taskExecuteType", "BATCH");

        // 创建任务参数对象
        JSONObject taskParams = new JSONObject();
        taskParams.put("localParams", new JSONArray());
        taskParams.put("resourceList", new JSONArray());
        // 这里写死POST
        taskParams.put("httpMethod", "POST");
        taskParams.put("httpCheckCondition", "STATUS_CODE_DEFAULT");

        // 创建HTTP参数数组
        JSONArray httpParamsArray = new JSONArray();
        JSONObject httpParam = new JSONObject();
        httpParam.put("prop", "id");
        httpParam.put("httpParametersType", "PARAMETER");
        httpParam.put("value", taskParamId);
        httpParamsArray.add(httpParam);

        taskParams.put("httpParams", httpParamsArray);
        taskParams.put("url", taskUrl);
        taskParams.put("condition", "");
        taskParams.put("connectTimeout", 60000);
        taskParams.put("socketTimeout", 60000);
        // 将任务参数添加到任务对象
        taskObject.put("taskParams", taskParams);
        result.add(taskObject);
        // 返回最终的JSON对象
        return result;
    }

    public JSONArray getTaskRelationJson(String taskCode) {
        // 创建内部关系JSON数组字符串
        JSONArray relationArray = new JSONArray();
        JSONObject relation = new JSONObject();
        relation.put("name", "");
        relation.put("preTaskCode", 0);
        relation.put("preTaskVersion", 0);
        relation.put("postTaskCode", taskCode);
        relation.put("postTaskVersion", 0);
        relation.put("conditionType", "NONE");
        relation.put("conditionParams", new JSONObject());
        relationArray.add(relation);
        return relationArray;
    }
}
