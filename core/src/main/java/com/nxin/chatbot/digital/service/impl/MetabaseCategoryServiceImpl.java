package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.properties.DsjApiProperties;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.llm.domain.AlarmMessageParams;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;

/**
 * @Description: metabase 提供的技能
 * @Author: wenyongyuan
 * @Date: 2023/10/11
 **/
@Service
@Slf4j
public class MetabaseCategoryServiceImpl implements MetabaseCategoryService<MetabaseSkillsParam> {

    @Resource
    private DsjApiProperties dsjApiProperties;


    @Override
    public JSONObject selectPageList(MetabaseSkillsParam digitalSkills) {
        log.info("metabase 查询所有api list, digitalSkills:【{}】", digitalSkills);
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("b_outparameter", 1);
        jsonObject.put("only_lm", 1);
        jsonObject.put("only_skill", 1);
        String name = digitalSkills.getName();
        // metabase 名称
        if (!StringUtils.isBlank(name)) {
            jsonObject.put("qname", name);
        }
        jsonObject.put("pageIndex", digitalSkills.getMetabasePageIndex());
        jsonObject.put("pageSize", digitalSkills.getMetabasePageSize());
        jsonObject.put("type", 12);
        JSONObject apiResult = dsjApiProperties.getArrayDataOfReportDefineWithPage(ConstantConfig.METABASE_LIST_GUID, jsonObject.toJSONString());
        JSONObject pageInfo = apiResult.getJSONObject(Constants.PAGE_INFO);
        if (null == pageInfo) {
            return resultObj;
        }
        Long totalCount = pageInfo.getLong("totalCount");
        if (null == totalCount || totalCount == 0) {
            log.info("metabase 接口查询返回的数量为空，strategyId：{}, params:{}", ConstantConfig.METABASE_LIST_GUID, jsonObject);
            return resultObj;
        }
        resultObj.put("total", totalCount);
        resultObj.put("list", apiResult.getJSONArray(Constants.DATA));
        return resultObj;

    }

    @Override
    public JSONArray selectMetadata(String metabaseId) {
        log.info("查询metabase元数据信息，metabaseId:{}", metabaseId);
        if (StringUtils.isBlank(metabaseId)) {
            log.warn("查询metabase元数据信息，metabaseId为空!");
            return null;
        }
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("s_metabaseid", metabaseId);
        jsonObject.put("guid", ConstantConfig.METABASE_METADATA_GUID);
        jsonObject.put("type", 12);
       return dsjApiProperties.getArrayData(jsonObject.toJSONString(),5);
    }


    /**
     * [
     *                {
     * 			"pigfarm_productwarning_detail_pignames": "待配警告:[XN1035,XN1090,XN1018,XN1019,XN1023,XN1089,XN1020,XN1030,XN1080,XN1098,XN1015,XN1025,XN1084,XN1088,XN1094,XN1027,XN1024,XN1091,XN1092,XN1032,XN1034,XN1062,XN1003,XN1031,XN1096,XN1097,XN1059,XN1063,XN1016,XN1022,XN1066,XN1029,XN1072,XN1095,XN1060],分娩警告:[XN1001,XN1038,XN1044,XN1085,XN1048,XN1083,XN1014,XN1045,XN1049,XN1009,XN1061,XN1076,XN1075,XN1046,XN1082,XN1008,XN1050,XN1052,XN1078,XN1074,XN1040,XN1079,XN1055,XN1067,XN1004,XN1007,XN1041,XN1047,XN1051,XN1037,XN1043]",
     * 			"pigfarm_productwarning_detail": "待配警告35,分娩警告31",
     * 			"pigfarm_productprompt_detail_pignames": "待淘汰:[XN1059,XN1090,XN1094,XN1092,XN1072,XN1062,XN1015,XN1095,XN1091,XN1098,XN1084,XN1063,XN1080,XN1088,XN1003,XN1060,XN1089,XN1097,XN1096,XN1066],待配种:[XN1024,XN1080,XN1029,XN1018,XN1060,XN1003,XN1088,XN1027,XN1032,XN1095,XN1015,XN1062,XN1091,XN1072,XN1066,XN1035,XN1084,XN1098,XN1063,XN1059,XN1090,XN1016,XN1034,XN1089,XN1020,XN1096,XN1031,XN1030,XN1025,XN1071,XN1097,XN1023,XN1092,XN1019,XN1094,XN1022],上产床:[XN1014,XN1045,XN1049,XN1001,XN1044,XN1085,XN1008,XN1050,XN1052,XN1078,XN1009,XN1061,XN1076,XN1046,XN1082,XN1079,XN1043,XN1048,XN1083,XN1055,XN1067,XN1004,XN1007,XN1047,XN1051],待分娩:[XN1008,XN1050,XN1052,XN1078,XN1074,XN1048,XN1083,XN1014,XN1045,XN1049,XN1055,XN1067,XN1040,XN1079,XN1009,XN1061,XN1076,XN1075,XN1037,XN1043,XN1004,XN1007,XN1041,XN1047,XN1051,XN1001,XN1038,XN1044,XN1085,XN1046,XN1082],肥猪死亡:[R2023040004]",
     * 			"pigfarmid": "2103231752110001077",
     * 			"pigfarm_productprompt_detail": "待淘汰20,待配种36,上产床25,待分娩31,肥猪死亡1",
     * 			"pigfarmname": "数智猪场",
     * 			"enterpriseid": "2404981",
     * 			"pigfarm_productprompt_count": "113",
     * 			"enterprisename": "信农猪场",
     * 			"pigfarm_productwarning_count": "66"
     *        }
     * 	]
     * @param alarmMessageParams
     * @return
     */
    @Override
    public JSONArray selectFarmAlarm(AlarmMessageParams alarmMessageParams){
        log.info("查询猪场预警信息，param:【{}】", alarmMessageParams);
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("enterpriseId", alarmMessageParams.getEnterpriseId());
        jsonObject.put("guid", "68E65772-D6D6-4DEB-A9C1-D08A8656FCFE");
        jsonObject.put("type", 11);
        if (!StringUtils.isBlank(alarmMessageParams.getPigFarmId())) {
            jsonObject.put("pigFarmId", alarmMessageParams.getPigFarmId());
        }
        if (!StringUtils.isBlank(alarmMessageParams.getGroupId())) {
            jsonObject.put("groupId", alarmMessageParams.getGroupId());
        }
        return dsjApiProperties.getArrayData(jsonObject.toJSONString(), 5);

    }


    @Override
    public JSONObject selectMetricPigFarmInfo(String groupId, String enterpriseId) {
        log.info("查询计算猪场指标使用的猪场id，groupId:【{}】,enterpriseId:【{}】 ", groupId, enterpriseId);
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("enterpriseId", enterpriseId);
        if (StringUtils.isNotBlank(groupId)) {
            jsonObject.put("groupId", groupId);
        }
        jsonObject.put("guid", "2BA32CD0-00D6-4067-8E81-D881127CD5D5");
        jsonObject.put("type", 11);
        JSONArray arrayData = dsjApiProperties.getArrayData(jsonObject.toJSONString(), 5);
        JSONObject resultObj = new JSONObject();
        if (CollectionUtils.isEmpty(arrayData)) {
            return resultObj;
        }
        Object o = arrayData.get(0);
        if (null == o) {
            return resultObj;
        }
        JSONObject first = JSONObject.parseObject(o.toString());
        String pigFarmId = first.getString("pigFarmId");
        String pigFarmName = first.getString("pigfarmname");
        String enterPriseName = first.getString("enterprisename");
        resultObj.put("pigFarmId", pigFarmId);
        resultObj.put("pigFarmName", pigFarmName);
        resultObj.put("enterPriseName", enterPriseName);
        return resultObj;
    }

    @Override
    public JSONArray selectPigFarmMetricIdByName(String name) {
        log.info("通过猪场指标名称查询指标id, name:【{}】", name);
        if (StringUtils.isBlank(name)) {
            return new JSONArray();
        }
        String url = String.format("http://dsjapi.i.nxin.com/api/metaBase/getData?guid=3aa83187-af58-11ee-b8cb-9c37f40edd04&indexName=%s&type=3", name);
        long start = System.currentTimeMillis();
        String response = HttpClientService.doGet(url, null, 5000);
        long endTime = System.currentTimeMillis();
        log.info("通过猪场指标名称查询指标id, 用时：【{}】, response:【{}】", endTime - start, response);
        JSONArray result = new JSONArray();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA);
            } else {
                log.info("【结果异常】【指标id】通过猪场指标名称查询指标id ：【{}】,{}", url, response);
            }
        }
        return result;
    }


    @Override
    public JSONArray selectLandingCost(MetricParams metricParams){
        log.info("从dsj查询仔猪落地成本，param:【{}】", metricParams);
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("enterpriseId", metricParams.getEnterpriseId());
        jsonObject.put("guid", "dfbdfc41-b905-11ee-b8cb-9c37f40edd04");
        jsonObject.put("type", 11);
        if (!StringUtils.isBlank(metricParams.getPigFarmId())) {
            jsonObject.put("pigFarmId", metricParams.getPigFarmId());
        }
        if (!StringUtils.isBlank(metricParams.getGroupId())) {
            jsonObject.put("groupId", metricParams.getGroupId());
        }
        Date startDate = metricParams.getStartDate();
        if (startDate!= null){
            jsonObject.put("dbegindate", startDate);
        }
        Date endDate = metricParams.getEndDate();
        if (endDate != null){
            jsonObject.put("denddate", endDate);
        }
        return dsjApiProperties.getArrayData(jsonObject.toJSONString(), 5);

    }
}
