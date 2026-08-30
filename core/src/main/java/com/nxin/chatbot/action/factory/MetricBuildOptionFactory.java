package com.nxin.chatbot.action.factory;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.echarts.service.metric.MetricEchartsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

/**
 * @Description: 指标
 * @Author: wenyongyuan
 * @Date: 2024/1/15
 **/
@Component
@Slf4j
public class MetricBuildOptionFactory {

    @Resource(name = "trendServiceImpl")
    private MetricEchartsService trendMetricService;

    @Resource(name = "lineageServiceImpl")
    private MetricEchartsService lineageMetricService;

    @Resource(name = "contributionAnalysisServiceImpl")
    private MetricEchartsService contributionAnalysisMetricService;

    @Resource(name = "landingCostTrendServiceImpl")
    private MetricEchartsService landingCostTrendService;

    @Resource(name = "costLineageServiceImpl")
    private MetricEchartsService costLineageMetricService;

    @Resource(name = "costTrendServiceImpl")
    private MetricEchartsService costTrendMetricService;


    /**
     * 构建echarts option
     *
     * @param paramData
     * @return
     */
    public JSONObject buildOption(JSONObject paramData, String metricType) {
        if (MetricTypeEnum.METRIC_TREAD.getTypeName().equals(metricType)) {
            return trendMetricService.buildOption(paramData);
        } else if (MetricTypeEnum.METRIC_LINEAGE.getTypeName().equals(metricType)) {
            return lineageMetricService.buildOption(paramData);
        } else if (MetricTypeEnum.METRIC_ATTRIBUTION_ANALYSIS.getTypeName().equals(metricType)) {
            return contributionAnalysisMetricService.buildOption(paramData);
        } else if (MetricTypeEnum.LOADING_COST_TREAD.getTypeName().equals(metricType)){
            return landingCostTrendService.buildOption(paramData);
        } else if (MetricTypeEnum.COST_LINEAGE.getTypeName().equals(metricType)){
            return costLineageMetricService.buildOption(paramData);
        } else if (MetricTypeEnum.COST_TREAD.getTypeName().equals(metricType)){
            return costTrendMetricService.buildOption(paramData);
        }
        return new JSONObject();
    }


    /**
     * get data
     *
     * @param metricParams
     * @param metricType
     * @return
     */
    public Object getData(MetricParams metricParams, String metricType) {
        if (MetricTypeEnum.METRIC_TREAD.getTypeName().equals(metricType)) {
            return trendMetricService.getData(metricParams);
        } else if (MetricTypeEnum.METRIC_LINEAGE.getTypeName().equals(metricType)) {
            return lineageMetricService.getData(metricParams);
        } else if (MetricTypeEnum.METRIC_ATTRIBUTION_ANALYSIS.getTypeName().equals(metricType)) {
            return contributionAnalysisMetricService.getData(metricParams);
        }else if (MetricTypeEnum.LOADING_COST_TREAD.getTypeName().equals(metricType)){
            return landingCostTrendService.getData(metricParams);
        } else if (MetricTypeEnum.COST_LINEAGE.getTypeName().equals(metricType)){
            return costLineageMetricService.getData(metricParams);
        } else if (MetricTypeEnum.COST_TREAD.getTypeName().equals(metricType)){
            return costTrendMetricService.getData(metricParams);
        }
        return new JSONObject();
    }
}
