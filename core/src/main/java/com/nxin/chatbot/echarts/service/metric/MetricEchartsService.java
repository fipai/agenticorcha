package com.nxin.chatbot.echarts.service.metric;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;


/**
 * @Description: 成本/指标 build option
 * @Author: wenyongyuan
 * @Date: 2024/1/15
 **/
public interface MetricEchartsService {

    /**
     * 构建echarts option
     *
     * @param jsonObject
     * @return
     */
    JSONObject buildOption(JSONObject jsonObject);


    /**
     * 获取数据
     *
     * @param metricParams
     * @return
     */
    Object getData(MetricParams metricParams);

}
