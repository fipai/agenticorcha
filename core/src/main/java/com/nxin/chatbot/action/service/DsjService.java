package com.nxin.chatbot.action.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.common.entity.SysResult;

import java.util.Map;

/**
 * 数据中台接口
 *
 * @author slj
 * @date 2023/12/18 18:05
 **/
public interface DsjService {


    SysResult<?> getDsjData(Map<String, Object> paramMap);


    /**
     * 血缘分析
     * @param metricParams
     * @return
     */
    SysResult<?> getMetricLineage(MetricParams metricParams);


    /**
     * 指标趋势
     * @param metricParams
     * @return
     */
    SysResult<?> getMetricTread(MetricParams metricParams);


    /**
     * 指标归因分析
     * @param metricParams
     * @return
     */
    SysResult<?> getMetricAttributionAnalysis(MetricParams metricParams);



    /**
     * 落地成本趋势
     * @param metricParams
     * @return
     */
    SysResult<?> getLandingCostTread(MetricParams metricParams);

    /**
     * 成本血缘分析
     * @param metricParams
     * @return
     */
    SysResult<?> getCostLineage(MetricParams metricParams);

    /**
     * 成本趋势
     * @param metricParams
     * @return
     */
    SysResult<?> getCostTread(MetricParams metricParams);

    /**
     * 猪病分布
     * @param illnessName
     * @return
     */
    JSONObject getPigIllnessDistribution(String illnessName);

    /**
     * 猪病分布
     * @param illnessName
     * @return
     */
    JSONArray getPigIllnessDistributionArr(String illnessName);


    /**
     * 获取猪病指数
     * @param illnessName
     * @return
     */
    JSONArray getPigIllnessIndex(String illnessName);


    /**
     * 获取猪场地址
     * @param pigFarmId
     * @return
     */
    JSONObject getPigFarmAddress(String pigFarmId);

    /**
     * 物联网各种类报警数量
     * @param pigFarmId
     * @return
     */
    JSONArray getPigAlarmTotalOfIOT(String pigFarmId);


    /**
     * 获取猪场异常明细
     * @param pigFarmId
     * @return
     */
    JSONArray getExceptionDetailByTypeName(String pigFarmId, String warningTypeName);


}