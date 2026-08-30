package com.nxin.chatbot.digital.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.digital.domain.DigitalSkills;
import com.nxin.chatbot.llm.domain.AlarmMessageParams;


/**
 * metabase能力service
 *
 * @author wenyongyuan
 * @date 2023/10/11 11:19:15
 **/
public interface MetabaseCategoryService<T extends DigitalSkills> {


    /**
     * 查询列表
     * @param digitalSkills
     * @return
     */
    JSONObject selectPageList(T digitalSkills);

    /**
     * 查询接口信息（比如metabase接口元数据）
     * @param metabaseId
     * @return
     */
    JSONArray selectMetadata(String metabaseId);


    /**
     * 获取场内生产异常提示
     * @param alarmMessageParams
     * @return
     */
    JSONArray selectFarmAlarm(AlarmMessageParams alarmMessageParams);


    /**
     * 通过集团id和企业id查询出计算指标用的猪场信息
     *
     * @param groupId
     * @param enterpriseId
     * @return
     */
    JSONObject selectMetricPigFarmInfo(String groupId, String enterpriseId);


    /**
     * 通过猪场指标名称查询指标id
     * @param name
     * @return
     */
    JSONArray selectPigFarmMetricIdByName(String name);


    /**
     * 获取猪场仔猪落地成本
     * @param metricParams
     * @return
     */
    JSONArray selectLandingCost(MetricParams metricParams);



}
