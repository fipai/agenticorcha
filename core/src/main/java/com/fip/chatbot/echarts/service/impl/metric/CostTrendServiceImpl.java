package com.nxin.chatbot.echarts.service.impl.metric;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.common.properties.MetricProperties;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds;
import com.nxin.chatbot.echarts.service.metric.MetricEchartsService;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import jakarta.annotation.Resource;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * @Description: 近一年的成本趋势
 * @Author: wenyongyuan
 * @Date: 2024/1/15
 **/
@Service
@Slf4j
public class CostTrendServiceImpl implements MetricEchartsService {

    private static final Logger logger = LoggerFactory.getLogger(ContributionAnalysisServiceImpl.class);

    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;

    @Resource
    private MetricProperties metricProperties;


    @Override
    public JSONObject buildOption(JSONObject jsonObject) {
        JSONObject optionData = handlerData(jsonObject);
        log.info("返回的optionData:{}", optionData);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return EchartsOptionBuilds.handlerOption(optionData, MetricTypeEnum.METRIC_TREAD.getSeriesType());
        }
        return new JSONObject();
    }

    /**
     * 根据接口返回的数据解析数据
     *
     * @param jsonObject
     * @return
     */
    private static JSONObject handlerData(JSONObject jsonObject) {
        if (jsonObject.isEmpty()) {
            return jsonObject;
        }
        JSONArray data = jsonObject.getJSONArray("data");
        JSONObject res = new JSONObject();
        if (CollectionUtils.isEmpty(data)) {
            return res;
        }
        Object o = data.get(0);
        JSONObject first = JSONObject.parseObject(o.toString());
        String indexName = first.getString("indexName");
//        String title = first.getString("cfull") + indexName;
        String title = indexName + MetricTypeEnum.METRIC_TREAD.getTitleSuffix();
        JSONArray xData = new JSONArray(data.size());
        JSONArray yData = new JSONArray(data.size());
        for (int i = 0; i < data.size(); i++) {
            JSONObject item = data.getJSONObject(i);
            xData.add(item.getInteger("yearMonth"));
            yData.add(item.getString("indValue"));
        }
        res.put("title", title);
        res.put("name", indexName);
        res.put("xData", xData);
        res.put("yData", yData);
        return res;
    }

    /**
     * 获取成本历史数据
     *
     * @param metricParams 参数
     * @return 数据
     */
    public List<JSONObject> getData(MetricParams metricParams) {
        try {
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            String pigFarmId = metricParams.getPigFarmId();
            if (StringUtils.isBlank(pigFarmId)) {
                JSONObject jsonObject = metabaseCategoryService.selectMetricPigFarmInfo(groupId, enterpriseId);
                if (jsonObject != null) {
                    pigFarmId = jsonObject.getString("pigFarmId");
                }
            }
            if (StringUtils.isBlank(pigFarmId)) {
                logger.error("查询过去几个月的成本，没有查询企业对应的猪场id, param:【{}】", metricParams);
                return new ArrayList<>();
            }
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("dataIdPigFarm", 27);
            jsonObject.put("dataIdInd", 19);
            jsonObject.put("themeId", 7);
            jsonObject.put("catalogId", 49);
            jsonObject.put("pigFarmIds", pigFarmId);
            jsonObject.put("indexId", metricParams.getIndexId());
            jsonObject.put("yearMonthStart", DateTimeUtils.minusMonths(13, DateTimeFormatter.ofPattern("yyyyMM")));
            jsonObject.put("yearMonthEnd", DateTimeUtils.minusMonths(1, DateTimeFormatter.ofPattern("yyyyMM")));
            JSONObject reqResult = metricProperties.reqTreadHttp(jsonObject);
            Integer code = reqResult.getInteger("code");
            if (code == null || code != 0) {
                return new ArrayList<>();
            }
            JSONArray data = reqResult.getJSONArray("data");
            if (data.isEmpty()) {
                return new ArrayList<>();
            }
            List<JSONObject> resultArr = new ArrayList<>();
            for (Object o : data) {
                JSONObject item = JSONObject.parseObject(o.toString());
                String pigFarmId1 = item.getString("pigFarmId");
                if (pigFarmId.equals(pigFarmId1)) {
                    resultArr.add(item);
                }
            }
            if (resultArr.isEmpty()) {
                return new ArrayList<>();
            }
            // 排序
            resultArr.sort(Comparator.comparing(x -> x.getInteger("yearMonth")));
            return resultArr;
        } catch (RuntimeException e) {
            logger.error("【异常】获取成本趋势数据异常", e);
            return new ArrayList<>();
        }

    }
}
