package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;


/**
 * 指标
 *
 * @author wenyongyuan
 * @date 2024/01/03 16:09:21
 **/
@Component
@ConfigurationProperties(prefix = "metric")
@Data
public class MetricProperties {
    /**
     * 指标 正式域名
     */
    private static final String METRIC_HOST_OF_PRO = "http://dp.nxin.com/";
    private Logger logger = LoggerFactory.getLogger(MetricProperties.class);


    /**
     * 获取血缘分析数据
     *
     * @return
     */
    public JSONObject reqLineageHttp(String pd) {
        long start = System.currentTimeMillis();
        String url = METRIC_HOST_OF_PRO + "metric/lineage";
        String response = HttpClientService.doPostJson(url, null, pd);
        long end = System.currentTimeMillis();
        logger.info("【metricLineage】请求获取指标血缘接口result：耗时：【{}ms】,参数：{}, url:{} response:{}", end - start, pd, url, response);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject;
            } else {
                logger.info("【结果异常】【metricLineage】请求获取指标血缘接口：【{}】", url);
            }
        }
        return result;
    }

    /**
     * 获取指标归因分析
     *
     * @return
     */
    public JSONObject reqLineageAttributionAnalysisHttp(String pd) {
        long start = System.currentTimeMillis();
        String url = METRIC_HOST_OF_PRO + "metric/attribution-analysis";
        String response = HttpClientService.doPostJson(url, null, pd);
        long end = System.currentTimeMillis();
        logger.info("【metricAttributionAnalysis】请求获取指标归因分析 result：耗时：【{}ms】,参数：{}, response:{}", end - start, pd, response);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONObject("data");
            } else {
                logger.info("【结果异常】【metricLineage】请求获取指标归因分析接口：【{}】", url);
            }
        }
        return result;
    }

    /**
     * 获取历史数据
     * @param pd
     * @return
     */
    public JSONObject reqTreadHttp(JSONObject pd) {
        long start = System.currentTimeMillis();
        String  reqUrl = METRIC_HOST_OF_PRO  + "indexMiddlePlatform/d3";
        String response = HttpClientService.doPostJson(reqUrl, null, JSON.toJSONString(pd));
        long end = System.currentTimeMillis();
        logger.info("【metricLineage】请求获取历史数据接口result：耗时：【{}ms】,参数：{}, response:{}", end - start, pd.toString(), response);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                JSONArray jsonArray = jsonObject.getJSONArray("data");
                if (jsonArray.isEmpty()){
                    return jsonObject;
                }
                JSONArray data = new JSONArray();
                // 处理indValue格式
                for (Object o : jsonArray) {
                    JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
                    String indValue = jsonObject1.getString("indValue");
                    if (StringUtils.isNotBlank(indValue)){
                        indValue = indValue.replace(",", "");
                        jsonObject1.put("indValue", indValue);
                    }
                    data.add(jsonObject1);
                }
                jsonObject.put("data",data);
                return jsonObject;
            } else {
                logger.info("【结果异常】【metricTread】请求获取历史数据接口：【{}】", reqUrl);
            }
        }
        return result;
    }


}
